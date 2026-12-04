package com.security.common.code;

/**
 * 조치 상태. COMPLETED는 재검증 증거가 필요하다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: assessments.action_state, assessment_events.from_action_state, assessment_events.to_action_state
 */
public enum ActionState {

	NOT_STARTED,
	IN_PROGRESS,
	COMPLETED,
	RISK_ACCEPTED;
}
