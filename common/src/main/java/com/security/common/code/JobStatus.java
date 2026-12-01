package com.security.common.code;

/**
 * 작업 상태. 전이 규칙은 DB 트리거 tg_scan_jobs_guard가 강제한다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: scan_jobs.status
 */
public enum JobStatus {

	PENDING,
	RUNNING,
	RETRY_PENDING,
	SUCCESS,
	FAILED,
	TIMEOUT,
	CANCELLED;

	/** 자산별 동시 실행 제한(uq_scan_jobs_active_per_asset)에 포함되는 상태인지 확인한다. */
	public boolean isActive() {
		return this == PENDING || this == RUNNING || this == RETRY_PENDING;
	}

	/** 종료 상태인지 확인한다. 종료된 작업은 변경할 수 없다(tg_scan_jobs_guard). */
	public boolean isTerminal() {
		return !isActive();
	}
}
