package com.security.common.code;

/**
 * 감사 결과. DENIED는 권한 거부다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: audit_logs.outcome
 */
public enum AuditOutcome {

	SUCCESS,
	FAILURE,
	DENIED;
}
