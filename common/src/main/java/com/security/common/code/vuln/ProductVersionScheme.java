package com.security.common.code.vuln;

/**
 * 표준 제품의 버전 비교 방식(sub01 §4.2 version_scheme, D-047-9).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: product_master.version_scheme, affected_version_rule.version_scheme
 */
public enum ProductVersionScheme {
	/** 숫자 점 형식(예: 2.39.0). 토큰 숫자 비교 */
	NUMERIC_DOTTED,
	/** 제조사 고유 표기(Build, R 번호 등). 처음에는 자동 비교하지 않고 확인 필요 */
	VENDOR_DEFINED,
	/** 비교 불가. 확인 필요 */
	UNSUPPORTED;
}
