package com.security.web.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import com.security.web.controller.LoginController;
import com.security.web.security.LoginEventService.FailureReason;
import com.security.web.support.TraceIds;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그인 실패(UI-00-A01): 실패 횟수·잠금 갱신과 감사 후 로그인 화면으로 돌아간다.
 * <p>
 * 화면 문구는 원인과 관계없이 같다. 비밀번호는 다시 채우지 않고, 형식이 맞는 로그인 ID만 한 번 다시 보여준다.
 * DB 장애 등으로 인증을 처리하지 못한 경우만 "처리하지 못함" 안내를 보인다(계정 정보와 무관한 문구).
 * 감사 기록 실패는 로그로 남기고 로그인 실패 응답은 그대로 보낸다(인증은 이미 거부됨).
 */
final class LoginFailureHandler implements AuthenticationFailureHandler {

	private static final Logger log = LoggerFactory.getLogger(LoginFailureHandler.class);

	static final String LOGIN_ID_PARAMETER = "loginId";

	private final LoginEventService loginEventService;
	private final SecuritySettingsService settingsService;
	private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

	LoginFailureHandler(LoginEventService loginEventService, SecuritySettingsService settingsService) {
		this.loginEventService = loginEventService;
		this.settingsService = settingsService;
	}

	@Override
	public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException exception) throws IOException {
		String loginId = LoginIds.normalize(request.getParameter(LOGIN_ID_PARAMETER));
		FailureReason reason = classify(exception);
		if (reason == FailureReason.ERROR) {
			log.error("Authentication could not be processed", exception);
		}
		try {
			loginEventService.recordFailure(loginId, reason, settingsService.current(), request.getRemoteAddr(),
					TraceIds.fromRequest(request));
		} catch (RuntimeException e) {
			log.error("Login failure could not be recorded", e);
		}
		if (loginId != null) {
			request.getSession().setAttribute(LoginController.LAST_LOGIN_ID_SESSION_ATTRIBUTE, loginId);
		}
		String target = (reason == FailureReason.ERROR) ? "?unavailable" : "?error";
		redirectStrategy.sendRedirect(request, response, LoginController.LOGIN_PATH + target);
	}

	private static FailureReason classify(AuthenticationException exception) {
		if (exception instanceof BadCredentialsException) {
			return FailureReason.BAD_CREDENTIALS;
		}
		if (exception instanceof LockedException) {
			return FailureReason.LOCKED;
		}
		if (exception instanceof DisabledException) {
			return FailureReason.DISABLED;
		}
		return FailureReason.ERROR;
	}

}
