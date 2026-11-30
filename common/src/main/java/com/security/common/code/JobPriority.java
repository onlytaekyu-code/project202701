package com.security.common.code;

/**
 * 작업 우선순위.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: scan_jobs.priority
 */
public enum JobPriority {

	NORMAL,
	HIGH,
	URGENT;
}
