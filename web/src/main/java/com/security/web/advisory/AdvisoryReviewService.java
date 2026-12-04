package com.security.web.advisory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
import com.security.persistence.advisory.DraftRows.DraftRow;
import com.security.persistence.advisory.ReviewListRow;
import com.security.persistence.advisory.ReviewReceiptRow;
import com.security.persistence.advisory.SameAdvisoryRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.product.ProductRows.ProductRow;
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
import com.security.web.advisory.DraftFlags.FlagSummary;
import com.security.web.advisory.DraftFlags.ReviewSignals;
import com.security.web.advisory.DraftModels.ApprovalContext;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.advisory.DraftModels.DraftProduct;
import com.security.web.advisory.DraftModels.ProductRef;
import com.security.web.advisory.ExtractionModels.AffectedCandidate;
import com.security.web.advisory.ExtractionModels.CveHit;
import com.security.web.advisory.ExtractionModels.ExtractionResult;
import com.security.web.product.ProductService;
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
 * <li>처음 추출할 때 자동 후보로 편집본을 만들고, 원문 제조사·제품명이 하나로만 맞는 표준 제품을 미리 연결한다
 * (여럿이면 비움, D-050-3). 담당자는 [편집 시작] 없이 바로 고치고, 목록은 판정 표시로 문제 있는 건을 알린다(D-067).</li>
 * <li>공지 내용은 감사·로그에 넣지 않는다(건수·규칙 버전만).</li>
 * </ul>
 */
@Service
public class AdvisoryReviewService {

	static final int MAX_SAME_ADVISORIES = 20;
	/**
	 * 일괄 추출 한 번에 처리하는 수신 행 상한. 행마다 편집본을 만들고 표준 제품을 찾으므로 트랜잭션을 짧게 나눈다.
	 * 남으면 more=true이고 화면이 이어서 다시 호출한다(D-067).
	 */
	static final int BATCH_EXTRACT_LIMIT = 200;
	/** 일괄 추출이 한 번에 살펴보는 이전 규칙 초안 수(고친 편집본은 건너뛰므로 상한보다 넉넉히 본다). */
	static final int OUTDATED_SCAN_LIMIT = 1000;

	private static final Set<String> EXTRACTABLE_RECEIPTS = Set.of("RECEIVED", "CANDIDATE");
	private static final TypeReference<List<ConditionView>> CONDITIONS = new TypeReference<>() {
	};
	private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
	};

	private static final Logger log = LoggerFactory.getLogger(AdvisoryReviewService.class);

	private final AdvisoryExtractionMapper extractionMapper;
	private final AdvisoryDraftMapper draftMapper;
	private final UploadBatchMapper uploadBatchMapper;
	private final ProductService productService;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public AdvisoryReviewService(AdvisoryExtractionMapper extractionMapper, AdvisoryDraftMapper draftMapper,
			UploadBatchMapper uploadBatchMapper, ProductService productService, AuditService auditService,
			JsonMapper jsonMapper) {
		this.extractionMapper = extractionMapper;
		this.draftMapper = draftMapper;
		this.uploadBatchMapper = uploadBatchMapper;
		this.productService = productService;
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
		List<ReviewListRow> rows = extractionMapper.selectReviews(parsed.criteria());
		Map<ReviewListRow, DraftContent> drafts = new HashMap<>();
		Set<UUID> productIds = new LinkedHashSet<>();
		for (ReviewListRow row : rows) {
			DraftContent content = readDraft(row.getDraftContent());
			if (content != null) {
				drafts.put(row, content);
				content.products().stream().map(DraftProduct::productId).filter(id -> id != null).forEach(productIds::add);
			}
		}
		// 한 페이지의 표준 제품을 한 번에 읽는다(행마다 읽지 않는다).
		Map<UUID, ProductRef> refs = new HashMap<>();
		Map<UUID, ProductRow> products = productIds.isEmpty() ? Map.of() : productService.productsByIds(productIds);
		products.forEach((id, p) -> refs.put(id, new ProductRef(id, p.versionScheme, "ACTIVE".equals(p.status))));
		List<ReviewItem> items = rows.stream()
				.map(row -> toItem(row, drafts.containsKey(row) ? flagSummary(row, drafts.get(row), refs) : null))
				.toList();
		return new PageResponse<>(items, total, parsed.page(), parsed.size(), uploadBatchMapper.selectNow());
	}

	/** 목록 행의 판정 요약. 편집 화면과 같은 함수로 계산한다(상충은 목록에서 계산하지 않는다). */
	static FlagSummary flagSummary(ReviewListRow row, DraftContent content, Map<UUID, ProductRef> refs) {
		boolean first = row.getRevNo() != null && row.getRevNo() == 1;
		ApprovalContext context = new ApprovalContext("CANDIDATE".equals(row.getReceiptStatus()),
				Boolean.TRUE.equals(row.getSourceMissing()), row.getSourceInput(), null, refs);
		ReviewSignals signals = new ReviewSignals(Boolean.TRUE.equals(row.getCandidateChanged()),
				first && Boolean.TRUE.equals(row.getAttachmentOnly()), first && Boolean.TRUE.equals(row.getTruncated()),
				Boolean.TRUE.equals(row.getAffectedSection()), 0);
		return DraftFlags.summarize(DraftRules.computeFlags(content, context, signals));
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
			DraftStats stats = createDraft(receiptId, actor);
			if (stats.created()) {
				auditService.record(actor.audit(AuditEntry.builder(AuditAction.ADVISORY_DRAFT_CREATE,
						AuditObjectType.ADVISORY_REVISION, AuditOutcome.SUCCESS))
						.objectId(revisionId)
						.detail(AuditDetail.builder()
								.put("auto", true)
								.put("products", stats.productRows())
								.put("productLinked", stats.productLinked())
								.build())
						.build());
			}
			return new ExtractResult(loadDetail(receipt), true);
		}
		if (!command.rerun()) {
			return new ExtractResult(loadDetail(receipt), false);
		}
		if (!"DRAFT".equals(existing.getStatus()) || existing.getRevNo() != 1 || existing.isLinked()) {
			// 정정판(2판 이상)은 수신 원문에서 다시 추출하지 않는다(V008). 재수신 연결 행도 다시 추출하지 않는다(D-060-6).
			// 연결 행을 버전 불일치(409 REVISION_CONFLICT)로 돌려보내면 "다른 사용자가 바꿨다"로 보이므로 상태 충돌로 구분한다.
			throw reject(actor, existing.getId(), ErrorCode.STATE_CONFLICT,
					existing.isLinked() ? "revision linked" : "revision not draft: " + existing.getStatus());
		}
		if (command.expectedRowVersion() == null || command.expectedRowVersion() != existing.getRowVersion()) {
			throw reject(actor, existing.getId(), ErrorCode.REVISION_CONFLICT, "row version mismatch");
		}
		RerunOutcome outcome = rerun(existing, receipt, command.expectedRowVersion(), false, actor);
		auditRerun(actor, existing.getId(), outcome);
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
		int drafts = 0;
		int productRows = 0;
		int productLinked = 0;
		for (UUID receiptId : receiptIds.subList(0, Math.min(receiptIds.size(), BATCH_EXTRACT_LIMIT))) {
			ReviewReceiptRow receipt = loadReceipt(receiptId);
			ExtractionResult result = AdvisoryExtractor.extract(receipt.getContent());
			register(receiptId, result, actor);
			extracted++;
			withCandidates += result.candidates().isEmpty() ? 0 : 1;
			attachmentOnly += result.attachmentOnly() ? 1 : 0;
			withoutCve += result.cves().isEmpty() ? 1 : 0;
			DraftStats stats = createDraft(receiptId, actor);
			drafts += stats.created() ? 1 : 0;
			productRows += stats.productRows();
			productLinked += stats.productLinked();
		}
		// 이전 규칙으로 추출한 1판 초안: 편집본에 손대지 않았으면 새 규칙으로 다시 추출해 편집본을 새 후보로 바꾼다(D-068).
		// 담당자가 고친 편집본은 덮어쓰지 않고 건너뛴다(건별 [다시 추출]로 후보 바뀜을 확인하며 처리).
		int room = BATCH_EXTRACT_LIMIT - extracted;
		int reextracted = 0;
		int skippedEdited = 0;
		if (room > 0) {
			for (UUID receiptId : extractionMapper.selectOutdatedDraftReceiptIds(batchId, ExtractionModels.RULES_VERSION,
					OUTDATED_SCAN_LIMIT)) {
				if (reextracted >= room) {
					more = true;
					break;
				}
				AdvisoryRevisionRow existing = extractionMapper.selectRevisionByReceipt(receiptId);
				ReviewReceiptRow receipt = loadReceipt(receiptId);
				if (existing == null || !EXTRACTABLE_RECEIPTS.contains(receipt.getStatus())) {
					continue;
				}
				RerunOutcome outcome = rerun(existing, receipt, existing.getRowVersion(), true, actor);
				if (outcome == null) {
					skippedEdited++;
					continue;
				}
				auditRerun(actor, existing.getId(), outcome);
				reextracted++;
				productRows += outcome.productRows();
				productLinked += outcome.productLinked();
			}
			room -= reextracted;
		}
		// 자동 편집본 도입 전에 추출만 해 둔 1판 초안도 같은 상한 안에서 편집본을 채운다.
		if (room > 0) {
			List<UUID> withoutDraft = extractionMapper.selectReceiptIdsWithoutDraft(batchId, room + 1);
			more = more || withoutDraft.size() > room;
			for (UUID receiptId : withoutDraft.subList(0, Math.min(withoutDraft.size(), room))) {
				DraftStats stats = createDraft(receiptId, actor);
				drafts += stats.created() ? 1 : 0;
				productRows += stats.productRows();
				productLinked += stats.productLinked();
			}
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ADVISORY_EXTRACT_BATCH,
				AuditObjectType.UPLOAD_BATCH, AuditOutcome.SUCCESS))
				.objectId(batchId)
				.detail(batchAuditDetail(extracted, withCandidates, attachmentOnly, withoutCve, more, drafts,
						productLinked, reextracted, skippedEdited))
				.build());
		return new BatchExtractResult(batchId, extracted, withCandidates, attachmentOnly, withoutCve, more, drafts,
				productRows, productLinked, reextracted, skippedEdited);
	}

	// ------------------------------------------------------------------ 내부: 다시 추출(D-068)

	/**
	 * 다시 추출 결과.
	 *
	 * @param draftRefreshed 손대지 않은 편집본을 새 후보로 다시 만들었는지
	 * @param productRows    다시 만든 편집본의 제품 행 수
	 * @param productLinked  그중 표준 제품을 자동 연결한 행 수
	 */
	record RerunOutcome(ExtractionResult result, boolean draftRefreshed, int productRows, int productLinked) {
	}

	/**
	 * 1판 초안을 지금 규칙으로 다시 추출한다. 편집본이 자동 후보 그대로면(담당자가 고치지 않음) 새 후보로 편집본을
	 * 다시 만들고, 고쳤으면 편집본은 두고 "후보가 바뀜"만 표시한다(담당자가 편집본을 다시 저장하면 지워진다, D-052).
	 *
	 * @param skipEdited 고친 편집본이면 아무것도 하지 않고 null을 돌려준다(일괄 추출)
	 */
	private RerunOutcome rerun(AdvisoryRevisionRow existing, ReviewReceiptRow receipt, int expectedRowVersion,
			boolean skipEdited, ActorContext actor) {
		UUID revisionId = existing.getId();
		DraftRow draft = draftMapper.selectDraft(revisionId);
		DraftContent stored = draft == null ? null : readDraft(draft.content);
		boolean untouched = stored != null && untouched(revisionId, stored);
		if (skipEdited && draft != null && !untouched) {
			return null;
		}
		ExtractionResult result = AdvisoryExtractor.extract(receipt.getContent());
		if (extractionMapper.updateRevisionExtraction(revisionId, expectedRowVersion, ExtractionModels.RULES_VERSION,
				result.cves().size(), result.candidates().size(), result.affectedSection(), result.attachmentOnly(),
				result.truncated(), actor.userId()) != 1) {
			throw reject(actor, revisionId, ErrorCode.REVISION_CONFLICT, "rerun update lost");
		}
		extractionMapper.deleteCveCandidates(revisionId);
		extractionMapper.deleteAffectedCandidates(revisionId);
		insertCandidates(revisionId, result);
		if (draft == null) {
			return new RerunOutcome(result, false, 0, 0);
		}
		if (!untouched) {
			draftMapper.markCandidateChanged(revisionId);
			return new RerunOutcome(result, false, 0, 0);
		}
		DraftContent auto = autoContent(revisionId);
		// [확인함]은 같은 공지에 대한 확인이므로 남긴다. 사라진 경고의 확인은 보관할 때 지운다(retainAcks).
		DraftContent fresh = new DraftContent(auto.cves(), auto.products(), stored.acks());
		// 기준 규칙 버전(base_rules_version)은 웹 계정이 바꿀 수 없는 열이라 그대로 둔다(판의 rules_version이 새 규칙을 가리킨다).
		draftMapper.updateDraft(revisionId, new JsonbValue(jsonMapper.writeValueAsString(fresh)), actor.userId());
		// 편집본이 새 후보와 같아졌으므로 이전 다시 추출이 남긴 "후보 바뀜" 표시가 있으면 지운다.
		draftMapper.clearCandidateChanged(revisionId);
		int linked = (int) fresh.products().stream().filter(p -> p.productId() != null).count();
		return new RerunOutcome(result, true, fresh.products().size(), linked);
	}

	/** 저장된 편집본이 지금 자동 후보로 만든 편집본과 같은지([확인함] 표시는 비교하지 않는다). 다시 추출 전에 부른다. */
	private boolean untouched(UUID revisionId, DraftContent stored) {
		DraftContent auto = autoContent(revisionId);
		return auto.cves().equals(stored.cves()) && auto.products().equals(stored.products());
	}

	private void auditRerun(ActorContext actor, UUID revisionId, RerunOutcome outcome) {
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ADVISORY_EXTRACT,
				AuditObjectType.ADVISORY_REVISION, AuditOutcome.SUCCESS))
				.objectId(revisionId)
				.detail(extractionAuditDetail(outcome.result(), true, outcome.draftRefreshed()))
				.build());
	}

	// ------------------------------------------------------------------ 내부: 자동 편집본(D-067)

	record DraftStats(boolean created, int productRows, int productLinked) {

		static final DraftStats NONE = new DraftStats(false, 0, 0);
	}

	/**
	 * 1판 초안에 편집본이 없으면 자동 후보로 만든다. 표준 제품은 이름이 하나로만 맞을 때만 연결한다(여럿이면 비움).
	 * 이미 있거나 초안이 아니거나 재수신 연결 행이면 아무것도 하지 않는다(편집본은 덮어쓰지 않는다).
	 */
	private DraftStats createDraft(UUID receiptId, ActorContext actor) {
		AdvisoryRevisionRow revision = extractionMapper.selectRevisionByReceipt(receiptId);
		if (revision == null || revision.getRevNo() != 1 || !"DRAFT".equals(revision.getStatus())
				|| revision.isLinked() || draftMapper.selectDraft(revision.getId()) != null) {
			return DraftStats.NONE;
		}
		DraftContent content = autoContent(revision.getId());
		draftMapper.insertDraft(revision.getId(), new JsonbValue(jsonMapper.writeValueAsString(content)),
				revision.getRulesVersion(), actor.userId());
		if (draftMapper.touchDraft(revision.getId(), revision.getRowVersion(), null, null, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "auto draft create lost");
		}
		int linked = (int) content.products().stream().filter(p -> p.productId() != null).count();
		return new DraftStats(true, content.products().size(), linked);
	}

	/** 지금 자동 후보로 만든 편집본(정리한 값). 표준 제품은 이름이 하나로만 맞을 때만 연결한다. */
	private DraftContent autoContent(UUID revisionId) {
		List<CveView> cves = extractionMapper.selectCveCandidates(revisionId).stream()
				.map(row -> new CveView(row.getCveId(), row.getOccurrences(), row.getFirstLine()))
				.toList();
		List<CandidateView> candidates = extractionMapper.selectAffectedCandidates(revisionId).stream()
				.map(this::toCandidate)
				.toList();
		return DraftRules.normalize(DraftRules.fromCandidates(cves, candidates, productService::uniqueActiveMatch));
	}

	private DraftContent readDraft(JsonbValue value) {
		if (value == null) {
			return null;
		}
		try {
			return DraftRules.normalize(jsonMapper.readValue(value.json(), DraftContent.class));
		} catch (JacksonException e) {
			log.warn("Stored advisory draft could not be read for review list");
			return null;
		}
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

	private static ReviewItem toItem(ReviewListRow row, FlagSummary flags) {
		return new ReviewItem(row.getReceiptId(), row.getBatchId(), row.getReportMonth(), row.getSheetName(),
				row.getRowNo(), row.getReceiptStatus(), row.getTitle(), row.getSource(), row.getRevisionId(),
				row.getRevisionStatus(), row.getCveCount(), row.getCandidateCount(), row.getAttachmentOnly(),
				row.getExtractedAt(), row.getRevNo(), Boolean.TRUE.equals(row.getLinked()), row.getRowVersion(), flags);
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
		return extractionAuditDetail(result, rerun, false);
	}

	/** @param draftRefreshed 손대지 않은 편집본을 새 후보로 다시 만들었는지(D-068) */
	static AuditDetail extractionAuditDetail(ExtractionResult result, boolean rerun, boolean draftRefreshed) {
		return AuditDetail.builder()
				.put("rulesVersion", ExtractionModels.RULES_VERSION)
				.put("rerun", rerun)
				.put("draftRefreshed", draftRefreshed)
				.put("cveCount", result.cves().size())
				.put("candidateCount", result.candidates().size())
				.put("attachmentOnly", result.attachmentOnly())
				.put("limitExceeded", result.truncated())
				.build();
	}

	/** 일괄 추출 감사 detail(업로드 단위). */
	static AuditDetail batchAuditDetail(int extracted, int withCandidates, int attachmentOnly, int withoutCve,
			boolean more, int drafts, int productLinked, int reextracted, int skippedEdited) {
		return AuditDetail.builder()
				.put("rulesVersion", ExtractionModels.RULES_VERSION)
				.put("extracted", extracted)
				.put("withCandidates", withCandidates)
				.put("attachmentOnly", attachmentOnly)
				.put("withoutCve", withoutCve)
				.put("more", more)
				.put("drafts", drafts)
				.put("productLinked", productLinked)
				.put("reextracted", reextracted)
				.put("skippedEdited", skippedEdited)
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
