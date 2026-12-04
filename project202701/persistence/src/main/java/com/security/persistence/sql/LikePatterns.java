package com.security.persistence.sql;

/**
 * LIKE 검색용 바인딩 값 생성(CLAUDE.md §8.1).
 * <p>
 * 사용자가 입력한 %, _, \ 를 문자 그대로 검색하도록 escape한 뒤 와일드카드를 붙인다.
 * Mapper에서는 반드시 바인딩하고 escape 문자를 명시한다.
 * <pre>{@code name ILIKE #{namePattern} ESCAPE '\'}</pre>
 * 입력값 검증(길이, 허용 문자)은 호출 측에서 먼저 한다. 이 클래스는 SQL 바인딩을 대체하지 않는다.
 */
public final class LikePatterns {

	private static final char ESCAPE = '\\';

	private LikePatterns() {
	}

	/** 부분 일치: {@code %value%} */
	public static String contains(String value) {
		return "%" + escape(value) + "%";
	}

	/** 앞부분 일치: {@code value%} */
	public static String startsWith(String value) {
		return escape(value) + "%";
	}

	/** LIKE 특수문자를 escape한다. */
	public static String escape(String value) {
		if (value == null) {
			throw new IllegalArgumentException("value is required");
		}
		StringBuilder out = new StringBuilder(value.length() + 8);
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '%' || c == '_' || c == ESCAPE) {
				out.append(ESCAPE);
			}
			out.append(c);
		}
		return out.toString();
	}

}
