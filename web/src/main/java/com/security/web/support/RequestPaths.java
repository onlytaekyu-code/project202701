package com.security.web.support;

import java.nio.charset.StandardCharsets;

import org.springframework.web.util.UriUtils;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 요청 경로 판별.
 * <p>
 * 컨테이너가 디코딩·정규화한 서블릿 경로(servletPath + pathInfo)로 비교한다. 원문 URI(getRequestURI)는 퍼센트 인코딩이
 * 남아 있어(예: {@code /%6cogin}) Spring Security·Spring MVC가 보는 경로와 달라질 수 있으므로 판별에 쓰지 않는다.
 */
public final class RequestPaths {

	public static final String API_PREFIX = "/api/";

	private RequestPaths() {
	}

	/**
	 * JSON API 요청인지. 오류 디스패치(/error)에서는 원래 요청 경로를 디코딩해 판단한다.
	 * API 요청의 오류는 화면 이동(리다이렉트, 오류 JSP) 대신 공통 오류 JSON으로 응답한다.
	 */
	public static boolean isApi(HttpServletRequest request) {
		Object errorUri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
		String path = (errorUri instanceof String value) ? decodeApplicationPath(request, value)
				: applicationPath(request);
		return path.startsWith(API_PREFIX);
	}

	/**
	 * 오류 디스패치에는 원래 요청의 서블릿 경로 속성이 없어 원문 URI(ERROR_REQUEST_URI)를 디코딩해 쓴다.
	 * 디코딩할 수 없는 값이면 빈 경로로 보고 화면 요청으로 처리한다.
	 */
	private static String decodeApplicationPath(HttpServletRequest request, String rawUri) {
		String context = request.getContextPath();
		String raw = rawUri.startsWith(context) ? rawUri.substring(context.length()) : rawUri;
		try {
			return UriUtils.decode(raw, StandardCharsets.UTF_8);
		} catch (IllegalArgumentException e) {
			return "";
		}
	}

	/** 애플리케이션 내부 경로(디코딩됨)가 정확히 {@code path}인지. */
	public static boolean isPath(HttpServletRequest request, String path) {
		return applicationPath(request).equals(path);
	}

	/**
	 * 컨텍스트 경로를 뺀 디코딩된 요청 경로(쿼리 문자열 제외). DispatcherServlet이 "/"에 매핑되어 있으므로
	 * 서블릿 경로가 곧 애플리케이션 경로다. 감사 기록용으로도 쓰며 128자를 넘으면 감사 기록 단계에서 잘린다.
	 */
	public static String applicationPath(HttpServletRequest request) {
		String servletPath = request.getServletPath();
		String pathInfo = request.getPathInfo();
		return ((servletPath == null) ? "" : servletPath) + ((pathInfo == null) ? "" : pathInfo);
	}

}
