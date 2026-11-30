package com.security.common.code;

/**
 * 수집 작업 유형. DEEP은 후속 기능으로 생성할 수 없다(DB CHECK).
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: scan_jobs.job_type, collection_schedules.job_type
 */
public enum JobType {

	BASIC,
	CONNECTION_TEST,
	RULE_TEST,
	DEEP;

	/** DB가 생성을 허용하는 유형인지 확인한다(ck_scan_jobs_deep_reserved). */
	public boolean isCreatable() {
		return this != DEEP;
	}
}
