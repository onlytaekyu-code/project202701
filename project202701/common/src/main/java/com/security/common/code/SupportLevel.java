package com.security.common.code;

/**
 * 제품 지원 수준.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: software_products.support_level
 */
public enum SupportLevel {

	SUPPORTED,
	LIMITED,
	NOT_SUPPORTED,
	CATALOG_ONLY;
}
