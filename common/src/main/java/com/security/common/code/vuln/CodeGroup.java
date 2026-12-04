package com.security.common.code.vuln;

/**
 * 공통코드 묶음(sub01 SCR-17 공통코드 탭, D-063-12). 코드 테이블이 묶음마다 따로 있다.
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: code_history.code_group
 */
public enum CodeGroup {
	/** 제품 분류(product_category) */
	PRODUCT_CATEGORY,
	/** 자산 유형(asset_type) */
	ASSET_TYPE;
}
