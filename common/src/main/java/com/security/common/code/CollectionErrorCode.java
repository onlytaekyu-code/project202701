package com.security.common.code;

/**
 * 수집 오류 코드(기획안 v0.4 §8.2). 실패, 미발견, 확인 불가를 미설치로 단정하지 않는다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: scan_jobs.error_code, scan_runs.error_code, scan_coverage.reason_code
 */
public enum CollectionErrorCode {

	CONFIG_REQUIRED,
	POLICY_DENIED,
	HOST_KEY_MISMATCH,
	TLS_ERROR,
	AUTH_FAILED,
	PERMISSION_DENIED,
	CONNECTION_TIMEOUT,
	NETWORK_ERROR,
	PROBE_TIMEOUT,
	LIMIT_EXCEEDED,
	PARSE_ERROR,
	UNSUPPORTED,
	DB_ERROR,
	LEASE_LOST,
	CANCELLED;

	/**
	 * 자동 재시도 대상인지 확인한다. 네트워크 일시 실패만 제한 재시도하고,
	 * 인증, 호스트 키, TLS, 허용목록, 권한, 파서, 정책 실패는 수동 조치 대상이다(기획안 v0.4 §8.2).
	 */
	public boolean isRetryable() {
		return this == CONNECTION_TIMEOUT || this == NETWORK_ERROR;
	}
}
