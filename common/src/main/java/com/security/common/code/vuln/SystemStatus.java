package com.security.common.code.vuln;

/**
 * 시스템 운영 상태(sub01 SCR-07 "운영/중지/폐기", D-063-4).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: system_master.status
 */
public enum SystemStatus {
	/** 운영 */
	OPERATING,
	/** 중지 */
	SUSPENDED,
	/** 폐기: 신규 점검 기본 제외, 과거 결과는 조회 가능 */
	RETIRED;

	/** 중지·폐기로 바꿀 때는 사유가 필요하다(D-063-4). */
	public boolean requiresReason() {
		return this != OPERATING;
	}
}
