package com.security.persistence.advisory;

import java.util.UUID;

/**
 * 추출 검토 목록 검색 조건(SCR-04). 값 검증·LIKE escape는 서비스가 하고 Mapper는 바인딩만 한다.
 */
public class ReviewSearchCriteria {

	private final UUID batchId;
	private final String reportMonth;
	private final String sourcePattern;
	private final boolean notExtracted;
	private final String revisionStatus;
	private final String titlePattern;
	private final String cveId;
	private final Integer rowNumber;
	private final int limit;
	private final long offset;

	/**
	 * @param batchId        업로드 ID. null이면 전체
	 * @param reportMonth    기준월 YYYY-MM. null이면 전체
	 * @param sourcePattern  출처 ILIKE 패턴(escape 완료). null이면 전체
	 * @param notExtracted   true면 아직 추출하지 않은 수신 행만
	 * @param revisionStatus 공지 판 상태. null이면 전체(notExtracted와 함께 쓰지 않는다)
	 * @param titlePattern   제목 ILIKE 패턴(escape 완료). null이면 전체
	 * @param cveId          CVE 후보 정확히 일치(대문자). null이면 전체
	 * @param rowNumber      엑셀 행 번호 정확히 일치(1 이상). null이면 전체
	 * @param limit          페이지 크기
	 * @param offset         건너뛸 행 수
	 */
	public ReviewSearchCriteria(UUID batchId, String reportMonth, String sourcePattern, boolean notExtracted,
			String revisionStatus, String titlePattern, String cveId, Integer rowNumber, int limit, long offset) {
		this.batchId = batchId;
		this.reportMonth = reportMonth;
		this.sourcePattern = sourcePattern;
		this.notExtracted = notExtracted;
		this.revisionStatus = revisionStatus;
		this.titlePattern = titlePattern;
		this.cveId = cveId;
		this.rowNumber = rowNumber;
		this.limit = limit;
		this.offset = offset;
	}

	public UUID getBatchId() {
		return batchId;
	}

	public String getReportMonth() {
		return reportMonth;
	}

	public String getSourcePattern() {
		return sourcePattern;
	}

	public boolean isNotExtracted() {
		return notExtracted;
	}

	public String getRevisionStatus() {
		return revisionStatus;
	}

	public String getTitlePattern() {
		return titlePattern;
	}

	public String getCveId() {
		return cveId;
	}

	public Integer getRowNumber() {
		return rowNumber;
	}

	public int getLimit() {
		return limit;
	}

	public long getOffset() {
		return offset;
	}

}
