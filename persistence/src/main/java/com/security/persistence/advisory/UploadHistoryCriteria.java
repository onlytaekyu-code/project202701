package com.security.persistence.advisory;

import java.time.OffsetDateTime;

/**
 * 업로드 이력 검색 조건(SCR-06). 값 검증·LIKE escape는 서비스가 하고 Mapper는 바인딩만 한다.
 */
public class UploadHistoryCriteria {

	private final String kind;
	private final OffsetDateTime createdFrom;
	private final OffsetDateTime createdTo;
	private final String reportMonth;
	private final String status;
	private final String filenamePattern;
	private final String sourcePattern;
	private final String sortField;
	private final boolean sortDesc;
	private final int limit;
	private final long offset;

	/**
	 * @param kind            업로드 종류(ADVISORY)
	 * @param createdFrom     등록 시각 하한(포함). null이면 제한 없음
	 * @param createdTo       등록 시각 상한(제외). null이면 제한 없음
	 * @param reportMonth     기준월 YYYY-MM. null이면 전체
	 * @param status          상태. null이면 전체
	 * @param filenamePattern 파일명 ILIKE 패턴(escape 완료). null이면 전체
	 * @param sourcePattern   수신 행 출처 ILIKE 패턴(escape 완료). null이면 전체
	 * @param sortField       정렬 열 코드(CREATED_AT, REPORT_MONTH, FILENAME, COMMITTED_AT). 서비스가 허용 값만 넘긴다
	 * @param sortDesc        내림차순이면 true
	 * @param limit           페이지 크기
	 * @param offset          건너뛸 행 수
	 */
	public UploadHistoryCriteria(String kind, OffsetDateTime createdFrom, OffsetDateTime createdTo,
			String reportMonth, String status, String filenamePattern, String sourcePattern, String sortField,
			boolean sortDesc, int limit, long offset) {
		this.kind = kind;
		this.createdFrom = createdFrom;
		this.createdTo = createdTo;
		this.reportMonth = reportMonth;
		this.status = status;
		this.filenamePattern = filenamePattern;
		this.sourcePattern = sourcePattern;
		this.sortField = sortField;
		this.sortDesc = sortDesc;
		this.limit = limit;
		this.offset = offset;
	}

	public String getKind() {
		return kind;
	}

	public OffsetDateTime getCreatedFrom() {
		return createdFrom;
	}

	public OffsetDateTime getCreatedTo() {
		return createdTo;
	}

	public String getReportMonth() {
		return reportMonth;
	}

	public String getStatus() {
		return status;
	}

	public String getFilenamePattern() {
		return filenamePattern;
	}

	public String getSourcePattern() {
		return sourcePattern;
	}

	public String getSortField() {
		return sortField;
	}

	public boolean isSortDesc() {
		return sortDesc;
	}

	public int getLimit() {
		return limit;
	}

	public long getOffset() {
		return offset;
	}

}
