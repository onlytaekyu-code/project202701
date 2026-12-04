package com.security.common.code;

/**
 * 제품별 버전 비교 체계. 비교는 체계별로 검증된 비교기만 사용한다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: software_products.version_scheme, observations.version_scheme, issue_conditions.version_scheme
 */
public enum VersionScheme {

	RPM,
	DPKG,
	DOTTED_NUMERIC,
	JAVA,
	SEMVER,
	WINDOWS_BUILD,
	AIX_LPP,
	SOLARIS_PKG,
	HPUX_SW,
	OPAQUE;
}
