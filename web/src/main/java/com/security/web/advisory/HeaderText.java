package com.security.web.advisory;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 헤더 문자열 정규화(sub01 §4.1 "헤더 정규화(NFKC·trim·개행·공백)").
 */
final class HeaderText {

	private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0\\u3000]+");

	private HeaderText() {
	}

	/** 표시용: NFKC, 줄바꿈·연속 공백을 공백 하나로, 앞뒤 공백 제거. 빈 값은 빈 문자열. */
	static String display(String raw) {
		if (raw == null) {
			return "";
		}
		String value = Normalizer.normalize(raw, Normalizer.Form.NFKC);
		return WHITESPACE.matcher(value).replaceAll(" ").strip();
	}

	/** 비교용: 표시용 값에서 공백을 모두 빼고 소문자로(예: "조치 필요사항"과 "조치필요사항"을 같게 본다). */
	static String matchKey(String raw) {
		return WHITESPACE.matcher(display(raw)).replaceAll("").toLowerCase(Locale.ROOT);
	}

}
