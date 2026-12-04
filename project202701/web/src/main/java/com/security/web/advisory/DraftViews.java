package com.security.web.advisory;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.product.ProductModels.MatchView;

/**
 * 공지 편집·검토 요청·승인 API 응답과 요청(sub01 SCR-04 편집·비교 탭, DEV-02-02·03, D-052).
 */
public final class DraftViews {

	private DraftViews() {
	}

	/** 판의 검토 상태. */
	public record ReviewState(UUID revisionId, UUID advisoryId, int revNo, UUID originReceiptId,
			UUID basedOnRevisionId, String status, int rowVersion, String sourceInput, String reviewNote,
			boolean sourceMissing, boolean receiptIncomplete, OffsetDateTime submittedAt, String submittedBy,
			OffsetDateTime decidedAt, String decidedBy, String decisionNote, String deferReason, UUID linkedAdvisoryId,
			UUID linkedOriginReceiptId, OffsetDateTime linkedAt, String linkedBy, boolean candidateChanged,
			String internalIdentifier, int linkedCount, String originSource) {
	}

	/**
	 * 관리자 요청 목록의 검토 요청 한 행.
	 *
	 * @param correction 정정판인지
	 * @param pendingProductRequests 이 판에서 낸 처리 대기 제품 등록 요청 수
	 */
	public record ReviewRequestView(UUID revisionId, UUID advisoryId, int revNo, int rowVersion, boolean correction,
			UUID originReceiptId, String reportMonth, String title, String source, OffsetDateTime submittedAt,
			String submittedBy, int cveCount, int productCount, int pendingProductRequests) {
	}

	/** 편집본이 참조하는 표준 제품 표시 정보. */
	public record ProductLabel(UUID id, String label, String versionScheme, String status) {
	}

	/** 표준 제품을 아직 고르지 않은 행의 이름 일치 결과(여럿이면 확인 필요, D-050-3). */
	public record RowMatch(int index, List<MatchView> matches) {
	}

	/** 같은 CVE·표준 제품의 다른 공지 승인 규칙과 조건이 다름(상충, D-052-3). */
	public record ConflictView(String cveId, UUID productId, String productLabel, UUID otherAdvisoryId,
			UUID otherRevisionId, int otherRevNo, UUID otherReceiptId, String otherReportMonth, String otherTitle,
			String otherSignature, String draftSignature) {
	}

	public record LinkedReceiptView(UUID receiptId, UUID revisionId, String reportMonth, String originalFilename,
			String sheetName, int rowNumber, String status, OffsetDateTime linkedAt, String linkedBy) {
	}

	/**
	 * 편집 화면 전체.
	 *
	 * @param content          편집본(아직 만들지 않았으면 null)
	 * @param previousApproved 정정판이면 바탕 승인판 편집본(비교 탭), 아니면 null
	 * @param conflicts        진행 중인 판일 때만 계산
	 */
	public record DraftView(ReviewState state, DraftContent content, String baseRulesVersion,
			OffsetDateTime draftUpdatedAt, String draftUpdatedBy, List<ProductLabel> products, List<RowMatch> rowMatches,
			List<ConflictView> conflicts, List<LinkedReceiptView> linkedReceipts, DraftContent previousApproved) {
	}

	/** 편집본 저장. */
	public record SaveCommand(DraftContent content, String sourceInput, String reviewNote,
			Integer expectedRowVersion) {
	}

	/**
	 * 승인.
	 *
	 * @param confirmConflict 상충을 확인했는지(상충이 있으면 필수, 사유 note 필수)
	 */
	public record ApproveCommand(Integer expectedRowVersion, boolean confirmConflict, String note) {
	}

	/** 반려·추가자료 필요·다시 열기·검토 요청·연결 해제 등 사유가 있거나 없는 상태 전이. */
	public record DecisionCommand(Integer expectedRowVersion, String reason) {
	}

	public record LinkCommand(Integer expectedRowVersion, UUID targetReceiptId) {
	}

	/** 정정판 만들기: 화면이 본 승인판 row_version. */
	public record CorrectionCommand(Integer expectedRowVersion) {
	}

	public record CorrectionResult(UUID revisionId, int revNo) {
	}

	public record ApproveResult(DraftView view, String internalIdentifier, int vulnerabilityCount, int productCount,
			int ruleCount) {
	}

}
