package com.security.web.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;

import com.security.web.controller.LoginController;
import com.security.web.support.TraceIds;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그아웃 완료: 감사 기록 후 로그인 화면으로 이동한다.
 * <p>
 * 이 시점에는 세션이 이미 폐기되었다. 감사 기록에 실패해도 로그아웃은 되돌리지 않는다
 * (세션을 남기는 쪽이 더 위험하다). 실패는 오류 로그로 남긴다.
 */
final class AuditLogoutSuccessHandler implements LogoutSuccessHandler {

	private static final Logger log = LoggerFactory.getLogger(AuditLogoutSuccessHandler.class);

	private final LoginEventService loginEventService;
	private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

	AuditLogoutSuccessHandler(LoginEventService loginEventService) {
		this.loginEventService = loginEventService;
	}

	@Override
	public void onLogoutSuccess(HttpServletRequest request, HttpServletResponse response,
			Authentication authentication) throws IOException {
		if (authentication != null && authentication.getPrincipal() instanceof AppUserPrincipal principal) {
			try {
				loginEventService.recordLogout(principal, request.getRemoteAddr(), TraceIds.fromRequest(request));
			} catch (RuntimeException e) {
				log.error("Logout could not be recorded", e);
			}
		}
		redirectStrategy.sendRedirect(request, response, LoginController.LOGIN_PATH + "?logout");
	}

}
