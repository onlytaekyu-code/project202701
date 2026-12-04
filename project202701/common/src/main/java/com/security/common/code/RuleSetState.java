package com.security.common.code;

/**
 * 규칙 묶음 상태. DRAFT일 때만 구성원을 바꿀 수 있다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: rule_sets.state
 */
public enum RuleSetState {

	DRAFT,
	ACTIVE,
	RETIRED;
}
