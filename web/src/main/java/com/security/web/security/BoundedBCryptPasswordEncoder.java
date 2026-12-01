package com.security.web.security;

import java.nio.charset.StandardCharsets;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * BCrypt cost 12 비밀번호 해시(D-020).
 * <p>
 * BCrypt는 72바이트까지만 처리한다. 긴 비밀번호를 잘라서 해시하지 않도록:
 * <ul>
 * <li>{@link #encode}: 72바이트를 넘으면 거부한다. 비밀번호 설정 화면(UI-20)은 이 한도를 먼저 검증한다.</li>
 * <li>{@link #matches}: 72바이트를 넘는 입력은 항상 불일치로 처리한다(로그인 실패와 같은 응답).</li>
 * </ul>
 * 저장 형식은 {@code $2a$12$...}이다.
 */
final class BoundedBCryptPasswordEncoder implements PasswordEncoder {

	static final int STRENGTH = 12;
	static final int MAX_PASSWORD_BYTES = 72;

	private final BCryptPasswordEncoder delegate = new BCryptPasswordEncoder(STRENGTH);

	@Override
	public String encode(CharSequence rawPassword) {
		if (rawPassword == null || exceedsLimit(rawPassword)) {
			throw new IllegalArgumentException("password must be 1 to 72 bytes");
		}
		return delegate.encode(rawPassword);
	}

	@Override
	public boolean matches(CharSequence rawPassword, String encodedPassword) {
		if (rawPassword == null || encodedPassword == null || encodedPassword.isEmpty() || exceedsLimit(rawPassword)) {
			return false;
		}
		return delegate.matches(rawPassword, encodedPassword);
	}

	@Override
	public boolean upgradeEncoding(String encodedPassword) {
		return delegate.upgradeEncoding(encodedPassword);
	}

	private static boolean exceedsLimit(CharSequence rawPassword) {
		return rawPassword.toString().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
	}

}
