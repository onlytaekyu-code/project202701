package com.security.common.code;

/**
 * 수집 실행 결과. ABANDONED는 lease를 잃은 실행의 종료 표시다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: scan_runs.outcome
 */
public enum RunOutcome {

	SUCCESS,
	PARTIAL_SUCCESS,
	FAILED,
	TIMEOUT,
	CANCELLED,
	ABANDONED;
}
