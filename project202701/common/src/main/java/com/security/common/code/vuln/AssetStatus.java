package com.security.common.code.vuln;

/**
 * 자산 상태(sub01 SCR-08).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: asset.status
 */
public enum AssetStatus {
	/** 사용 */
	ACTIVE,
	/** 폐기(사유 필수) */
	RETIRED;
}
