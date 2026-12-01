package com.security.web.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

import com.security.common.error.ErrorCode;
import com.security.web.controller.LoginController;
import com.security.web.support.RequestPaths;
import com.security.web.support.TraceIds;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 인증 필요(401)와 권한 거부(403) 응답.
 * <ul>
 * <li>/api/ 요청: 공통 오류 JSON(UNAUTHENTICATED, FORBIDDEN). 화면 이동 응답을 보내지 않는다(fetch가 HTML을 받지 않게).</li>
 * <li>화면 요청: 미인증이면 로그인 화면으로 이동한다. 앱 화면 안에서 이동하다 세션이 만료된 경우에만 만료 안내를 보인다
 * (주소창·즐겨찾기로 들어온 첫 접속은 안내 없음).
 * 권한 거부면 403 오류 화면.</li>
 * <li>CSRF 토큰 불일치: 로그인 전(세션 만료로 토큰이 사라진 경우가 대부분)이면 로그인 화면 만료 안내, 로그인 후면 403.</li>
 * </ul>
 * 로그인 사용자의 권한 거부는 감사(ACCESS, DENIED)로 남긴다. 미인증 접근과 CSRF 불일치는 감사에 남기지 않고 로그만 남긴다.
 */
final class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

	private static final Logger log = LoggerFactory.getLogger(SecurityErrorHandler.class);

	private final LoginEventService loginEventService;
	private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

	SecurityErrorHandler(LoginEventService loginEventService) {
		this.loginEventService = loginEventService;
	}

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException authException) throws IOException {
		if (RequestPaths.isApi(request)) {
			writeError(request, response, ErrorCode.UNAUTHENTICATED);
			return;
		}
		boolean expired = request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid()
				&& isInAppNavigation(request);
		redirectStrategy.sendRedirect(request, response, LoginController.LOGIN_PATH + (expired ? "?expired" : ""));
	}

	/**
	 * 앱 화면 안에서 시작한 이동(링크 클릭, 폼 제출)인지 판단한다. 만료 안내는 이때만 보인다.
	 * 주소창 입력·즐겨찾기(Sec-Fetch-Site: none)나 다른 사이트의 링크로 들어온 첫 접속은 브라우저에 남은
	 * 이전 세션 쿠키(서버 재기동, 예전 만료) 때문에 만료로 판정되더라도 안내 없이 로그인 화면만 보인다.
	 * 이 헤더를 보내지 않는 오래된 브라우저는 기존처럼 만료 안내를 보인다. 안내 표시 여부만 정하며 인증 판단에는 쓰지 않는다.
	 */
	private static boolean isInAppNavigation(HttpServletRequest request) {
		String fetchSite = request.getHeader("Sec-Fetch-Site");
		return fetchSite == null || "same-origin".equals(fetchSite);
	}

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response,
			AccessDeniedException accessDeniedException) throws IOException {
		AppUserPrincipal principal = currentPrincipal();
		if (accessDeniedException instanceof CsrfException) {
			log.info("CSRF token rejected: method={}, authenticated={}", request.getMethod(), principal != null);
			if (!RequestPaths.isApi(request) && principal == null) {
				redirectStrategy.sendRedirect(request, response, LoginController.LOGIN_PATH + "?expired");
				return;
			}
		} else if (principal != null) {
			recordDenied(request, principal);
		}
		if (RequestPaths.isApi(request)) {
			writeError(request, response, ErrorCode.FORBIDDEN);
			return;
		}
		response.sendError(HttpServletResponse.SC_FORBIDDEN);
	}

	private void recordDenied(HttpServletRequest request, AppUserPrincipal principal) {
		try {
			loginEventService.recordAccessDenied(principal, request.getMethod(), RequestPaths.applicationPath(request),
					request.getRemoteAddr(), TraceIds.fromRequest(request));
		} catch (RuntimeException e) {
			log.error("Access denial could not be recorded", e);
		}
	}

	private static AppUserPrincipal currentPrincipal() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return (authentication != null && authentication.getPrincipal() instanceof AppUserPrincipal principal)
				? principal : null;
	}

	/** ErrorResponse와 같은 형식. 값은 고정 코드·문구와 서버가 만든 traceId(16진수)뿐이다. */
	private static void writeError(HttpServletRequest request, HttpServletResponse response, ErrorCode code)
			throws IOException {
		String traceId = TraceIds.fromRequest(request);
		String body = "{\"code\":\"" + code.name() + "\",\"message\":\"" + escapeJson(code.defaultMessage())
				+ "\",\"fieldErrors\":[],\"traceId\":" + (traceId == null ? "null" : "\"" + escapeJson(traceId) + "\"")
				+ "}";
		response.setStatus(code.httpStatus());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setHeader("Cache-Control", "no-store");
		response.getWriter().write(body);
	}

	private static String escapeJson(String value) {
		StringBuilder out = new StringBuilder(value.length() + 8);
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '"' || c == '\\') {
				out.append('\\').append(c);
			} else if (c < 0x20) {
				out.append(String.format("\\u%04x", (int) c));
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}

}
