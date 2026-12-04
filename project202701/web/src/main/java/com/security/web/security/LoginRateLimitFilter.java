package com.security.web.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import com.security.web.controller.LoginController;
import com.security.web.support.RequestPaths;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그인 요청(POST /login) 횟수 제한(D-022). 한도를 넘으면 인증을 시도하지 않고 429와 로그인 화면을 보낸다.
 * <p>
 * Spring Security 필터 체인 안(CSRF 검사 뒤, 인증 필터 앞)에만 등록한다. 서블릿 필터로 따로 등록하지 않는다(빈으로 만들지 않음).
 * 접속 IP는 소켓 주소(getRemoteAddr)만 쓴다. 프록시 헤더(X-Forwarded-For)는 위조할 수 있어 신뢰하지 않는다.
 * 한도 초과 요청은 감사 로그 폭주를 막기 위해 감사에 남기지 않고, 구간당 한 번 경고 로그를 남긴다.
 */
final class LoginRateLimitFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(LoginRateLimitFilter.class);

	static final int STATUS_TOO_MANY_REQUESTS = 429;
	private static final String RETRY_AFTER_SECONDS = "60";

	private final LoginRateLimiter limiter;
	private final SecuritySettingsService settingsService;

	LoginRateLimitFilter(LoginRateLimiter limiter, SecuritySettingsService settingsService) {
		this.limiter = limiter;
		this.settingsService = settingsService;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !("POST".equals(request.getMethod()) && RequestPaths.isPath(request, LoginController.LOGIN_PATH));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		String client = request.getRemoteAddr();
		int limit = settingsService.current().loginRateLimitPerMinute();
		if (limiter.tryAcquire(client, limit)) {
			filterChain.doFilter(request, response);
			return;
		}
		if (limiter.isFirstRejection(client, limit)) {
			log.warn("Login rate limit exceeded: client={}, limitPerMinute={}", client, limit);
		}
		response.setStatus(STATUS_TOO_MANY_REQUESTS);
		response.setHeader("Retry-After", RETRY_AFTER_SECONDS);
		request.setAttribute(LoginController.MESSAGE_ATTRIBUTE, LoginController.Message.RATE_LIMITED.name());
		request.getRequestDispatcher(LoginController.VIEW_PATH).forward(request, response);
	}

}
