package com.security.web.support;

import java.util.UUID;

import org.slf4j.MDC;

import com.security.common.api.ApiContract;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 요청 traceId 조회. 값은 {@link TraceIdFilter}가 요청마다 서버에서 만든다.
 * <p>
 * 오류 응답(traceId), 서버 로그(MDC), 감사 로그(correlation_id)에 같은 값을 쓴다.
 */
public final class TraceIds {

	/** 요청 속성 이름. 오류 디스패치(/error)에서도 같은 값을 쓰기 위해 요청 속성에 보관한다. */
	public static final String REQUEST_ATTRIBUTE = TraceIds.class.getName() + ".TRACE_ID";

	private TraceIds() {
	}

	/** 새 traceId(32자리 16진수). 클라이언트가 보낸 값은 사용하지 않는다. */
	static String newTraceId() {
		return UUID.randomUUID().toString().replace("-", "");
	}

	/** 요청에 할당된 traceId. 필터를 거치지 않은 요청이면 null이다. */
	public static String fromRequest(HttpServletRequest request) {
		Object value = request.getAttribute(REQUEST_ATTRIBUTE);
		return (value instanceof String traceId) ? traceId : null;
	}

	/** 현재 스레드의 traceId(MDC). 서비스 계층에서 감사 기록에 사용한다. 요청 밖이면 null이다. */
	public static String current() {
		return MDC.get(ApiContract.TRACE_ID_MDC_KEY);
	}

}
