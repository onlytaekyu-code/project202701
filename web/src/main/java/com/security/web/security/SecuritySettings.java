package com.security.web.security;

/**
 * 세션·로그인 보안 설정(D-022). 값은 app_settings에서 읽고, 없거나 형식이 맞지 않으면 개발 기본값을 쓴다.
 * 설정 화면(UI-20, WP-08-04)에서 바꾼다. 개발 기본값은 운영 기준 수치가 아니다.
 *
 * @param idleTimeoutMinutes      로그인 세션 유휴 만료(분)
 * @param cookieSecure            세션 쿠키 Secure 속성. 웹 기동 시 한 번 적용된다(변경 후 재기동 필요)
 * @param maxLoginFailures        잠금까지의 연속 로그인 실패 횟수
 * @param lockMinutes             잠금 시간(분)
 * @param loginRateLimitPerMinute 같은 접속 IP의 분당 로그인 요청 한도(초과 시 429)
 */
public record SecuritySettings(
		int idleTimeoutMinutes,
		boolean cookieSecure,
		int maxLoginFailures,
		int lockMinutes,
		int loginRateLimitPerMinute) {

	/** 개발 기본값(D-022). */
	public static final SecuritySettings DEFAULTS = new SecuritySettings(30, false, 5, 15, 10);

}
