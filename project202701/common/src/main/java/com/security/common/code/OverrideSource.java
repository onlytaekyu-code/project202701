package com.security.common.code;

/**
 * 보정 입력 경로.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: os_overrides.source, installation_overrides.source, override_events.source
 */
public enum OverrideSource {

	WEB,
	XLSX;
}
