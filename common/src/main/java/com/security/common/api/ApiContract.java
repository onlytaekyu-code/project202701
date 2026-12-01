package com.security.common.api;

import java.util.regex.Pattern;

/**
 * 웹과 수집기가 함께 쓰는 요청 계약 상수.
 */
public final class ApiContract {

	/** 응답 헤더 이름. 오류 화면과 문의 시 traceId를 확인할 수 있게 한다. */
	public static final String TRACE_ID_HEADER = "X-Trace-Id";

	/** 로그 MDC 키. 서버 로그와 감사 로그(correlation_id)를 같은 값으로 연결한다. */
	public static final String TRACE_ID_MDC_KEY = "traceId";

	/**
	 * 요청 키(멱등성 키) 형식. DB의 request_key 길이 제약(8~128자)보다 좁게 영문, 숫자, '-', '_'만 허용한다.
	 * 클라이언트는 UUID 등 추측하기 어려운 값을 요청마다 새로 만든다(T-34).
	 */
	public static final String REQUEST_KEY_REGEX = "^[A-Za-z0-9_-]{8,128}$";

	private static final Pattern REQUEST_KEY_PATTERN = Pattern.compile(REQUEST_KEY_REGEX);

	private ApiContract() {
	}

	public static boolean isValidRequestKey(String value) {
		return value != null && REQUEST_KEY_PATTERN.matcher(value).matches();
	}

}
