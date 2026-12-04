package com.security.common.code;

/**
 * 탐지 규칙 버전 상태(기획안 v0.4 §9). 전이 규칙은 DB 트리거 tg_detection_rule_versions_guard가 강제한다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: detection_rule_versions.state
 */
public enum RuleVersionState {

	DRAFT,
	VALIDATED,
	TESTED,
	ACTIVE,
	DISABLED,
	RETIRED;
}
