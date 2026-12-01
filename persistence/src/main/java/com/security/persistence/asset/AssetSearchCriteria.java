package com.security.persistence.asset;

import java.util.Set;

/**
 * 자산 목록 조회 조건(UI-02 F01~F08, 정렬, 페이지).
 * <p>
 * 값은 서비스가 허용 코드·길이·범위를 확인한 뒤 채운다. Mapper XML은 모든 값을 바인딩으로 쓰고,
 * 정렬은 {@link #SORT_KEYS}의 고정 키를 미리 작성한 SQL 분기로만 바꾼다(CLAUDE.md §8.1, 외부 입력을 SQL에 넣지 않음).
 */
public class AssetSearchCriteria {

	/** 정렬 키 허용 목록. Mapper XML의 정렬 분기와 같아야 한다. */
	public static final Set<String> SORT_KEYS = Set.of(
			"NAME", "ADDRESS", "OS_FAMILY", "ENV", "OWNER", "CRITICALITY", "LAST_SUCCESS", "UPDATED");

	/** 수집 상태 허용 값: 미수집(NEVER)과 마지막 실행 결과(scan_runs.outcome). */
	public static final Set<String> COLLECTION_STATUSES = Set.of(
			"NEVER", "SUCCESS", "PARTIAL_SUCCESS", "FAILED", "TIMEOUT", "CANCELLED", "ABANDONED");

	/** 마지막 성공 기간 허용 값. 48시간은 설계서 v1.4 §5의 신선도 기준 후보다. */
	public static final Set<String> LAST_SUCCESS_RANGES = Set.of("WITHIN_48H", "WITHIN_7D", "OVER_7D", "NEVER");

	private String textPattern;
	private String osFamily;
	private String env;
	private String ownerPattern;
	private String criticality;
	private Boolean active;
	private String collectionStatus;
	private String lastSuccess;
	private String sort = "NAME";
	private boolean descending;
	private int limit = 50;
	private long offset;

	/** 자산명 또는 주소 부분 일치(LIKE escape 완료 값). */
	public String getTextPattern() {
		return textPattern;
	}

	public void setTextPattern(String textPattern) {
		this.textPattern = textPattern;
	}

	public String getOsFamily() {
		return osFamily;
	}

	public void setOsFamily(String osFamily) {
		this.osFamily = osFamily;
	}

	public String getEnv() {
		return env;
	}

	public void setEnv(String env) {
		this.env = env;
	}

	/** 담당자 부분 일치(LIKE escape 완료 값). */
	public String getOwnerPattern() {
		return ownerPattern;
	}

	public void setOwnerPattern(String ownerPattern) {
		this.ownerPattern = ownerPattern;
	}

	public String getCriticality() {
		return criticality;
	}

	public void setCriticality(String criticality) {
		this.criticality = criticality;
	}

	public Boolean getActive() {
		return active;
	}

	public void setActive(Boolean active) {
		this.active = active;
	}

	public String getCollectionStatus() {
		return collectionStatus;
	}

	public void setCollectionStatus(String collectionStatus) {
		this.collectionStatus = collectionStatus;
	}

	public String getLastSuccess() {
		return lastSuccess;
	}

	public void setLastSuccess(String lastSuccess) {
		this.lastSuccess = lastSuccess;
	}

	public String getSort() {
		return sort;
	}

	public void setSort(String sort) {
		if (!SORT_KEYS.contains(sort)) {
			throw new IllegalArgumentException("unsupported sort key");
		}
		this.sort = sort;
	}

	public boolean isDescending() {
		return descending;
	}

	public void setDescending(boolean descending) {
		this.descending = descending;
	}

	public int getLimit() {
		return limit;
	}

	public void setLimit(int limit) {
		this.limit = limit;
	}

	public long getOffset() {
		return offset;
	}

	public void setOffset(long offset) {
		this.offset = offset;
	}

}
