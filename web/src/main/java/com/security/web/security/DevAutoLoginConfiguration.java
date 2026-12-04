package com.security.web.security;

import java.util.EnumSet;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.security.web.layout.AppDisplayProperties;
import com.security.web.layout.AppDisplayProperties.DisplayEnvironment;

import jakarta.servlet.DispatcherType;

/**
 * 개발 PC 전용 자동 로그인 등록(D-058). 아래 세 조건을 모두 만족할 때만 {@link DevAutoLoginFilter}를 등록한다.
 * <ol>
 * <li>{@code dev} 프로필: 공유 실행 설정 {@code project202701-web (dev, auto-login)}만 켠다.
 * 운영 실행(환경변수·{@code java -jar})에는 이 프로필을 쓰지 않는다.</li>
 * <li>{@code app.dev.auto-login.login-id}: 개발 PC의 {@code web/config/application.properties}(Git 제외)에 적는다.
 * 저장소의 application.properties에는 두지 않는다.</li>
 * <li>실행 환경 {@code app.display.environment=DEV}: TEST·PROD로 설정된 상태에서 위 두 조건이 켜지면
 * 기동을 멈춘다(설정 실수로 운영·시험 서버에 자동 로그인이 켜지는 것을 막음).</li>
 * </ol>
 */
@Configuration(proxyBeanMethods = false)
@Profile("dev")
@ConditionalOnProperty(name = DevAutoLoginConfiguration.LOGIN_ID_PROPERTY)
class DevAutoLoginConfiguration {

	static final String LOGIN_ID_PROPERTY = "app.dev.auto-login.login-id";

	private static final Logger log = LoggerFactory.getLogger(DevAutoLoginConfiguration.class);

	/**
	 * Spring Security 필터 바로 앞에서 실행한다. traceId 필터(가장 먼저)보다는 뒤라서 감사 기록에 traceId가 남는다.
	 */
	@Bean
	FilterRegistrationBean<DevAutoLoginFilter> devAutoLoginFilterRegistration(
			@Value("${" + LOGIN_ID_PROPERTY + "}") String configuredLoginId, AppDisplayProperties display,
			AppUserDetailsService userDetailsService, LoginEventService loginEventService,
			SecuritySettingsService settingsService, DataSource dataSource) {
		if (display.environment() != DisplayEnvironment.DEV) {
			throw new IllegalStateException("Dev auto-login is allowed only when app.display.environment=DEV");
		}
		String loginId = LoginIds.normalize(configuredLoginId);
		if (loginId == null) {
			throw new IllegalStateException(LOGIN_ID_PROPERTY + " is not a valid login id");
		}
		DevAutoLoginDiagnostics diagnostics = new DevAutoLoginDiagnostics(dataSource);
		// 기동 시 연결 DB와 계정 존재 여부를 함께 남겨 설정 불일치를 바로 알 수 있게 한다(비밀번호 제외).
		log.warn("Dev auto-login is enabled for '{}': GET requests from this PC without a session are logged in "
				+ "automatically ({})", loginId, diagnostics.describe(loginId));
		FilterRegistrationBean<DevAutoLoginFilter> registration = new FilterRegistrationBean<>(new DevAutoLoginFilter(
				loginId, userDetailsService, loginEventService, settingsService, diagnostics::describe));
		registration.setOrder(SecurityFilterProperties.DEFAULT_FILTER_ORDER - 1);
		registration.setDispatcherTypes(EnumSet.of(DispatcherType.REQUEST));
		registration.addUrlPatterns("/*");
		return registration;
	}

}
