package com.security.common.code;

/**
 * 설치 등록 출처. 자동 발견과 수동 등록을 추정으로 병합하지 않는다(T-24).
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: installations.origin
 */
public enum InstallationOrigin {

	AUTO,
	MANUAL;
}
