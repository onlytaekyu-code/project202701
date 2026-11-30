package com.security.common.code;

/**
 * 정기 수집 주기. 스케줄러는 기본 비활성이다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: collection_schedules.cadence
 */
public enum ScheduleCadence {

	DAILY,
	WEEKLY;
}
