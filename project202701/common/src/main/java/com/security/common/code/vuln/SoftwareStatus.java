package com.security.common.code.vuln;

/**
 * 설치 제품 상태(sub01 SCR-08 "미사용·폐기", §4.3 미사용 판정, D-063-11).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: asset_software.status
 */
public enum SoftwareStatus {
	/** 사용 */
	IN_USE,
	/** 미사용: 관리 범위 안 부재 확인 근거 필수(§4.3 VERIFIED_ABSENCE) */
	NOT_USED,
	/** 폐기 */
	RETIRED;
}
