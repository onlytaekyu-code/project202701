package com.security.web.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.stereotype.Component;

import jakarta.servlet.ServletContext;

/**
 * 세션 쿠키 Secure 속성을 설정 값(security.session.cookie-secure, D-022)으로 정한다.
 * <p>
 * 쿠키 속성은 서블릿 컨텍스트 시작 시에만 바꿀 수 있으므로 웹 기동 때 한 번 읽는다. 설정을 바꾸면 재기동해야 반영된다.
 * HttpOnly와 SameSite=Lax는 설정 항목이 아니며 application.properties에서 항상 켠다.
 * <p>
 * 참고: 이 값이 false여도 Tomcat은 HTTPS로 받은 요청에서 만든 세션 쿠키에 Secure를 붙인다.
 * 이 설정은 TLS를 앞단 프록시에서 끝내 웹 서버가 HTTP로 받는 배치에서 Secure를 강제하는 용도다.
 */
@Component
class SessionCookieSecureInitializer implements ServletContextInitializer {

	private static final Logger log = LoggerFactory.getLogger(SessionCookieSecureInitializer.class);

	private final ObjectProvider<SecuritySettingsService> settingsService;

	SessionCookieSecureInitializer(ObjectProvider<SecuritySettingsService> settingsService) {
		this.settingsService = settingsService;
	}

	@Override
	public void onStartup(ServletContext servletContext) {
		boolean secure = settingsService.getObject().current().cookieSecure();
		servletContext.getSessionCookieConfig().setSecure(secure);
		log.info("Session cookie Secure attribute forced: {}", secure);
	}

}
