package com.security.web.advisory;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.code.vuln.RevisionStatus;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.AdvisoryDraftMapper;
import com.security.persistence.advisory.AdvisoryExtractionMapper;
import com.security.persistence.advisory.DraftRows.DraftRow;
import com.security.persistence.advisory.DraftRows.LinkTargetRow;
import com.security.persistence.advisory.DraftRows.ReviewRequestRow;
import com.security.persistence.advisory.DraftRows.ReviewRow;
import com.security.persistence.advisory.DraftRows.SignatureRow;
import com.security.persistence.advisory.ReviewReceiptRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.VersionRuleWrite;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.product.ProductRows.ProductRow;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryReviewModels.ReviewDetail;
import com.security.web.advisory.DraftFlags.DraftFlag;
import com.security.web.advisory.DraftFlags.ReviewSignals;
import com.security.web.advisory.DraftModels.ApprovalContext;
import com.security.web.advisory.DraftModels.DraftCondition;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.advisory.DraftModels.DraftCve;
import com.security.web.advisory.DraftModels.DraftProduct;
import com.security.web.advisory.DraftModels.ProductRef;
import com.security.web.advisory.DraftViews.ApproveCommand;
import com.security.web.advisory.DraftViews.ApproveResult;
import com.security.web.advisory.DraftViews.ConflictView;
import com.security.web.advisory.DraftViews.CorrectionCommand;
import com.security.web.advisory.DraftViews.CorrectionResult;
import com.security.web.advisory.DraftViews.DecisionCommand;
import com.security.web.advisory.DraftViews.DraftView;
import com.security.web.advisory.DraftViews.LinkCommand;
import com.security.web.advisory.DraftViews.LinkedReceiptView;
import com.security.web.advisory.DraftViews.ProductLabel;
import com.security.web.advisory.DraftViews.ReviewRequestView;
import com.security.web.advisory.DraftViews.ReviewState;
import com.security.web.advisory.DraftViews.RowMatch;
import com.security.web.advisory.DraftViews.SaveCommand;
import com.security.web.product.ProductModels.MatchView;
import com.security.web.product.ProductRules.ProductInput;
import com.security.web.product.ProductService;
import com.security.web.security.ActorContext;
import com.security.web.support.PageRules;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공지 편집본·검토 요청·승인·반려·추가자료 필요·재수신 연결·정정판(sub01 SCR-04·05, DEV-02-02·03, D-047, D-049, D-052).
 * <ul>
 * <li>편집·검토 요청·추가자료 필요·재수신 연결·정정판 만들기는 작업자 이상, 승인·반려는 관리자(D-047-8).</li>
 * <li>상태: DRAFT → REVIEW_REQUIRED → APPROVED, 반려는 DRAFT로, 추가자료 필요(DEFERRED)는 다시 열면 DRAFT.
 * 정정판 승인 때 이전 승인판은 SUPERSEDED(D-052-2).</li>
 * <li>편집본은 자동 후보와 따로 저장한다. 다시 추출해도 편집본은 바뀌지 않고 "후보가 바뀜"만 표시한다.</li>
 * <li>승인 때 편집본을 승인 규칙(vulnerability, advisory_vulnerability, affected_product, affected_version_rule)으로
 * 옮긴다. 승인 규칙은 바꾸지 않으며, 고칠 때는 정정판을 만든다.</li>
 * <li>재수신 연결은 같은 공지 후보 행에만, 새 판을 만들지 않는다. 연결한 행은 편집·승인하지 않는다(D-052-2).</li>
 * <li>같은 CVE·표준 제품에 다른 공지의 승인 규칙이 있고 조건이 다르면 상충으로 보이고, 승인 때 관리자 확인과 사유를
 * 받는다. 두 규칙 모두 효력을 유지한다(D-052-3).</li>
 * <li>모든 상태 변경은 row_version을 확인하고 감사와 같은 트랜잭션에 남긴다. 공지 내용은 감사에 넣지 않는다.</li>
 * </ul>
 */
@Service
public class AdvisoryDraftService {

	static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Seoul");
	/** 편집본 JSON 상한(DB CHECK 1MB와 맞춤). */
	static final int MAX_CONTENT_CHARS = 900_000;
	static final int MAX_REASON = 1000;
	static final int MAX_INTERNAL_NO = 9999;
	private static final String APPROVE_LOCK = "advisory-approve";

	private final AdvisoryDraftMapper draftMapper;
	private final AdvisoryExtractionMapper extractionMapper;
	private final AdvisoryReviewService reviewService;
	private final ProductService productService;
	private final UploadBatchMapper uploadBatchMapper;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public AdvisoryDraftService(AdvisoryDraftMapper draftMapper, AdvisoryExtractionMapper extractionMapper,
			AdvisoryReviewService reviewService, ProductService productService, UploadBatchMapper uploadBatchMapper,
			AuditService auditService, JsonMapper jsonMapper) {
		this.draftMapper = draftMapper;
		this.extractionMapper = extractionMapper;
		this.reviewService = reviewService;
		this.productService = productService;
		this.uploadBatchMapper = uploadBatchMapper;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	// ------------------------------------------------------------------ 조회

	/** 관리자 요청 목록의 검토 요청(승인 대기). 승인·반려는 기존 approve·reject를 쓴다. */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public PageResponse<ReviewRequestView> reviewRequests(Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		requireNoErrors(errors, "review request query rejected");
		long total = draftMapper.countReviewRequests();
		List<ReviewRequestView> items = draftMapper.selectReviewRequests(pageSize, (long) pageNo * pageSize).stream()
				.map(AdvisoryDraftService::toReviewRequest).toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	/** 승인 대기 검토 요청 수(요청 목록 탭 표시). */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public long reviewRequestCount() {
		return draftMapper.countReviewRequests();
	}

	private static ReviewRequestView toReviewRequest(ReviewRequestRow r) {
		return new ReviewRequestView(r.revisionId, r.advisoryId, r.revNo, r.rowVersion, r.basedOnRevisionId != null,
				r.originReceiptId, r.reportMonth, r.title, r.source, r.submittedAt, r.submittedByLogin, r.cveCount,
				r.productCount, r.pendingProductRequests);
	}

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public DraftView view(UUID revisionId) {
		return buildView(requireRevision(revisionId));
	}

	// ------------------------------------------------------------------ 편집본

	/** 자동 후보로 편집본을 만든다. 이미 있으면 그대로 돌려준다(멱등). 1판 초안만. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView create(UUID revisionId, Integer expectedRowVersion, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		if (draftMapper.selectDraft(revisionId) != null) {
			return buildView(review);
		}
		requireRowVersion(expectedRowVersion, review.rowVersion);
		if (!RevisionStatus.DRAFT.name().equals(review.status) || review.revNo != 1 || review.linkedAdvisoryId != null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "draft create not allowed");
		}
		ReviewDetail detail = reviewService.detail(review.originReceiptId);
		DraftContent content = DraftRules.normalize(
				DraftRules.fromCandidates(detail.cves(), detail.candidates(), productService::uniqueActiveMatch));
		draftMapper.insertDraft(revisionId, toJson(content), review.rulesVersion, actor.userId());
		if (draftMapper.touchDraft(revisionId, review.rowVersion, review.sourceInput, review.reviewNote,
				actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "draft create lost");
		}
		audit(actor, AuditAction.ADVISORY_DRAFT_CREATE, revisionId, AuditDetail.builder()
				.put("cves", content.cves().size())
				.put("products", content.products().size())
				.build());
		return buildView(requireRevision(revisionId));
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView save(UUID revisionId, SaveCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		requireEditable(review);
		if (draftMapper.selectDraft(revisionId) == null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "draft not created");
		}
		DraftContent content = DraftRules.retainAcks(DraftRules.normalize(
				command.content() == null ? new DraftContent(List.of(), List.of()) : command.content()),
				signals(review, 0));
		String sourceInput = DraftRules.sourceOverride(command.sourceInput(), review.originSource);
		String reviewNote = DraftRules.blankToNull(command.reviewNote());
		List<FieldErrorItem> errors = new ArrayList<>(DraftRules.structureErrors(content, sourceInput, reviewNote));
		JsonbValue json = toJson(content);
		if (json.json().length() > MAX_CONTENT_CHARS) {
			errors.add(new FieldErrorItem("content", "TOO_LARGE", "편집본이 너무 큽니다. 행이나 문구를 줄여 주세요."));
		}
		requireNoErrors(errors, "draft rejected");
		draftMapper.updateDraft(revisionId, json, actor.userId());
		if (draftMapper.touchDraft(revisionId, command.expectedRowVersion(), sourceInput, reviewNote,
				actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "draft save lost");
		}
		audit(actor, AuditAction.ADVISORY_DRAFT_SAVE, revisionId, AuditDetail.builder()
				.put("cves", content.cves().size())
				.put("products", content.products().size())
				.build());
		return buildView(requireRevision(revisionId));
	}

	// ------------------------------------------------------------------ 상태 전이

	/**
	 * 검토 완료 저장(검토 요청, D-047-7, D-067): 승인 검사와 같은 판정({@link DraftRules#computeFlags})을 서버가 다시
	 * 계산해 승인 불가·확인하지 않은 확인 권장이 남으면 거부한다. 후보가 바뀐 뒤 다시 보관하지 않았으면 거부한다.
	 * <p>
	 * {@code command.reason}은 공통 검토 의견이다(일괄 저장). 판에 근거·검토 의견이 없을 때만 넣는다.
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView submit(UUID revisionId, DecisionCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		requireEditable(review);
		DraftContent content = requireContent(revisionId);
		String note = review.reviewNote;
		boolean noteAdded = false;
		if (DraftRules.isBlank(note) && !DraftRules.isBlank(command.reason())) {
			note = DraftRules.blankToNull(command.reason());
			noteAdded = true;
		}
		requireNoErrors(approvalCheck(review, content, note), "submit rejected");
		if (noteAdded) {
			// 공통 의견을 판에 넣고(row_version + 1) 같은 트랜잭션에서 상태를 바꾼다. 행 잠금은 이미 잡았다.
			if (draftMapper.touchDraft(revisionId, review.rowVersion, review.sourceInput, note, actor.userId()) != 1) {
				throw new BusinessException(ErrorCode.REVISION_CONFLICT, "submit note lost");
			}
			review = requireRevision(revisionId);
		}
		transition(review, List.of(RevisionStatus.DRAFT), RevisionStatus.REVIEW_REQUIRED, true, false, null, null,
				actor);
		audit(actor, AuditAction.ADVISORY_SUBMIT, revisionId, AuditDetail.builder()
				.put("products", content.products().size())
				.put("commonNote", noteAdded)
				.build());
		return buildView(requireRevision(revisionId));
	}

	/** 반려: 검토 요청을 초안으로 되돌린다. 사유 필수. */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public DraftView reject(UUID revisionId, DecisionCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		String reason = requireReason(command.reason());
		transition(review, List.of(RevisionStatus.REVIEW_REQUIRED), RevisionStatus.DRAFT, false, true, reason, null,
				actor);
		audit(actor, AuditAction.ADVISORY_REJECT, revisionId, AuditDetail.builder().build());
		return buildView(requireRevision(revisionId));
	}

	/** 추가자료 필요(보류). 초안 또는 검토 요청에서. 사유 필수. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView defer(UUID revisionId, DecisionCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		String reason = requireReason(command.reason());
		transition(review, List.of(RevisionStatus.DRAFT, RevisionStatus.REVIEW_REQUIRED), RevisionStatus.DEFERRED,
				false, false, null, reason, actor);
		audit(actor, AuditAction.ADVISORY_DEFER, revisionId, AuditDetail.builder().put("from", review.status).build());
		return buildView(requireRevision(revisionId));
	}

	/** 추가자료 필요를 다시 초안으로. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView reopen(UUID revisionId, DecisionCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		transition(review, List.of(RevisionStatus.DEFERRED), RevisionStatus.DRAFT, false, false, null, null, actor);
		audit(actor, AuditAction.ADVISORY_REOPEN, revisionId, AuditDetail.builder().build());
		return buildView(requireRevision(revisionId));
	}

	/**
	 * 승인(D-047-7, D-052-3·5). 편집본을 승인 규칙으로 옮긴다.
	 * <ol>
	 * <li>검토 요청 상태와 row_version 확인, 승인 조건 재검사</li>
	 * <li>상충 확인: 있으면 관리자 확인과 사유가 없을 때 409 CONFIRMATION_REQUIRED</li>
	 * <li>정정판이면 이전 승인판을 SUPERSEDED로</li>
	 * <li>CVE가 하나도 없고 제품 행이 있으면 내부 ID(P27-YYYY-NNNN)를 부여, 이미 있으면 재사용</li>
	 * </ol>
	 * 승인끼리는 하나의 트랜잭션 advisory lock으로 직렬화해 상충 판단과 내부 ID 순번이 겹치지 않게 한다.
	 */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public ApproveResult approve(UUID revisionId, ApproveCommand command, ActorContext actor) {
		uploadBatchMapper.lockTransaction(APPROVE_LOCK);
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		if (!RevisionStatus.REVIEW_REQUIRED.name().equals(review.status) || review.linkedAdvisoryId != null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "revision not submitted");
		}
		DraftContent content = requireContent(revisionId);
		requireNoErrors(approvalCheck(review, content, review.reviewNote), "approve rejected");
		String note = DraftRules.blankToNull(command.note());
		if (note != null && note.length() > MAX_REASON) {
			throw validation("note", "TOO_LONG", "1000자 이내로 입력해 주세요.");
		}
		List<ConflictView> conflicts = conflicts(content, review.advisoryId);
		if (!conflicts.isEmpty()) {
			if (!command.confirmConflict()) {
				throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "conflict confirmation required",
						List.of(new FieldErrorItem("conflicts", "CONFLICT",
								"같은 CVE·표준 제품에 조건이 다른 승인 규칙이 " + conflicts.size()
										+ "건 있습니다. 확인하고 사유를 입력한 뒤 승인해 주세요.")));
			}
			if (note == null) {
				throw validation("note", "REQUIRED", "상충을 확인한 사유를 입력해 주세요.");
			}
		}
		if (review.revNo > 1) {
			draftMapper.supersedeApproved(review.advisoryId, actor.userId());
		}
		transition(review, List.of(RevisionStatus.REVIEW_REQUIRED), RevisionStatus.APPROVED, false, true, note, null,
				actor);
		Persisted persisted = persistRules(review, content, actor);
		audit(actor, AuditAction.ADVISORY_APPROVE, revisionId, AuditDetail.builder()
				.put("revNo", review.revNo)
				.put("vulnerabilities", persisted.vulnerabilities())
				.put("products", persisted.products())
				.put("rules", persisted.rules())
				.put("conflicts", conflicts.size())
				.put("internalId", persisted.internalIdentifier() != null)
				.build());
		return new ApproveResult(buildView(requireRevision(revisionId)), persisted.internalIdentifier(),
				persisted.vulnerabilities(), persisted.products(), persisted.rules());
	}

	// ------------------------------------------------------------------ 재수신 연결

	/**
	 * 재수신 연결(D-052-2): 이 수신 행(1판, 초안·추가자료 필요)을 같은 공지 후보 행의 공지에 연결한다.
	 * 새 판을 만들지 않고, 연결한 행은 편집·승인하지 않는다. 연결 대상은 다른 공지로 등록된 행이며
	 * 그 공지 자신이 다른 공지에 연결되어 있으면 안 된다(연결 사슬 방지).
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView link(UUID revisionId, LinkCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		if (command.targetReceiptId() == null) {
			throw validation("targetReceiptId", "REQUIRED", "연결할 공지를 고르세요.");
		}
		if (review.revNo != 1 || review.linkedAdvisoryId != null || review.linkedCount > 0
				|| !(RevisionStatus.DRAFT.name().equals(review.status)
						|| RevisionStatus.DEFERRED.name().equals(review.status))) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "link not allowed");
		}
		LinkTargetRow target = draftMapper.selectLinkTarget(command.targetReceiptId());
		if (target == null || target.advisoryId.equals(review.advisoryId) || target.linkedAdvisoryId != null) {
			throw validation("targetReceiptId", "NOT_LINKABLE", "연결할 수 없는 공지입니다. 추출을 마친 다른 공지를 고르세요.");
		}
		if (!isSameAdvisoryCandidate(review.originReceiptId, command.targetReceiptId())) {
			throw validation("targetReceiptId", "NOT_CANDIDATE", "같은 출처·제목의 공지 후보만 연결할 수 있습니다.");
		}
		if (draftMapper.setLink(revisionId, command.expectedRowVersion(), target.advisoryId, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "link lost");
		}
		audit(actor, AuditAction.ADVISORY_LINK, revisionId, AuditDetail.builder()
				.put("linkedAdvisoryId", target.advisoryId)
				.build());
		return buildView(requireRevision(revisionId));
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DraftView unlink(UUID revisionId, DecisionCommand command, ActorContext actor) {
		ReviewRow review = lockRevision(revisionId);
		requireRowVersion(command.expectedRowVersion(), review.rowVersion);
		if (review.linkedAdvisoryId == null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "not linked");
		}
		if (draftMapper.clearLink(revisionId, command.expectedRowVersion(), actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "unlink lost");
		}
		audit(actor, AuditAction.ADVISORY_UNLINK, revisionId, AuditDetail.builder()
				.put("linkedAdvisoryId", review.linkedAdvisoryId)
				.build());
		return buildView(requireRevision(revisionId));
	}

	// ------------------------------------------------------------------ 정정판

	/**
	 * 정정판 만들기(SCR-05 [수정 후보 생성], D-052-2). 승인판 편집본을 복사한 새 판(DRAFT)을 만든다.
	 * 효력 종료한 제품 행은 빼고, 근거·검토 의견은 비운다(새로 입력). 진행 중인 판이 있으면 409.
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public CorrectionResult createCorrection(UUID advisoryId, CorrectionCommand command, ActorContext actor) {
		UUID approvedId = draftMapper.selectApprovedRevisionId(advisoryId);
		if (approvedId == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "approved revision");
		}
		ReviewRow approved = lockRevision(approvedId);
		requireRowVersion(command.expectedRowVersion(), approved.rowVersion);
		if (!RevisionStatus.APPROVED.name().equals(approved.status)) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "revision not approved");
		}
		if (draftMapper.selectOpenRevisionId(advisoryId) != null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "open revision exists");
		}
		DraftContent source = requireContent(approvedId);
		Set<Integer> retired = new HashSet<>(draftMapper.selectRetiredSeqs(approvedId));
		DraftContent copy = DraftRules.correctionCopy(source, retired);
		int revNo = draftMapper.selectMaxRevNo(advisoryId) + 1;
		UUID revisionId = draftMapper.insertCorrection(advisoryId, revNo, approvedId, actor.userId());
		if (revisionId == null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "correction insert lost");
		}
		draftMapper.insertDraft(revisionId, toJson(copy), approved.rulesVersion, actor.userId());
		ReviewRow created = requireRevision(revisionId);
		if (draftMapper.touchDraft(revisionId, created.rowVersion, approved.sourceInput, null, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "correction init lost");
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ADVISORY_CORRECTION_CREATE,
				AuditObjectType.ADVISORY, AuditOutcome.SUCCESS))
				.objectId(advisoryId)
				.detail(AuditDetail.builder()
						.put("revisionId", revisionId)
						.put("revNo", revNo)
						.put("retiredSkipped", retired.size())
						.build())
				.build());
		return new CorrectionResult(revisionId, revNo);
	}

	// ------------------------------------------------------------------ 제품 등록 요청

	/** 편집 중 표준 제품이 없을 때 등록 요청(D-047-6). 같은 판·이름의 처리 전 요청이 있으면 그 요청을 돌려준다. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public ProductService.RequestCreated requestProduct(UUID revisionId, String vendorRaw, String productRaw,
			ProductInput proposal, String note, ActorContext actor) {
		requireRevision(revisionId);
		return productService.createRequest(revisionId, vendorRaw, productRaw, proposal, note, actor);
	}

	// ------------------------------------------------------------------ 내부: 승인 규칙

	record Persisted(String internalIdentifier, int vulnerabilities, int products, int rules) {
	}

	private Persisted persistRules(ReviewRow review, DraftContent content, ActorContext actor) {
		Map<String, UUID> cveIds = new LinkedHashMap<>();
		for (DraftCve cve : content.cves()) {
			if (cve.excluded()) {
				continue;
			}
			UUID id = vulnerabilityId(cve.cveId(), "CVE", actor);
			cveIds.put(cve.cveId(), id);
			draftMapper.insertAdvisoryVulnerability(review.id, id, cve.origin(),
					DraftModels.ORIGIN_MANUAL.equals(cve.origin()) ? cve.reason() : null);
		}
		String internalIdentifier = null;
		UUID internalId = null;
		if (cveIds.isEmpty() && !content.products().isEmpty()) {
			internalId = internalVulnerability(review, actor);
			internalIdentifier = draftMapper.selectIdentifier(internalId);
			draftMapper.insertAdvisoryVulnerability(review.id, internalId, "INTERNAL", null);
		}
		Map<UUID, ProductRow> products = productService.productsByIds(productIds(content));
		int rules = 0;
		for (int i = 0; i < content.products().size(); i++) {
			DraftProduct p = content.products().get(i);
			UUID affectedId = draftMapper.insertAffectedProduct(review.id, i + 1, p.productId(), p.vendorRaw(),
					p.productRaw(), p.qualifiers(), p.configCheckRequired(), p.fixedVersion(), p.fixedRaw(),
					p.evidenceLine(), p.evidenceText(), DraftRules.signature(p), actor.userId());
			Set<UUID> applies = new LinkedHashSet<>();
			if (internalId != null) {
				applies.add(internalId);
			} else {
				for (String cve : p.cveIds()) {
					applies.add(cveIds.get(cve));
				}
			}
			draftMapper.insertAffectedProductVulnerabilities(affectedId, applies);
			String scheme = products.get(p.productId()).versionScheme;
			List<VersionRuleWrite> rows = new ArrayList<>();
			for (DraftCondition c : p.conditions()) {
				rows.add(new VersionRuleWrite(rows.size() + 1, scheme, c.kind(), c.lower(), c.lowerInclusive(),
						c.upper(), c.upperInclusive(), c.exact(), c.branch(), c.raw(), toJson(c.flags())));
			}
			if (!rows.isEmpty()) {
				draftMapper.insertVersionRules(affectedId, rows);
				rules += rows.size();
			}
		}
		int vulnerabilities = cveIds.size() + (internalId == null ? 0 : 1);
		return new Persisted(internalIdentifier, vulnerabilities, content.products().size(), rules);
	}

	private UUID vulnerabilityId(String identifier, String type, ActorContext actor) {
		draftMapper.insertVulnerability(identifier, type, actor.userId());
		return draftMapper.selectVulnerabilityId(identifier, type);
	}

	/** 공지의 내부 ID. 이미 있으면 재사용(정정판), 없으면 승인 연도(KST)의 다음 순번으로 만든다. */
	private UUID internalVulnerability(ReviewRow review, ActorContext actor) {
		if (review.internalVulnerabilityId != null) {
			return review.internalVulnerabilityId;
		}
		int year = uploadBatchMapper.selectNow().atZoneSameInstant(DISPLAY_ZONE).getYear();
		int no = draftMapper.nextInternalNo(year);
		if (no > MAX_INTERNAL_NO) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "internal id sequence exhausted");
		}
		UUID id = vulnerabilityId(internalIdentifier(year, no), "INTERNAL", actor);
		if (draftMapper.setInternalVulnerability(review.advisoryId, id) != 1) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "internal id already set");
		}
		return id;
	}

	static String internalIdentifier(int year, int no) {
		return String.format(java.util.Locale.ROOT, "P27-%04d-%04d", year, no);
	}

	// ------------------------------------------------------------------ 내부: 상충

	/**
	 * 편집본의 (CVE, 표준 제품)별 조건 서명과 다른 공지의 승인판 서명을 비교한다. 다르면 상충, 같으면 중복(상충 아님).
	 */
	List<ConflictView> conflicts(DraftContent content, UUID advisoryId) {
		Map<String, String> mine = DraftRules.cveProductSignatures(content);
		if (mine.isEmpty()) {
			return List.of();
		}
		Set<String> cves = new LinkedHashSet<>();
		Set<UUID> products = new LinkedHashSet<>();
		for (String key : mine.keySet()) {
			int slash = key.indexOf('/');
			cves.add(key.substring(0, slash));
			products.add(UUID.fromString(key.substring(slash + 1)));
		}
		Map<String, List<SignatureRow>> others = new LinkedHashMap<>();
		for (SignatureRow row : draftMapper.selectApprovedSignatures(cves, products, advisoryId)) {
			others.computeIfAbsent(row.cveId + "/" + row.productId + "/" + row.revisionId, k -> new ArrayList<>())
					.add(row);
		}
		List<ConflictView> result = new ArrayList<>();
		others.forEach((key, rows) -> {
			SignatureRow first = rows.get(0);
			String draftSignature = mine.get(first.cveId + "/" + first.productId);
			if (draftSignature == null) {
				return;
			}
			String otherSignature = DraftRules.aggregate(rows.stream().map(r -> r.signature).toList());
			if (!otherSignature.equals(draftSignature)) {
				result.add(new ConflictView(first.cveId, first.productId, first.productLabel, first.advisoryId,
						first.revisionId, first.revNo, first.originReceiptId, first.reportMonth, first.title,
						otherSignature, draftSignature));
			}
		});
		return result;
	}

	// ------------------------------------------------------------------ 내부: 검사

	/** 검토 완료 저장·승인 검사(D-067): 판정 표시를 다시 계산해 막는 것만 오류로 돌려준다. */
	private List<FieldErrorItem> approvalCheck(ReviewRow review, DraftContent content, String reviewNote) {
		Map<UUID, ProductRef> refs = productRefs(productService.productsByIds(productIds(content)));
		List<DraftFlag> flags = DraftRules.computeFlags(content, context(review, reviewNote, refs), signals(review, 0));
		return DraftRules.saveErrors(flags, reviewNote);
	}

	private static Map<UUID, ProductRef> productRefs(Map<UUID, ProductRow> rows) {
		Map<UUID, ProductRef> refs = new HashMap<>();
		rows.forEach((id, row) -> refs.put(id, new ProductRef(id, row.versionScheme, "ACTIVE".equals(row.status))));
		return refs;
	}

	private static ApprovalContext context(ReviewRow review, String reviewNote, Map<UUID, ProductRef> refs) {
		return new ApprovalContext("CANDIDATE".equals(review.originReceiptStatus),
				DraftRules.isBlank(review.originSource), review.sourceInput, reviewNote, refs);
	}

	/** 추출 표시는 수신 원문에서 추출한 1판에만 적용한다(정정판은 이미 승인을 거친 편집본을 복사한다). */
	static ReviewSignals signals(ReviewRow review, int conflicts) {
		boolean first = review.revNo == 1;
		return new ReviewSignals(review.candidateChanged, first && review.attachmentOnly, first && review.truncated,
				review.affectedSection, conflicts);
	}

	private static boolean inProgress(ReviewRow review) {
		return review.linkedAdvisoryId == null && (RevisionStatus.DRAFT.name().equals(review.status)
				|| RevisionStatus.REVIEW_REQUIRED.name().equals(review.status)
				|| RevisionStatus.DEFERRED.name().equals(review.status));
	}

	private boolean isSameAdvisoryCandidate(UUID receiptId, UUID targetReceiptId) {
		ReviewReceiptRow receipt = extractionMapper.selectReceipt(receiptId);
		if (receipt == null || receipt.getTitle() == null || receipt.getTitle().isBlank()) {
			return false;
		}
		return extractionMapper.selectSameAdvisoryCandidates(receiptId, receipt.getTitle(), receipt.getSource(),
				AdvisoryReviewService.MAX_SAME_ADVISORIES).stream()
				.anyMatch(row -> targetReceiptId.equals(row.getReceiptId()));
	}

	private static void requireEditable(ReviewRow review) {
		if (!RevisionStatus.DRAFT.name().equals(review.status) || review.linkedAdvisoryId != null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "revision not editable");
		}
	}

	private static String requireReason(String raw) {
		String reason = DraftRules.blankToNull(raw);
		if (reason == null) {
			throw validation("reason", "REQUIRED", "사유를 입력해 주세요.");
		}
		if (reason.length() > MAX_REASON) {
			throw validation("reason", "TOO_LONG", "1000자 이내로 입력해 주세요.");
		}
		return reason;
	}

	private void transition(ReviewRow review, List<RevisionStatus> from, RevisionStatus to, boolean submitted,
			boolean decided, String decisionNote, String deferReason, ActorContext actor) {
		List<String> fromNames = from.stream().map(Enum::name).toList();
		if (!fromNames.contains(review.status) || review.linkedAdvisoryId != null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "transition not allowed: " + review.status);
		}
		if (draftMapper.transition(review.id, review.rowVersion, fromNames, to.name(), submitted, decided,
				decisionNote, deferReason, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "transition lost");
		}
	}

	// ------------------------------------------------------------------ 내부: 조회 조립

	private DraftView buildView(ReviewRow review) {
		DraftRow draft = draftMapper.selectDraft(review.id);
		DraftContent content = draft == null ? null : fromJson(draft.content);
		List<ProductLabel> labels = List.of();
		List<RowMatch> rowMatches = List.of();
		List<ConflictView> conflicts = List.of();
		List<DraftFlag> flags = null;
		if (content != null) {
			Map<UUID, ProductRow> productRows = productService.productsByIds(productIds(content));
			labels = productRows.values().stream()
					.map(row -> new ProductLabel(row.id, row.vendorName + " " + row.productName, row.versionScheme,
							row.status))
					.toList();
			rowMatches = new ArrayList<>();
			for (int i = 0; i < content.products().size(); i++) {
				DraftProduct p = content.products().get(i);
				if (p.productId() == null && p.productRaw() != null) {
					List<MatchView> matches = productService.matches(p.vendorRaw(), p.productRaw());
					if (!matches.isEmpty()) {
						rowMatches.add(new RowMatch(i, matches));
					}
				}
			}
			if (RevisionStatus.DRAFT.name().equals(review.status)
					|| RevisionStatus.REVIEW_REQUIRED.name().equals(review.status)) {
				conflicts = conflicts(content, review.advisoryId);
			}
			if (inProgress(review)) {
				flags = DraftRules.computeFlags(content, context(review, review.reviewNote, productRefs(productRows)),
						signals(review, conflicts.size()));
			}
		}
		DraftContent previous = null;
		if (review.basedOnRevisionId != null) {
			DraftRow base = draftMapper.selectDraft(review.basedOnRevisionId);
			previous = base == null ? null : fromJson(base.content);
		}
		List<LinkedReceiptView> linked = draftMapper.selectLinkedReceipts(review.advisoryId).stream()
				.map(r -> new LinkedReceiptView(r.receiptId, r.revisionId, r.reportMonth, r.originalFilename,
						r.sheetName, r.rowNo, r.status, r.linkedAt, r.linkedByLogin))
				.toList();
		return new DraftView(toState(review), content, draft == null ? null : draft.baseRulesVersion,
				draft == null ? null : draft.updatedAt, draft == null ? null : draft.updatedByLogin, labels,
				rowMatches, conflicts, linked, previous, flags, flags == null ? null : DraftFlags.summarize(flags));
	}

	private static ReviewState toState(ReviewRow r) {
		return new ReviewState(r.id, r.advisoryId, r.revNo, r.originReceiptId, r.basedOnRevisionId, r.status,
				r.rowVersion, r.sourceInput, r.reviewNote, DraftRules.isBlank(r.originSource),
				"CANDIDATE".equals(r.originReceiptStatus), r.submittedAt, r.submittedByLogin, r.decidedAt,
				r.decidedByLogin, r.decisionNote, r.deferReason, r.linkedAdvisoryId, r.linkedOriginReceiptId,
				r.linkedAt, r.linkedByLogin, r.candidateChanged, r.internalIdentifier, r.linkedCount,
				DraftRules.blankToNull(r.originSource));
	}

	private static Set<UUID> productIds(DraftContent content) {
		Set<UUID> ids = new LinkedHashSet<>();
		for (DraftProduct p : content.products()) {
			if (p.productId() != null) {
				ids.add(p.productId());
			}
		}
		return ids;
	}

	private ReviewRow requireRevision(UUID revisionId) {
		ReviewRow review = draftMapper.selectReview(revisionId);
		if (review == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "advisory revision");
		}
		return review;
	}

	private ReviewRow lockRevision(UUID revisionId) {
		ReviewRow review = draftMapper.selectReviewForUpdate(revisionId);
		if (review == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "advisory revision");
		}
		return review;
	}

	private DraftContent requireContent(UUID revisionId) {
		DraftRow draft = draftMapper.selectDraft(revisionId);
		if (draft == null) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "draft not created");
		}
		return fromJson(draft.content);
	}

	private DraftContent fromJson(JsonbValue value) {
		try {
			return jsonMapper.readValue(value.json(), DraftContent.class);
		} catch (JacksonException e) {
			// 저장 값은 서버가 만든 JSON이다. 읽을 수 없으면 내용을 로그에 남기지 않고 실패로 처리한다.
			throw new IllegalStateException("Stored advisory draft could not be read", e);
		}
	}

	private JsonbValue toJson(Object value) {
		return new JsonbValue(jsonMapper.writeValueAsString(value));
	}

	private static void requireRowVersion(Integer expected, int actual) {
		if (expected == null || expected != actual) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "row version mismatch");
		}
	}

	private static void requireNoErrors(List<FieldErrorItem> errors, String logDetail) {
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, logDetail, errors);
		}
	}

	private static BusinessException validation(String field, String code, String message) {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, field + " " + code,
				List.of(new FieldErrorItem(field, code, message)));
	}

	private void audit(ActorContext actor, AuditAction action, UUID revisionId, AuditDetail detail) {
		auditService.record(actor.audit(AuditEntry.builder(action, AuditObjectType.ADVISORY_REVISION,
				AuditOutcome.SUCCESS))
				.objectId(revisionId)
				.detail(detail)
				.build());
	}

}
