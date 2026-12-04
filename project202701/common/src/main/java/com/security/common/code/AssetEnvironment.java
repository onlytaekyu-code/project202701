package com.security.common.code;

/**
 * 자산 환경. PROD도 수집 대상이며 환경 코드로 수집을 차단하지 않는다(D-012).
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: assets.env, issue_conditions.env
 */
public enum AssetEnvironment {

	DEV,
	TEST,
	PROD;
}
