package com.security.common.code;

/**
 * 설치 생명주기.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: installations.lifecycle
 */
public enum InstallationLifecycle {

	ACTIVE,
	REMOVAL_CANDIDATE,
	REMOVED,
	RETIRED;
}
