package com.security.web.advisory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.persistence.advisory.AdvisoryAffectedCandidate;
import com.security.persistence.advisory.AdvisoryCveCandidate;
import com.security.persistence.advisory.AdvisoryDraftMapper;
import com.security.persistence.advisory.AdvisoryExtractionMapper;
import com.security.persistence.advisory.AdvisoryRevisionRow;
import com.security.persistence.advisory.ReviewListRow;
import com.security.persistence.advisory.ReviewReceiptRow;
import com.security.persistence.advisory.SameAdvisoryRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryReviewModels.BatchExtractResult;
import com.security.web.advisory.AdvisoryReviewModels.CandidateView;
import com.security.web.advisory.AdvisoryReviewModels.ConditionView;
import com.security.web.advisory.AdvisoryReviewModels.CveView;
import com.security.web.advisory.AdvisoryReviewModels.ExtractCommand;
import com.security.web.advisory.AdvisoryReviewModels.ExtractResult;
import com.security.web.advisory.AdvisoryReviewModels.ReceiptView;
import com.security.web.advisory.AdvisoryReviewModels.ReviewDetail;
import com.security.web.advisory.AdvisoryReviewModels.ReviewItem;
import com.security.web.advisory.AdvisoryReviewModels.ReviewQuery;
import com.security.web.advisory.AdvisoryReviewModels.RevisionView;
import com.security.web.advisory.AdvisoryReviewModels.SameAdvisoryView;
import com.security.web.advisory.ExtractionModels.AffectedCandidate;
import com.security.web.advisory.ExtractionModels.CveHit;
import com.security.web.advisory.ExtractionModels.ExtractionResult;
import com.security.web.security.ActorContext;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공지 등록과 후보 추출, 추출 검토 조회(sub01 DEV-02-01, SCR-04, D-047). 모든 기능은 작업자 이상(D-047-8).
 * <ul>
 * <li>대상: 적재 완료 업로드의 정상·후보 수신 행. 수신 행 1건 = 공지 1건(1판, DRAFT).</li>
 * <li>후보 추출은 멱등이다. 이미 추출한 행은 기존 결과를 돌려주고, 다시 추출은 초안(DRAFT) 판만 row_version을 확인한 뒤 후보를 바꾼다.
 * 승인본·편집값은 바꾸지 않는다(sub01 SCR-04 "재추출은 승인본 자동 덮어쓰기 금지").</li>
 * <li>같은 업로드의 동시 추출(건별·일괄)은 업로드 단위 트랜잭션 advisory lock으로 직렬화하고, 수신 행 unique 제약이 최종 확인한다.</li>
 * <li>공지 내용은 감사·로그에 넣지 않는다(건수·규칙 버전만).</li>
 * </ul>
 */
@Service
public class AdvisoryReviewService {

	static final int MAX_SAME_ADVISORIES = 20;
	/** 일괄 추출 한 번에 처리하는 수신 행 상한. 남으면 다시 누른다. */
	static final int BATCH_EXTRACT_LIMIT = 1000;

	private static final Set<String> EXTRACTABLE_RECEIPTS = Set.of("RECEIVED", "CANDIDATE");
	private static final TypeReference<List<ConditionView>> CONDITIONS = new TypeReference<>() {
	};
	private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
	};

	private static final Logger log = LoggerFactory.getLogger(AdvisoryReviewService.class);

	private final AdvisoryExtractionMapper extractionMapper;
	private final AdvisoryDraftMapper draftMapper;
	private final UploadBatchMapper uploadBatchMapper;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public AdvisoryReviewService(AdvisoryExtractionMapper extractionMapper, AdvisoryDraftMapper draftMapper,
			UploadBatchMapper uploadBatchMapper, AuditService auditService, JsonMapper jsonMapper) {
		this.extractionMapper = extractionMapper;
		this.draftMapper = draftMapper;
		this.uploadBatchMapper = uploadBatchMapper;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	// ------------------------------------------------------------------ 조회

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional(readOnly = true)
	public PageResponse<ReviewItem> search(ReviewQuery query) {
		ReviewRules.Parsed parsed = ReviewRules.parse(query);
		if (!parsed.errors().isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "review query rejected", parsed.errors());
		}
		long total = extractionMapper.countReviews(parsed.criteria());
		List<ReviewItem> items = extractionMapper.selectReviews(parsed.criteria()).stream()
				.map(AdvisoryReviewService::toItem)
				.toList();
		return new PageResponse<>(items, total, parsed.page(), parsed.size(), uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional(readOnly = true)
	public ReviewDetail detail(UUID receiptId) {
		return loadDetail(loadReceipt(receiptId));
	}

	// ------------------------------------------------------------------ 후보 추출

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public ExtractResult extract(UUID receiptId, ExtractCommand command, ActorContext actor) {
		ReviewReceiptRow receipt = loadReceipt(receiptId);
		uploadBatchMapper.lockTransaction(extractLockKey(receipt.getBatchId()));
		requireExtractable(receipt);
		AdvisoryRevisionRow existing = extractionMapper.selectRevisionByReceipt(receiptId);
		if (existing == null) {
			ExtractionResult result = AdvisoryExtractor.extract(receipt.getContent());
			UUID revisionId = register(receiptId, result, actor);
			audit(actor, AuditAction.ADVISORY_EXTRACT, revisionId, result, false);
			return new ExtractResult(loadDetail(receipt), true);
		}
		if (!command.rerun()) {
			return new ExtractResult(loadDetail(receipt), false);
		}
		if (!"DRAFT".equals(existing.getStatus()) || existing.getRevNo() != 1 || existing.isLinked()) {
			// 정정판(2판 이상)은 수신 원문에서 다시 추출하지 않는다(V008). 재수신 연결 행도 다시 추출하지 않는다(D-055-6).
			// 연결 행을 버전 불일치(409 REVISION_CONFLICT)로 돌려보내면 "다른 사용자가 바꿨다"로 보이므로 상태 충돌로 구분한다.
			throw reject(actor, existing.getId(), ErrorCode.STATE_CONFLICT,
					existing.isLinked() ? "revision linked" : "revision not draft: " + existing.getStatus());
		}
		if (command.expectedRowVersion() == null || command.expectedRowVersion() != existing.getRowVersion()) {
			throw reject(actor, existing.getId(), ErrorCode.REVISION_CONFLICT, "row version mismatch");
		}
		ExtractionResult result = AdvisoryExtractor.extract(receipt.getContent());
		if (extractionMapper.updateRevisionExtraction(existing.getId(), command.expectedRowVersion(),
				ExtractionModels.RULES_VERSION, result.cves().size(), result.candidates().size(),
				result.affectedSection(), result.attachmentOnly(), result.truncated(), actor.userId()) != 1) {
			throw reject(actor, existing.getId(), ErrorCode.REVISION_CONFLICT, "rerun update lost");
		}
		extractionMapper.deleteCveCandidates(existing.getId());
		extractionMapper.deleteAffectedCandidates(existing.getId());
		insertCandidates(existing.getId(), result);
		if (draftMapper.selectDraft(existing.getId()) != null) {
			// 편집본은 바꾸지 않고 "후보가 바뀜"만 표시한다. 담당자가 편집본을 다시 저장하면 지워진다(D-052).
			draftMapper.markCandidateChanged(existing.getId());
		}
		audit(actor, AuditAction.ADVISORY_EXTRACT, existing.getId(), result, true);
		return new ExtractResult(loadDetail(receipt), false);
	}

	/** 업로드 단위 일괄 추출: 아직 등록하지 않은 정상·후보 행만 처리한다(이미 등록한 행은 건너뜀, 멱등). */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public BatchExtractResult extractBatch(UUID batchId, ActorContext actor) {
		uploadBatchMapper.lockTransaction(extractLockKey(batchId));
		UploadBatchRow batch = uploadBatchMapper.selectById(batchId);
		if (batch == null || !AdvisoryImportService.KIND.equals(batch.getKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "upload batch");
		}
		if (!"COMMITTED".equals(batch.getStatus())) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "batch not committed: " + batch.getStatus());
		}
		List<UUID> receiptIds = extractionMapper.selectUnextractedReceiptIds(batchId, BATCH_EXTRACT_LIMIT + 1);
		boolean more = receiptIds.size() > BATCH_EXTRACT_LIMIT;
		int extracted = 0;
		int withCandidates = 0;
		int attachmentOnly = 0;
		int withoutCve = 0;
		for (UUID receiptId : receiptIds.subList(0, Math.min(receiptIds.size(), BATCH_EXTRACT_LIMIT))) {
			ReviewReceiptRow receipt = loadReceipt(receiptId);
			ExtractionResult result = AdvisoryExtractor.extract(receipt.getContent());
			register(receiptId, result, actor);
			extracted++;
			withCandidates += result.candidates().isEmpty() ? 0 : 1;
			attachmentOnly += result.attachmentOnly() ? 1 : 0;
			withoutCve += result.cves().isEmpty() ? 1 : 0;
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ADVISORY_EXTRACT_BATCH,
				AuditObjectType.UPLOAD_BATCH, AuditOutcome.SUCCESS))
				.objectId(batchId)
				.detail(batchAuditDetail(extracted, withCandidates, attachmentOnly, withoutCve, more))
				.build());
		return new BatchExtractResult(batchId, extracted, withCandidates, attachmentOnly, withoutCve, more);
	}

	// ------------------------------------------------------------------ 내부: 등록

	/**
	 * 같은 업로드의 건별·일괄 추출을 직렬화하는 트랜잭션 advisory lock 키. 수신 행마다 잠그면 일괄 추출 한 번에
	 * 잠금이 최대 1,000개 쌓이므로 업로드 단위 하나로 잠근다. 수신 행 unique 제약(uq_advisory_revision_receipt)이 최종 확인한다.
	 */
	private static String extractLockKey(UUID batchId) {
		return "advisory-extract:" + batchId;
	}

	private UUID register(UUID receiptId, ExtractionResult result, ActorContext actor) {
		UUID advisoryId = extractionMapper.insertAdvisory(receiptId, actor.userId());
		UUID revisionId = extractionMapper.insertRevision(advisoryId, receiptId, ExtractionModels.RULES_VERSION,
				result.cves().size(), result.candidates().size(), result.affectedSection(), result.attachmentOnly(),
				result.truncated(), actor.userId());
		insertCandidates(revisionId, result);
		return revisionId;
	}

	private void insertCandidates(UUID revisionId, ExtractionResult result) {
		if (!result.cves().isEmpty()) {
			List<AdvisoryCveCandidate> rows = new ArrayList<>(result.cves().size());
			int seq = 1;
			for (CveHit hit : result.cves()) {
				AdvisoryCveCandidate row = new AdvisoryCveCandidate();
				row.setCveId(hit.cveId());
				row.setSeq(seq++);
				row.setOccurrences(hit.occurrences());
				row.setFirstLine(hit.firstLine());
				rows.add(row);
			}
			if (extractionMapper.insertCveCandidates(revisionId, rows) != rows.size()) {
				throw new IllegalStateException("cve candidate insert count mismatch");
			}
		}
		if (!result.candidates().isEmpty()) {
			List<AdvisoryAffectedCandidate> rows = new ArrayList<>(result.candidates().size());
			int seq = 1;
			for (AffectedCandidate candidate : result.candidates()) {
				AdvisoryAffectedCandidate row = new AdvisoryAffectedCandidate();
				row.setSeq(seq++);
				row.setCveId(candidate.entry().cveId());
				row.setVendorRaw(candidate.entry().vendor());
				row.setProductRaw(candidate.entry().product());
				row.setAffectedRaw(candidate.entry().affected());
				row.setFixedRaw(candidate.entry().fixed());
				row.setFixedVersion(candidate.fixedVersion());
				row.setForm(candidate.entry().form().name());
				row.setLineNo(candidate.entry().lineNo());
				row.setEvidence(candidate.entry().evidence());
				row.setConditions(new JsonbValue(jsonMapper.writeValueAsString(candidate.conditions())));
				rows.add(row);
			}
			if (extractionMapper.insertAffectedCandidates(revisionId, rows) != rows.size()) {
				throw new IllegalStateException("affected candidate insert count mismatch");
			}
		}
	}

	// ------------------------------------------------------------------ 내부: 조회

	private ReviewReceiptRow loadReceipt(UUID receiptId) {
		ReviewReceiptRow receipt = extractionMapper.selectReceipt(receiptId);
		if (receipt == null || !AdvisoryImportService.KIND.equals(receipt.getBatchKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "advisory receipt");
		}
		return receipt;
	}

	/** 적재 완료 업로드의 정상·후보 행만 추출한다. 제외 행은 공지로 등록하지 않는다(D-047-3). */
	private static void requireExtractable(ReviewReceiptRow receipt) {
		if (!"COMMITTED".equals(receipt.getBatchStatus()) || !EXTRACTABLE_RECEIPTS.contains(receipt.getStatus())) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "receipt not extractable");
		}
	}

	private ReviewDetail loadDetail(ReviewReceiptRow receipt) {
		AdvisoryRevisionRow revision = extractionMapper.selectRevisionByReceipt(receipt.getId());
		List<CveView> cves = List.of();
		List<CandidateView> candidates = List.of();
		if (revision != null) {
			// 자동 후보는 1판에만 있다. 정정판이면 1판의 후보를 보인다.
			UUID candidateRevisionId = revision.getRevNo() == 1 ? revision.getId()
					: draftMapper.selectFirstRevisionId(revision.getAdvisoryId());
			cves = extractionMapper.selectCveCandidates(candidateRevisionId).stream()
					.map(row -> new CveView(row.getCveId(), row.getOccurrences(), row.getFirstLine()))
					.toList();
			candidates = extractionMapper.selectAffectedCandidates(candidateRevisionId).stream()
					.map(this::toCandidate)
					.toList();
		}
		List<SameAdvisoryView> same = List.of();
		if (receipt.getTitle() != null && !receipt.getTitle().isBlank()) {
			same = extractionMapper.selectSameAdvisoryCandidates(receipt.getId(), receipt.getTitle(),
					receipt.getSource(), MAX_SAME_ADVISORIES).stream()
					.map(AdvisoryReviewService::toSame)
					.toList();
		}
		return new ReviewDetail(toReceipt(receipt), revision == null ? null : toRevision(revision), cves, candidates,
				same, ExtractionModels.RULES_VERSION);
	}

	private static ReviewItem toItem(ReviewListRow row) {
		return new ReviewItem(row.getReceiptId(), row.getBatchId(), row.getReportMonth(), row.getSheetName(),
				row.getRowNo(), row.getReceiptStatus(), row.getTitle(), row.getSource(), row.getRevisionId(),
				row.getRevisionStatus(), row.getCveCount(), row.getCandidateCount(), row.getAttachmentOnly(),
				row.getExtractedAt(), row.getRevNo(), Boolean.TRUE.equals(row.getLinked()));
	}

	private ReceiptView toReceipt(ReviewReceiptRow row) {
		return new ReceiptView(row.getId(), row.getBatchId(), row.getReportMonth(), row.getOriginalFilename(),
				row.getSheetName(), row.getRowNo(), row.getStatus(), decodeStrings(row.getWarnings()),
				row.getTenantName(), row.getRegisteredRaw(), row.getSource(), row.getTitle(), row.getContent(),
				row.getRequiredAction(), row.getRemark(), row.getActionDetail(), row.getActionDueRaw(),
				row.getCompletedRaw());
	}

	private static RevisionView toRevision(AdvisoryRevisionRow row) {
		return new RevisionView(row.getId(), row.getAdvisoryId(), row.getRevNo(), row.getStatus(),
				row.getRulesVersion(), row.getExtractedAt(), row.getExtractedByLogin(), row.getCveCount(),
				row.getCandidateCount(), row.isAffectedSection(), row.isAttachmentOnly(), row.isTruncated(),
				row.getRowVersion(), row.isLinked());
	}

	private CandidateView toCandidate(AdvisoryAffectedCandidate row) {
		List<ConditionView> conditions = List.of();
		try {
			conditions = jsonMapper.readValue(row.getConditions().json(), CONDITIONS);
		} catch (JacksonException e) {
			log.warn("Stored candidate conditions could not be read");
		}
		return new CandidateView(row.getSeq(), row.getCveId(), row.getVendorRaw(), row.getProductRaw(),
				row.getAffectedRaw(), row.getFixedRaw(), row.getFixedVersion(), row.getForm(), row.getLineNo(),
				row.getEvidence(), conditions);
	}

	private static SameAdvisoryView toSame(SameAdvisoryRow row) {
		return new SameAdvisoryView(row.getReceiptId(), row.getReportMonth(), row.getOriginalFilename(),
				row.getSheetName(), row.getRowNo(), row.getRevisionStatus(), row.getAdvisoryId(),
				row.getLinkedAdvisoryId());
	}

	private List<String> decodeStrings(JsonbValue value) {
		if (value == null) {
			return List.of();
		}
		try {
			return jsonMapper.readValue(value.json(), STRINGS);
		} catch (JacksonException e) {
			log.warn("Stored receipt warnings could not be read");
			return List.of();
		}
	}

	// ------------------------------------------------------------------ 내부: 감사

	private void audit(ActorContext actor, AuditAction action, UUID revisionId, ExtractionResult result,
			boolean rerun) {
		auditService.record(actor.audit(AuditEntry.builder(action, AuditObjectType.ADVISORY_REVISION,
				AuditOutcome.SUCCESS))
				.objectId(revisionId)
				.detail(extractionAuditDetail(result, rerun))
				.build());
	}

	/**
	 * 추출 감사 detail. 공지 내용 없이 규칙 버전·건수·표시만 남긴다.
	 * {@code truncated}는 AuditDetail이 "detail 자체가 잘림" 표시로 예약한 키라 상한 초과는 {@code limitExceeded}로 남긴다.
	 */
	static AuditDetail extractionAuditDetail(ExtractionResult result, boolean rerun) {
		return AuditDetail.builder()
				.put("rulesVersion", ExtractionModels.RULES_VERSION)
				.put("rerun", rerun)
				.put("cveCount", result.cves().size())
				.put("candidateCount", result.candidates().size())
				.put("attachmentOnly", result.attachmentOnly())
				.put("limitExceeded", result.truncated())
				.build();
	}

	/** 일괄 추출 감사 detail(업로드 단위). */
	static AuditDetail batchAuditDetail(int extracted, int withCandidates, int attachmentOnly, int withoutCve,
			boolean more) {
		return AuditDetail.builder()
				.put("rulesVersion", ExtractionModels.RULES_VERSION)
				.put("extracted", extracted)
				.put("withCandidates", withCandidates)
				.put("attachmentOnly", attachmentOnly)
				.put("withoutCve", withoutCve)
				.put("more", more)
				.build();
	}

	private BusinessException reject(ActorContext actor, UUID revisionId, ErrorCode code, String logDetail) {
		try {
			auditService.recordIndependently(actor.audit(AuditEntry.builder(AuditAction.ADVISORY_EXTRACT,
					AuditObjectType.ADVISORY_REVISION, AuditOutcome.FAILURE))
					.objectId(revisionId)
					.detail(AuditDetail.builder().put("code", code.name()).build())
					.build());
		} catch (RuntimeException e) {
			log.error("Rejected advisory extraction could not be recorded", e);
		}
		return new BusinessException(code, logDetail);
	}

}
