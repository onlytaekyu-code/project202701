package com.security.common.code;

/**
 * 신선도. 저장하지 않고 마지막 성공 시각과 설정 기준으로 조회 시 계산한다(D-016).
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: (저장 컬럼 없음)
 */
public enum FreshnessState {

	FRESH,
	STALE,
	NEVER_COLLECTED;
}
