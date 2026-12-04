package com.security.common.code.vuln;

/**
 * 시스템 환경(sub01 SCR-07 "운영/개발/검증/DR", D-063-12 enum 고정).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: system_master.environment
 */
public enum SystemEnvironment {
	/** 운영 */
	PROD,
	/** 개발 */
	DEV,
	/** 검증 */
	TEST,
	/** 재해 복구 */
	DR;
}
