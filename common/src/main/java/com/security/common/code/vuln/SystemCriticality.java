package com.security.common.code.vuln;

/**
 * 시스템 중요도(sub01 SCR-07 "상/중/하/미정").
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: system_master.criticality
 */
public enum SystemCriticality {
	HIGH,
	MEDIUM,
	LOW,
	UNDECIDED;
}
