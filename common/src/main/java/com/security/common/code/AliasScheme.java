package com.security.common.code;

/**
 * 제품 별칭 출처.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: product_aliases.scheme
 */
public enum AliasScheme {

	RPM,
	DPKG,
	AIX_LPP,
	SOLARIS_PKG,
	HPUX_SW,
	WINDOWS_UNINSTALL,
	PROCESS,
	FILE,
	MANUAL;
}
