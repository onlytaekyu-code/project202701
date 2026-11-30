package com.security.common.code;

/**
 * 제품 분류.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: software_products.category
 */
public enum ProductCategory {

	OS_COMPONENT,
	SECURITY_TOOL,
	RUNTIME,
	WEB_SERVER,
	WAS,
	DATABASE,
	MIDDLEWARE,
	LIBRARY,
	OTHER;
}
