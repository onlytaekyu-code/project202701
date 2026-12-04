package com.security.common.code;

/**
 * 자동값(A)과 수동값(M)의 비교 상태.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: reconciliation.comparison_state
 */
public enum ComparisonState {

	AUTO_ONLY,
	MATCH,
	MISMATCH,
	MANUAL_ONLY,
	UNVERIFIABLE;
}
