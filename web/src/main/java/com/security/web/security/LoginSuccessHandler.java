package com.security.web.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import com.security.web.controller.LoginController;
import com.security.web.support.TraceIds;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * 로그인 성공(UI-00-A01): 실패 횟수 초기화·마지막 로그인 기록·감사, 세션 유휴 만료 적용 후 첫 화면으로 이동한다.
 * <p>
 * 세션 ID는 Spring Security가 인증 직후 바꾼다(세션 고정 방지, changeSessionId).
 * 감사 기록에 실패하면 로그인을 성립시키지 않는다. 세션을 폐기하고 로그인 화면에 처리 불가 안내를 보인다
 * (감사 없이 로그인만 성공하는 상태를 만들지 않음).
 * 원래 요청한 주소로 돌아가지 않고 항상 첫 화면으로 이동한다(저장된 요청을 쓰지 않음).
 */
final class LoginSuccessHandler implements AuthenticationSuccessHandler {

	private static final Logger log = LoggerFactory.getLogger(LoginSuccessHandler.class);

	static final String SUCCESS_URL = "/";

	private final LoginEventService loginEventService;
	private final SecuritySettingsService settingsService;
	private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

	LoginSuccessHandler(LoginEventService loginEventService, SecuritySettingsService settingsService) {
		this.loginEventService = loginEventService;
		this.settingsService = settingsService;
	}

	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
			Authentication authentication) throws IOException {
		if (!(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
			discard(request, response, null);
			return;
		}
		try {
			loginEventService.recordSuccess(principal, request.getRemoteAddr(), TraceIds.fromRequest(request));
		} catch (RuntimeException e) {
			discard(request, response, e);
			return;
		}
		HttpSession session = request.getSession();
		session.setMaxInactiveInterval(settingsService.current().idleTimeoutMinutes() * 60);
		session.removeAttribute(LoginController.LAST_LOGIN_ID_SESSION_ATTRIBUTE);
		redirectStrategy.sendRedirect(request, response, SUCCESS_URL);
	}

	private void discard(HttpServletRequest request, HttpServletResponse response, RuntimeException cause)
			throws IOException {
		if (cause != null) {
			log.error("Login could not be recorded; session discarded", cause);
		} else {
			log.error("Unexpected principal type; session discarded");
		}
		SecurityContextHolder.clearContext();
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		redirectStrategy.sendRedirect(request, response, LoginController.LOGIN_PATH + "?unavailable");
	}

}
