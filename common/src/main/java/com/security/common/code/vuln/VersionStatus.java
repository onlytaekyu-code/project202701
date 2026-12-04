package com.security.common.code.vuln;

/**
 * 설치 제품 버전 확인 상태(sub01 SCR-08 "모르는 버전은 NULL+UNKNOWN", D-063-10).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: asset_software.version_status
 */
public enum VersionStatus {
	KNOWN,
	/** 미확인. version_raw는 NULL이며 0이나 최신으로 바꾸지 않는다 */
	UNKNOWN;
}
