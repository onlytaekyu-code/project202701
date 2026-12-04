package com.security.common.code;

/**
 * 영향 판단. NEEDS_REVIEW 외에는 근거(reason)가 필요하다. 자동으로 AFFECTED를 확정하지 않는다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: assessments.impact_state, assessment_events.from_impact_state, assessment_events.to_impact_state
 */
public enum ImpactState {

	NEEDS_REVIEW,
	POTENTIALLY_AFFECTED,
	AFFECTED,
	NOT_AFFECTED;
}
