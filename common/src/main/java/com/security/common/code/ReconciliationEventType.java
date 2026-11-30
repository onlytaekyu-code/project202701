package com.security.common.code;

/**
 * 정합성 이력 유형.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: reconciliation_events.event_type
 */
public enum ReconciliationEventType {

	STATE_CHANGED,
	KEEP_MANUAL,
	ACCEPT_AUTO,
	REEDIT,
	REOPENED;

	/** 사용자 검토 이벤트인지 확인한다. 행위자, 사유, 요청 키가 필수다(ck_reconciliation_events_review_actor). */
	public boolean isUserReview() {
		return this == KEEP_MANUAL || this == ACCEPT_AUTO || this == REEDIT;
	}
}
