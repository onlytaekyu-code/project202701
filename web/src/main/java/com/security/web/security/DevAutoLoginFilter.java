package com.security.web.security;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import com.security.web.controller.LoginController;
import com.security.web.support.TraceIds;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * 개발 PC 전용 자동 로그인(D-058). 로그인 화면을 거치지 않고 지정한 계정으로 세션을 만든다.
 * <p>
 * Spring Security 필터보다 먼저 실행되어 세션에 인증 정보(SecurityContext)를 넣는다. 이후 Spring Security가
 * 세션에서 그 정보를 읽으므로 인가·CSRF·메서드 보안은 일반 로그인과 똑같이 적용된다(역할을 임의로 주지 않음).
 * <ul>
 * <li>{@link DevAutoLoginConfiguration}이 dev 프로필·설정값·실행 환경 DEV를 모두 만족할 때만 등록한다.</li>
 * <li>이 PC에서 보낸 요청(loopback)만 처리한다. 다른 PC에서 접속하면 일반 로그인 화면이 나온다.</li>
 * <li>GET 요청만 처리하고 정적 리소스·API는 건드리지 않는다.</li>
 * <li>계정 조회·비활성·잠금 검사와 로그인 성공 감사 기록은 일반 로그인과 같은 서비스를 쓴다.
 * 감사 기록에 실패하면 로그인시키지 않는다.</li>
 * <li>{@code /login?logout}처럼 안내 파라미터가 있는 로그인 화면은 그대로 보여 준다(로그아웃·실패 화면 확인용).
 * 파라미터 없는 {@code /login}은 자동 로그인 후 첫 화면으로 보낸다.</li>
 * </ul>
 */
final class DevAutoLoginFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(DevAutoLoginFilter.class);

	private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
	private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F.]*:[0-9a-fA-F:.]*");

	private static final String[] SKIPPED_PREFIXES = { "/css/", "/js/", "/images/", "/api/", "/error" };

	private final String loginId;
	private final AppUserDetailsService userDetailsService;
	private final LoginEventService loginEventService;
	private final SecuritySettingsService settingsService;
	/** 계정을 찾지 못했을 때 원인 확인 정보(연결 DB·계정 건수). 프로세스당 한 번만 조회한다. */
	private final Function<String, String> accountDiagnostics;
	private final AtomicBoolean diagnosed = new AtomicBoolean();

	DevAutoLoginFilter(String loginId, AppUserDetailsService userDetailsService, LoginEventService loginEventService,
			SecuritySettingsService settingsService, Function<String, String> accountDiagnostics) {
		this.loginId = loginId;
		this.userDetailsService = userDetailsService;
		this.loginEventService = loginEventService;
		this.settingsService = settingsService;
		this.accountDiagnostics = accountDiagnostics;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		if (!"GET".equals(request.getMethod())) {
			return true;
		}
		String path = pathOf(request);
		if ("/favicon.ico".equals(path)) {
			return true;
		}
		for (String prefix : SKIPPED_PREFIXES) {
			if (path.startsWith(prefix)) {
				return true;
			}
		}
		// 로그아웃·실패·만료 안내가 붙은 로그인 화면은 그대로 보여 준다.
		return LoginController.LOGIN_PATH.equals(path) && request.getQueryString() != null;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (!isLoopback(request.getRemoteAddr()) || hasAuthenticatedSession(request)) {
			chain.doFilter(request, response);
			return;
		}
		boolean loggedIn = login(request);
		if (loggedIn && LoginController.LOGIN_PATH.equals(pathOf(request))) {
			response.sendRedirect(request.getContextPath() + LoginSuccessHandler.SUCCESS_URL);
			return;
		}
		chain.doFilter(request, response);
	}

	/** 지정 계정으로 세션을 만든다. 만들 수 없으면 false이고 요청은 일반 로그인 흐름(로그인 화면)으로 간다. */
	private boolean login(HttpServletRequest request) {
		UserDetails user;
		try {
			user = userDetailsService.loadUserByUsername(loginId);
		} catch (UsernameNotFoundException e) {
			if (diagnosed.compareAndSet(false, true)) {
				log.warn("Dev auto-login skipped: configured account '{}' not found ({})", loginId,
						accountDiagnostics.apply(loginId));
			} else {
				log.warn("Dev auto-login skipped: configured account '{}' not found", loginId);
			}
			return false;
		} catch (RuntimeException e) {
			// DB 미구성·연결 실패 등. 요청을 실패시키지 않고 일반 로그인 화면으로 보낸다.
			log.error("Dev auto-login skipped: account lookup failed", e);
			return false;
		}
		if (!(user instanceof AppUserPrincipal principal)) {
			log.warn("Dev auto-login skipped: unexpected principal type");
			return false;
		}
		if (!principal.isEnabled() || !principal.isAccountNonLocked()) {
			log.warn("Dev auto-login skipped: configured account is disabled or locked");
			return false;
		}
		principal.eraseCredentials();
		try {
			loginEventService.recordSuccess(principal, request.getRemoteAddr(), TraceIds.fromRequest(request));
		} catch (RuntimeException e) {
			log.error("Dev auto-login skipped: login could not be recorded", e);
			return false;
		}
		// 기존 세션이 있으면 세션 ID를 바꾼다(일반 로그인의 세션 고정 방지와 같음).
		if (request.getSession(false) != null) {
			request.changeSessionId();
		}
		HttpSession session = request.getSession(true);
		session.setMaxInactiveInterval(settingsService.current().idleTimeoutMinutes() * 60);
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
		session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
		log.info("Dev auto-login: session created for configured account");
		return true;
	}

	private static boolean hasAuthenticatedSession(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session == null) {
			return false;
		}
		Object value = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
		if (!(value instanceof SecurityContext context)) {
			return false;
		}
		Authentication authentication = context.getAuthentication();
		return authentication != null && authentication.isAuthenticated()
				&& !(authentication instanceof AnonymousAuthenticationToken);
	}

	/** IP 문자열만 판별한다. 문자열이 IP 형식이 아니면 이름 조회 없이 false다. */
	static boolean isLoopback(String remoteAddr) {
		// IPv4 점 표기 또는 ':'가 있는 IPv6 표기만 받는다. 둘 다 getByName이 이름 조회 없이 해석한다.
		if (remoteAddr == null
				|| !(IPV4.matcher(remoteAddr).matches() || IPV6.matcher(remoteAddr).matches())) {
			return false;
		}
		try {
			return InetAddress.getByName(remoteAddr).isLoopbackAddress();
		} catch (UnknownHostException e) {
			return false;
		}
	}

	private static String pathOf(HttpServletRequest request) {
		String uri = request.getRequestURI();
		String contextPath = request.getContextPath();
		if (uri == null) {
			return "";
		}
		return (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
				? uri.substring(contextPath.length())
				: uri;
	}

}
