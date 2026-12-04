package com.security.web.product;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 표준 제품·별칭 이름 정규화(D-050-1·3): NFKC, 소문자(Locale.ROOT), 공백 연속을 공백 하나로, 앞뒤 공백 제거.
 * 제어문자는 공백으로 본다. 유사도 비교는 하지 않는다(SCR-17 "유사도는 제안만", 자동 통합 금지).
 */
public final class ProductNames {

	private static final Pattern SPACES = Pattern.compile("[\\s\\p{Cc}\\p{Zs}]+");

	private ProductNames() {
	}

	/** 정규화한 값. null이면 빈 문자열. */
	public static String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		String value = Normalizer.normalize(raw, Normalizer.Form.NFKC);
		value = SPACES.matcher(value).replaceAll(" ").strip();
		return value.toLowerCase(Locale.ROOT);
	}

	/** 표시용 값: NFKC와 공백 정리만 한다(대소문자 유지). null이면 null. */
	public static String display(String raw) {
		if (raw == null) {
			return null;
		}
		String value = SPACES.matcher(Normalizer.normalize(raw, Normalizer.Form.NFKC)).replaceAll(" ").strip();
		return value.isEmpty() ? null : value;
	}

}
