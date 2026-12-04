package com.security.web.advisory;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 공지 추출 검토 API 입출력(sub01 DEV-02-01, SCR-04, D-047). 후보는 모두 "자동 추출 후보"이며 판정에 쓰지 않는다.
 */
public final class AdvisoryReviewModels {

	private AdvisoryReviewModels() {
	}

	/**
	 * 목록 조건(요청 원문). 검증은 서비스가 한다.
	 *
	 * @param reportMonth 기준월(YYYY-MM)
	 * @param source      출처 검색어
	 * @param status      추출 상태: NOT_EXTRACTED 또는 공지 판 상태
	 * @param q           제목 검색어 또는 CVE 번호(정확히 일치)
	 * @param row         엑셀 행 번호(정확히 일치). 숫자 검증은 ReviewRules가 해서 필드 오류로 돌려준다
	 * @param batchId     업로드 ID
	 * @param page        페이지(0부터)
	 * @param size        페이지 크기(20/50/100)
	 */
	public record ReviewQuery(String reportMonth, String source, String status, String q, String row, UUID batchId,
			Integer page, Integer size) {
	}

	/**
	 * 목록 행. 추출 전이면 revision 관련 값이 null이다.
	 *
	 * @param rowVersion 판의 row_version(일괄 처리용, 추출 전이면 null)
	 * @param flags      판정 요약(진행 중인 판이고 편집본이 있을 때만, D-067). 상충은 목록에서 계산하지 않는다(편집 화면에서 본다).
	 */
	public record ReviewItem(UUID receiptId, UUID batchId, String reportMonth, String sheetName, int rowNumber,
			String receiptStatus, String title, String source, UUID revisionId, String revisionStatus, Integer cveCount,
			Integer candidateCount, Boolean attachmentOnly, OffsetDateTime extractedAt, Integer revNo, boolean linked,
			Integer rowVersion, DraftFlags.FlagSummary flags) {
	}

	/** 수신 행 원문(원문 탭). 날짜는 원문과 해석 결과 중 원문을 보인다. */
	public record ReceiptView(UUID id, UUID batchId, String reportMonth, String originalFilename, String sheetName,
			int rowNumber, String status, List<String> warnings, String tenantName, String registered, String source,
			String title, String content, String requiredAction, String remark, String actionDetail,
			String actionDue, String completed) {
	}

	/** 공지 판 요약. */
	public record RevisionView(UUID id, UUID advisoryId, int revNo, String status, String rulesVersion,
			OffsetDateTime extractedAt, String extractedBy, int cveCount, int candidateCount, boolean affectedSection,
			boolean attachmentOnly, boolean truncated, int rowVersion, boolean linked) {
	}

	/** CVE 후보. */
	public record CveView(String cveId, int occurrences, int firstLine) {
	}

	/**
	 * 조건 후보(저장된 JSON).
	 *
	 * @param kind  RANGE, EXACT, BRANCH_ALL, RAW_ONLY
	 * @param flags BRANCH_ESTIMATED, REVIEW_REQUIRED, VENDOR_SPECIFIC, WILDCARD, UNPARSED
	 */
	public record ConditionView(String kind, String lower, boolean lowerInclusive, String upper,
			boolean upperInclusive, String exact, String branch, List<String> flags, String raw) {
	}

	/** 영향 제품 후보. */
	public record CandidateView(int seq, String cveId, String vendor, String product, String affected, String fixed,
			String fixedVersion, String form, int lineNo, String evidence, List<ConditionView> conditions) {
	}

	/** 같은 출처·제목의 다른 수신 행(보여 주기만, D-047-2). */
	public record SameAdvisoryView(UUID receiptId, String reportMonth, String originalFilename, String sheetName,
			int rowNumber, String revisionStatus, UUID advisoryId, UUID linkedAdvisoryId) {
	}

	/**
	 * 추출 검토 상세.
	 *
	 * @param receipt             원문
	 * @param revision            공지 판(추출 전이면 null)
	 * @param cves                CVE 후보
	 * @param candidates          영향 제품 후보
	 * @param sameAdvisories      같은 공지 후보(최대 20건)
	 * @param currentRulesVersion 현재 추출 규칙 버전(판의 규칙 버전과 다르면 다시 추출 안내)
	 */
	public record ReviewDetail(ReceiptView receipt, RevisionView revision, List<CveView> cves,
			List<CandidateView> candidates, List<SameAdvisoryView> sameAdvisories, String currentRulesVersion) {
	}

	/**
	 * 후보 추출 요청.
	 *
	 * @param rerun              이미 추출한 초안을 다시 추출할지(false면 기존 결과를 돌려준다)
	 * @param expectedRowVersion 다시 추출할 때 화면이 읽은 판의 row_version
	 */
	public record ExtractCommand(boolean rerun, Integer expectedRowVersion) {
	}

	/** @param created 이번 요청으로 공지를 새로 등록했는지 */
	public record ExtractResult(ReviewDetail detail, boolean created) {
	}

	/**
	 * 업로드 단위 일괄 추출 결과.
	 *
	 * @param extracted      이번에 등록한 공지 수
	 * @param withCandidates 그중 영향 제품 후보가 있는 공지 수
	 * @param attachmentOnly 그중 "추가자료 필요" 추천 공지 수
	 * @param withoutCve     그중 CVE가 없는 공지 수
	 * @param more           한 번에 처리하는 상한을 넘어 남은 행이 있는지(화면이 이어서 다시 호출한다)
	 * @param drafts         이번에 자동으로 만든 편집본 수(이전에 추출만 해 둔 행 포함, D-067)
	 * @param productRows    그 편집본의 영향 제품 행 수
	 * @param productLinked  그중 표준 제품을 자동으로 연결한 행 수(이름이 하나로만 맞을 때만)
	 * @param reextracted    이전 규칙으로 추출한 초안 중 새 규칙으로 다시 추출한 수(편집본은 새 후보로 다시 만듦, D-068)
	 * @param skippedEdited  이전 규칙 초안 중 담당자가 편집본을 고쳐 건너뛴 수(건별 [다시 추출]로 처리)
	 */
	public record BatchExtractResult(UUID batchId, int extracted, int withCandidates, int attachmentOnly,
			int withoutCve, boolean more, int drafts, int productRows, int productLinked, int reextracted,
			int skippedEdited) {
	}

}
