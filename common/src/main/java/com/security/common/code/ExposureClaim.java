package com.security.common.code;

/**
 * 노출 상태. 기본값은 UNKNOWN이다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: exposure_evidence.claim
 */
public enum ExposureClaim {

	UNKNOWN,
	NOT_EXPOSED,
	EXPOSED;
}
