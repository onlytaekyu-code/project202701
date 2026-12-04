package com.security.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import com.security.common.code.RoleCode;

/**
 * 개발 전용 자동 로그인 필터(D-058)의 처리 조건. DB 없이 서비스 대역(test double)을 쓴다.
 * 계정 정보는 가상 값이다.
 */
class DevAutoLoginFilterTest {

	private static final String LOGIN_ID = "dev.user";
	private static final String CONTEXT_KEY = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

	private final FakeUserDetailsService users = new FakeUserDetailsService();
	private final FakeLoginEventService events = new FakeLoginEventService();
	private int diagnosticsCalls;
	private final DevAutoLoginFilter filter = new DevAutoLoginFilter(LOGIN_ID, users, events,
			new FakeSettingsService(), id -> {
				diagnosticsCalls++;
				return "diagnostics";
			});

	@Test
	void logsInLoopbackGetRequestWithoutSession() throws Exception {
		MockHttpServletRequest request = get("/", "127.0.0.1");
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertNotNull(chain.getRequest(), "request continues to the next filter");
		SecurityContext context = assertInstanceOf(SecurityContext.class,
				request.getSession(false).getAttribute(CONTEXT_KEY));
		AppUserPrincipal principal = assertInstanceOf(AppUserPrincipal.class,
				context.getAuthentication().getPrincipal());
		assertTrue(context.getAuthentication().isAuthenticated());
		assertEquals(LOGIN_ID, principal.getLoginId());
		assertNull(principal.getPassword(), "password hash is erased");
		assertEquals(1, events.successCount, "login success is audited");
		assertEquals(30 * 60, request.getSession(false).getMaxInactiveInterval());
	}

	@Test
	void acceptsIpv6Loopback() throws Exception {
		MockHttpServletRequest request = get("/", "0:0:0:0:0:0:0:1");

		filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

		assertNotNull(request.getSession(false).getAttribute(CONTEXT_KEY));
	}

	@Test
	void ignoresRequestFromOtherPc() throws Exception {
		MockHttpServletRequest request = get("/", "10.0.0.15");
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		assertNotNull(chain.getRequest());
		assertNull(request.getSession(false));
		assertEquals(0, events.successCount);
	}

	@Test
	void plainLoginPageRedirectsToHomeAfterLogin() throws Exception {
		MockHttpServletRequest request = get("/login", "127.0.0.1");
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, response, chain);

		assertEquals("/", response.getRedirectedUrl());
		assertNull(chain.getRequest(), "login page is not rendered");
		assertNotNull(request.getSession(false).getAttribute(CONTEXT_KEY));
	}

	@Test
	void loginPageWithNoticeIsShownAsIs() throws Exception {
		MockHttpServletRequest request = get("/login", "127.0.0.1");
		request.setQueryString("logout");
		MockFilterChain chain = new MockFilterChain();

		filter.doFilter(request, new MockHttpServletResponse(), chain);

		assertNotNull(chain.getRequest());
		assertNull(request.getSession(false));
		assertEquals(0, events.successCount);
	}

	@Test
	void skipsNonGetStaticAndApiRequests() throws Exception {
		MockHttpServletRequest post = get("/", "127.0.0.1");
		post.setMethod("POST");
		for (MockHttpServletRequest request : List.of(post, get("/css/app.css", "127.0.0.1"),
				get("/js/pages/vuln/a.js", "127.0.0.1"), get("/api/v1/advisories", "127.0.0.1"),
				get("/favicon.ico", "127.0.0.1"))) {
			filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
			assertNull(request.getSession(false), request.getMethod() + " " + request.getRequestURI());
		}
		assertEquals(0, events.successCount);
	}

	@Test
	void keepsExistingAuthenticatedSession() throws Exception {
		MockHttpSession session = new MockHttpSession();
		SecurityContext existing = SecurityContextHolder.createEmptyContext();
		AppUserPrincipal other = principal("other.user", true, true);
		existing.setAuthentication(
				UsernamePasswordAuthenticationToken.authenticated(other, null, other.getAuthorities()));
		session.setAttribute(CONTEXT_KEY, existing);
		MockHttpServletRequest request = get("/", "127.0.0.1");
		request.setSession(session);

		filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

		assertEquals(existing, session.getAttribute(CONTEXT_KEY));
		assertEquals(0, events.successCount);
	}

	@Test
	void changesExistingAnonymousSessionId() throws Exception {
		MockHttpSession session = new MockHttpSession();
		String before = session.getId();
		MockHttpServletRequest request = get("/", "127.0.0.1");
		request.setSession(session);

		filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

		assertNotEquals(before, request.getSession(false).getId());
	}

	@Test
	void doesNotLogInMissingDisabledOrLockedAccount() throws Exception {
		users.mode = Mode.MISSING;
		assertNoLogin();
		users.mode = Mode.DISABLED;
		assertNoLogin();
		users.mode = Mode.LOCKED;
		assertNoLogin();
		assertEquals(0, events.successCount);
	}

	@Test
	void runsAccountDiagnosticsOnlyOncePerProcess() throws Exception {
		users.mode = Mode.MISSING;
		assertNoLogin();
		assertNoLogin();
		assertEquals(1, diagnosticsCalls);
	}

	@Test
	void diagnosticsUrlDropsQueryString() {
		assertEquals("jdbc:postgresql://localhost:5432/project202701",
				DevAutoLoginDiagnostics.withoutQuery("jdbc:postgresql://localhost:5432/project202701?ssl=true"));
		assertEquals("unknown", DevAutoLoginDiagnostics.withoutQuery(null));
	}

	@Test
	void fallsBackToLoginPageWhenAccountLookupFails() throws Exception {
		users.mode = Mode.LOOKUP_ERROR;
		assertNoLogin();
		assertEquals(0, events.successCount);
	}

	@Test
	void doesNotLogInWhenAuditFails() throws Exception {
		events.fail = true;
		assertNoLogin();
	}

	@Test
	void loopbackCheckDoesNotResolveHostNames() {
		assertTrue(DevAutoLoginFilter.isLoopback("127.0.0.1"));
		assertTrue(DevAutoLoginFilter.isLoopback("::1"));
		assertFalse(DevAutoLoginFilter.isLoopback("192.168.0.10"));
		assertFalse(DevAutoLoginFilter.isLoopback("localhost"));
		assertFalse(DevAutoLoginFilter.isLoopback("cafe"));
		assertFalse(DevAutoLoginFilter.isLoopback(""));
		assertFalse(DevAutoLoginFilter.isLoopback(null));
	}

	private void assertNoLogin() throws Exception {
		MockHttpServletRequest request = get("/", "127.0.0.1");
		MockFilterChain chain = new MockFilterChain();
		filter.doFilter(request, new MockHttpServletResponse(), chain);
		assertNotNull(chain.getRequest(), "request goes on to the normal login flow");
		assertNull(request.getSession(false));
	}

	private static MockHttpServletRequest get(String uri, String remoteAddr) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
		request.setRemoteAddr(remoteAddr);
		return request;
	}

	private static AppUserPrincipal principal(String loginId, boolean enabled, boolean nonLocked) {
		return new AppUserPrincipal(UUID.randomUUID(), loginId, "Dev User", "{hash}", enabled, nonLocked,
				List.of(RoleCode.ADMIN));
	}

	private enum Mode {
		NORMAL,
		MISSING,
		DISABLED,
		LOCKED,
		LOOKUP_ERROR
	}

	private static final class FakeUserDetailsService extends AppUserDetailsService {

		Mode mode = Mode.NORMAL;

		FakeUserDetailsService() {
			super(null);
		}

		@Override
		public UserDetails loadUserByUsername(String username) {
			return switch (mode) {
				case MISSING -> throw new UsernameNotFoundException("login id not found");
				case DISABLED -> principal(username, false, true);
				case LOCKED -> principal(username, true, false);
				case LOOKUP_ERROR -> throw new IllegalStateException("database unavailable");
				case NORMAL -> principal(username, true, true);
			};
		}

	}

	private static final class FakeLoginEventService extends LoginEventService {

		int successCount;
		boolean fail;

		FakeLoginEventService() {
			super(null, null);
		}

		@Override
		public void recordSuccess(AppUserPrincipal principal, String clientIp, String traceId) {
			if (fail) {
				throw new IllegalStateException("audit failed");
			}
			successCount++;
		}

	}

	private static final class FakeSettingsService extends SecuritySettingsService {

		FakeSettingsService() {
			super(null);
		}

		@Override
		public SecuritySettings current() {
			return SecuritySettings.DEFAULTS;
		}

	}

}
