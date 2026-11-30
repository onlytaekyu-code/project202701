package com.security.common.code;

/**
 * 수집 접속 프로토콜.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: asset_endpoints.protocol
 */
public enum EndpointProtocol {

	SSH,
	WINRM_HTTPS;
}
