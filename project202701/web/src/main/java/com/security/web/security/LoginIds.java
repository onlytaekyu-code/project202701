package com.security.web.security;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 로그인 ID 정규화. DB 제약(ck_users_login_id_format)과 같은 형식만 받는다.
 */
public final class LoginIds {

	/** users.login_id CHECK와 같은 형식(V001). 저장 값은 소문자다. */
	private static final Pattern FORMAT = Pattern.compile("^[a-z0-9][a-z0-9._-]{2,63}$");

	private LoginIds() {
	}

	/**
	 * 앞뒤 공백을 제거하고 소문자로 바꾼다. 형식이 맞지 않으면 null이다.
	 * 형식 검사를 통과한 값만 감사 로그·화면에 남긴다(비밀번호를 ID 칸에 잘못 입력한 경우 등의 노출 축소).
	 */
	public static String normalize(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip().toLowerCase(Locale.ROOT);
		return FORMAT.matcher(value).matches() ? value : null;
	}

}
