package com.security.common.code;

/**
 * 자산 OS군.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: assets.os_family, asset_endpoints.os_family, detection_rules.os_family, issue_conditions.os_family
 */
public enum OsFamily {

	LINUX,
	UNIX,
	WINDOWS;

	/**
	 * 이 OS군에서 활성화할 수 있는 수집 프로토콜인지 확인한다.
	 * DB 제약 ck_asset_endpoints_protocol_compat과 같은 규칙이다(LINUX, UNIX는 SSH, WINDOWS는 WINRM_HTTPS).
	 */
	public boolean supports(EndpointProtocol protocol) {
		return switch (this) {
			case LINUX, UNIX -> protocol == EndpointProtocol.SSH;
			case WINDOWS -> protocol == EndpointProtocol.WINRM_HTTPS;
		};
	}
}
