package com.security.common.code;

/**
 * OS 관측 출처.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: os_observations.source
 */
public enum OsObservationSource {

	OS_RELEASE,
	UNAME,
	PACKAGE_MANAGER,
	WMI,
	REGISTRY,
	MOCK;
}
