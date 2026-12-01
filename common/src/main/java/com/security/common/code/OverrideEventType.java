package com.security.common.code;

/**
 * 보정 이력 유형.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: override_events.event_type
 */
public enum OverrideEventType {

	CREATED,
	REEDITED,
	DEACTIVATED,
	LINKED,
	UNLINKED;
}
