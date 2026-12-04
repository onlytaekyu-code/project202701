package com.security.common.code.vuln;

/**
 * 숫자 점 형식 버전에서 생략한 자리의 처리(sub01 §4.2 "자리수 생략 정책은 제품별 확인 후 적용", D-047-9).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: product_master.omitted_component
 */
public enum OmittedComponent {
	/** 생략한 자리를 0으로 채운다(2.39 = 2.39.0) */
	ZERO_FILL,
	/** 적힌 자리까지만 비교한다(2.39는 2.39.x 전체) */
	AS_WRITTEN;
}
