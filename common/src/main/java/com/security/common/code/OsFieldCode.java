package com.security.common.code;

/**
 * OS 보정 필드.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: os_overrides.field_code
 */
public enum OsFieldCode {

	OS_NAME,
	OS_VERSION,
	KERNEL,
	ARCH;
}
