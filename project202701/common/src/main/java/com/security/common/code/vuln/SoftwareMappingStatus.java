package com.security.common.code.vuln;

/**
 * 설치 제품의 표준 제품 연결 상태(D-063-9).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: asset_software.mapping_status
 */
public enum SoftwareMappingStatus {
	/** 표준 제품에 연결됨 */
	LINKED,
	/** 맞는 표준 제품이 없음(점검에서는 확인 필요) */
	UNMAPPED,
	/** 원문 이름이 여러 표준 제품에 맞음. 자동으로 고르지 않는다(D-050-3) */
	AMBIGUOUS;
}
