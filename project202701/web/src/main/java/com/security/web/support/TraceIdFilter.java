package com.security.web.support;

import java.io.IOException;

import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import com.security.common.api.ApiContract;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 요청마다 traceId를 만들어 요청 속성, 로그 MDC, 응답 헤더(X-Trace-Id)에 넣는다.
 * <p>
 * 클라이언트가 보낸 trace 헤더는 신뢰하지 않는다(로그 주입, 다른 요청 사칭 방지).
 * 오류 디스패치(/error)에서도 실행되어 원래 요청의 traceId로 MDC를 복원한다.
 * 등록 순서와 디스패처 유형은 {@link WebSupportConfiguration}에서 정한다.
 */
public class TraceIdFilter extends OncePerRequestFilter {

	@Override
	protected boolean shouldNotFilterErrorDispatch() {
		return false;
	}

	@Override
	protected boolean shouldNotFilterAsyncDispatch() {
		return false;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		String traceId = TraceIds.fromRequest(request);
		if (traceId == null) {
			traceId = TraceIds.newTraceId();
			request.setAttribute(TraceIds.REQUEST_ATTRIBUTE, traceId);
		}
		if (!response.isCommitted()) {
			response.setHeader(ApiContract.TRACE_ID_HEADER, traceId);
		}
		MDC.put(ApiContract.TRACE_ID_MDC_KEY, traceId);
		try {
			filterChain.doFilter(request, response);
		} finally {
			MDC.remove(ApiContract.TRACE_ID_MDC_KEY);
		}
	}

}
