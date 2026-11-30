package com.security.common.code;

/**
 * 자산 중요도. 값이 없을 수 있다(NULL 허용).
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: assets.criticality
 */
public enum Criticality {

	HIGH,
	MEDIUM,
	LOW;
}
