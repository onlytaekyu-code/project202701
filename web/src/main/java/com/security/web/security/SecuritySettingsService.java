package com.security.web.security;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import com.security.persistence.setting.AppSettingMapper;
import com.security.persistence.setting.AppSettingValue;

/**
 * app_settings의 보안 설정을 읽는다(D-022).
 * <p>
 * <ul>
 * <li>값은 JSON 숫자 또는 true/false만 받는다. 범위를 벗어나거나 형식이 다르면 기본값을 쓰고 경고를 남긴다.
 * 범위는 잘못된 설정으로 잠금·제한이 사실상 꺼지거나 과도해지는 것을 막는 안전 한계다.</li>
 * <li>로그인 요청마다 DB를 읽지 않도록 60초 동안 캐시한다. UI-20에서 바꾼 값은 최대 60초 뒤 반영된다.</li>
 * <li>DB를 읽지 못하면 직전 값(없으면 기본값)을 쓴다.</li>
 * </ul>
 */
@Service
public class SecuritySettingsService {

	private static final Logger log = LoggerFactory.getLogger(SecuritySettingsService.class);

	static final String KEY_IDLE_TIMEOUT = "security.session.idle-timeout-minutes";
	static final String KEY_COOKIE_SECURE = "security.session.cookie-secure";
	static final String KEY_MAX_FAILURES = "security.login.max-failures";
	static final String KEY_LOCK_MINUTES = "security.login.lock-minutes";
	static final String KEY_RATE_LIMIT = "security.login.rate-limit-per-minute";

	private static final List<String> KEYS = List.of(KEY_IDLE_TIMEOUT, KEY_COOKIE_SECURE, KEY_MAX_FAILURES,
			KEY_LOCK_MINUTES, KEY_RATE_LIMIT);

	private static final long CACHE_NANOS = 60_000_000_000L;
	private static final Pattern INTEGER = Pattern.compile("^[0-9]{1,6}$");

	private final AppSettingMapper appSettingMapper;
	private volatile Cached cached;

	public SecuritySettingsService(AppSettingMapper appSettingMapper) {
		this.appSettingMapper = appSettingMapper;
	}

	public SecuritySettings current() {
		Cached snapshot = cached;
		long now = System.nanoTime();
		if (snapshot != null && now - snapshot.loadedAt < CACHE_NANOS) {
			return snapshot.settings;
		}
		SecuritySettings loaded = load(snapshot);
		cached = new Cached(loaded, now);
		return loaded;
	}

	private SecuritySettings load(Cached previous) {
		Map<String, String> values = new HashMap<>();
		try {
			for (AppSettingValue row : appSettingMapper.selectValues(KEYS)) {
				values.put(row.getSettingKey(), row.getValueJson());
			}
		} catch (DataAccessException e) {
			log.warn("Security settings could not be read; using {} values", previous == null ? "default" : "previous");
			return previous == null ? SecuritySettings.DEFAULTS : previous.settings;
		}
		SecuritySettings defaults = SecuritySettings.DEFAULTS;
		return new SecuritySettings(
				// 허용 범위는 D-024-6(2026-12-01 사용자 확인): 세션 최대 9시간, 잠금 기준 최대 15회
				intValue(values, KEY_IDLE_TIMEOUT, defaults.idleTimeoutMinutes(), 5, 540),
				booleanValue(values, KEY_COOKIE_SECURE, defaults.cookieSecure()),
				intValue(values, KEY_MAX_FAILURES, defaults.maxLoginFailures(), 3, 15),
				intValue(values, KEY_LOCK_MINUTES, defaults.lockMinutes(), 1, 1440),
				intValue(values, KEY_RATE_LIMIT, defaults.loginRateLimitPerMinute(), 1, 1000));
	}

	private static int intValue(Map<String, String> values, String key, int defaultValue, int min, int max) {
		String raw = values.get(key);
		if (raw == null) {
			return defaultValue;
		}
		String text = raw.strip();
		if (INTEGER.matcher(text).matches()) {
			int value = Integer.parseInt(text);
			if (value >= min && value <= max) {
				return value;
			}
		}
		log.warn("Invalid setting value ignored: key={}, allowedRange={}..{}", key, min, max);
		return defaultValue;
	}

	private static boolean booleanValue(Map<String, String> values, String key, boolean defaultValue) {
		String raw = values.get(key);
		if (raw == null) {
			return defaultValue;
		}
		String text = raw.strip();
		if ("true".equals(text) || "false".equals(text)) {
			return Boolean.parseBoolean(text);
		}
		log.warn("Invalid setting value ignored: key={}, expected=true|false", key);
		return defaultValue;
	}

	private record Cached(SecuritySettings settings, long loadedAt) {
	}

}
