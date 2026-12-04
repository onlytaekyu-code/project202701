package com.security.web.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.savedrequest.NullRequestCache;

import com.security.web.controller.LoginController;

import jakarta.servlet.DispatcherType;

/**
 * 인증·인가·CSRF·세션·보안 헤더(WP-02-01, D-019~D-023, CLAUDE.md §9.1).
 * <ul>
 * <li>인증: 폼 로그인(POST /login, loginId/password), BCrypt cost 12. 계정 조회는 {@link AppUserDetailsService}.</li>
 * <li>인가: 기본 거부에 가깝게 경로별 최소 역할을 둔다. ADMIN ⊃ OPERATOR ⊃ VIEWER, AUDITOR는 별도(D-023).
 * 세부 기능 권한은 서비스 메서드의 {@code @PreAuthorize}로 다시 확인한다(화면 버튼 숨김은 보안 수단이 아님).</li>
 * <li>CSRF: 상태 변경 요청 전체에 세션 저장 토큰을 요구한다(기본값). JSP는 폼 hidden 값, JS는 meta 태그 값을 헤더로 보낸다.</li>
 * <li>세션: 인증 시 세션 ID 변경, 로그아웃 시 세션 폐기·쿠키 삭제, 유휴 만료는 로그인 성공 시 설정 값으로 적용.</li>
 * <li>헤더: CSP(외부 스크립트·인라인 스크립트·인라인 스타일 금지), frame 금지, Referrer-Policy same-origin.
 * HSTS는 Spring Security 기본값대로 HTTPS 요청에만 붙는다.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

	/** 정적 리소스. 인증 없이 받을 수 있으며 서버 데이터가 없다. */
	private static final String[] PUBLIC_RESOURCES = { "/css/**", "/js/**", "/images/**", "/favicon.ico" };

	/** sub01 DEV-03 조회 경로(D-063-5): 조회자와 감사자. GET만 해당하며 변경 요청은 VIEWER 규칙과 서비스 메서드 보안이 막는다. */
	static final String[] INVENTORY_READ_PATHS = { "/vuln/systems", "/vuln/inventory", "/api/v1/org/tree",
			"/api/v1/companies/**", "/api/v1/teams/**", "/api/v1/systems", "/api/v1/systems/**",
			"/api/v1/inventory/assets", "/api/v1/inventory/assets/**", "/api/v1/inventory/software/**",
			"/api/v1/codes/**" };

	/**
	 * 모든 리소스를 같은 출처에서만 받는다. 인라인 스크립트·스타일과 eval을 허용하지 않으므로
	 * JSP에 script/style 블록이나 style 속성을 쓰지 않는다.
	 */
	static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; style-src 'self'; "
			+ "img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; "
			+ "form-action 'self'; frame-ancestors 'none'";

	/**
	 * 역할 포함 관계(D-023). AUDITOR는 다른 역할을 포함하지도, 포함되지도 않는다.
	 * 요청 인가(authorizeHttpRequests)와 메서드 보안(@PreAuthorize의 hasRole)이 모두 이 빈을 쓴다.
	 * 메서드 보안은 {@code @EnableMethodSecurity} 설정이 RoleHierarchy 빈을 자동으로 받아 적용한다
	 * (Spring Security 7.0.9 PrePostMethodSecurityConfiguration, D-024-2 갱신). 직접 expression handler를 만들지 않는다.
	 */
	@Bean
	static RoleHierarchy roleHierarchy() {
		return RoleHierarchyImpl.withDefaultRolePrefix()
				.role("ADMIN").implies("OPERATOR")
				.role("OPERATOR").implies("VIEWER")
				.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BoundedBCryptPasswordEncoder();
	}

	/**
	 * 계정 인증. 잠금·비활성 검사를 비밀번호 확인 뒤(post-check)로 옮긴다.
	 * 기본 순서(pre-check)에서는 잠금·비활성 계정이 BCrypt 계산 없이 바로 거부되어 응답 시간으로 계정 상태가 드러난다.
	 * 이 순서에서는 모든 계정(없는 계정 포함, 내부 더미 해시 비교)이 비밀번호 확인 시간을 거친다.
	 * 잠금·비활성 계정에 틀린 비밀번호를 넣으면 비밀번호 불일치로 처리되며, 실패 횟수 갱신 SQL이 잠금·비활성 계정을 제외한다.
	 */
	@Bean
	AuthenticationProvider authenticationProvider(AppUserDetailsService userDetailsService,
			PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
		provider.setPasswordEncoder(passwordEncoder);
		provider.setPreAuthenticationChecks(user -> {
			// 비밀번호 확인 전에는 계정 상태를 검사하지 않는다(위 설명).
		});
		provider.setPostAuthenticationChecks(new AccountStatusUserDetailsChecker());
		return provider;
	}

	@Bean
	SecurityFilterChain webSecurityFilterChain(HttpSecurity http, LoginEventService loginEventService,
			SecuritySettingsService settingsService) throws Exception {
		SecurityErrorHandler errorHandler = new SecurityErrorHandler(loginEventService);
		LoginRateLimitFilter rateLimitFilter = new LoginRateLimitFilter(new LoginRateLimiter(), settingsService);

		http
				.authorizeHttpRequests(authorize -> authorize
						// JSP 렌더링(FORWARD)과 오류 화면(ERROR)은 원 요청에서 이미 인가를 거쳤다.
						.dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll()
						.requestMatchers(PUBLIC_RESOURCES).permitAll()
						.requestMatchers(LoginController.LOGIN_PATH).permitAll()
						.requestMatchers("/").hasAnyRole("VIEWER", "AUDITOR")
						// UI-19 감사 로그: 관리자/감사자
						.requestMatchers("/admin/audit", "/admin/audit/**").hasAnyRole("ADMIN", "AUDITOR")
						// UI-20 시스템 설정 등 관리 화면: 관리자
						.requestMatchers("/admin/**").hasRole("ADMIN")
						// 시스템 설정 API(sub01 시스템 관리, D-039-2): 관리자. 서비스 메서드 보안과 이중으로 검사한다.
						.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
						// 조직·자산 조회 화면과 API: 조회자·감사자(D-063-5)
						.requestMatchers(HttpMethod.GET, INVENTORY_READ_PATHS).hasAnyRole("VIEWER", "AUDITOR")
						// 업무 화면과 API: 조회 이상. 변경 기능은 컨트롤러에서 OPERATOR/ADMIN을 다시 요구한다.
						.anyRequest().hasRole("VIEWER"))
				.formLogin(form -> form
						.loginPage(LoginController.LOGIN_PATH)
						.loginProcessingUrl(LoginController.LOGIN_PATH)
						.usernameParameter(LoginFailureHandler.LOGIN_ID_PARAMETER)
						.passwordParameter("password")
						.successHandler(new LoginSuccessHandler(loginEventService, settingsService))
						.failureHandler(new LoginFailureHandler(loginEventService, settingsService)))
				.logout(logout -> logout
						.logoutSuccessHandler(new AuditLogoutSuccessHandler(loginEventService))
						.invalidateHttpSession(true)
						.clearAuthentication(true)
						.deleteCookies("JSESSIONID"))
				// 로그인 후에는 항상 첫 화면으로 이동한다. 인증 전 요청(API 포함)을 세션에 저장하지 않는다.
				.requestCache(cache -> cache.requestCache(new NullRequestCache()))
				.sessionManagement(session -> session.sessionFixation(fixation -> fixation.changeSessionId()))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(errorHandler)
						.accessDeniedHandler(errorHandler))
				// 보안 헤더는 요청 처리 전에 먼저 쓴다. 기본값(응답 확정 시점에 쓰기)은 확정 시점을 문자 수로 판단하는데,
				// 한글이 많은 JSP는 문자 수가 버퍼 크기보다 작아도 UTF-8 바이트 수가 먼저 버퍼(8KB)를 넘어
				// Tomcat이 응답을 먼저 확정하므로 헤더가 빠진다(홈 화면에서 확인).
				.headers(headers -> headers
						.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
						.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN))
						.withObjectPostProcessor(new ObjectPostProcessor<HeaderWriterFilter>() {
							@Override
							public <O extends HeaderWriterFilter> O postProcess(O filter) {
								filter.setShouldWriteHeadersEagerly(true);
								return filter;
							}
						}))
				.addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}

}
