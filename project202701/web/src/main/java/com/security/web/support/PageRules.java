package com.security.web.support;

import java.util.List;
import java.util.Set;

import com.security.common.error.FieldErrorItem;

/**
 * 목록 페이지 조건 검증(sub01 §2.1·§6.3: 20/50/100, 최대 100). 업로드 이력(HistoryRules)과 같은 규칙이다.
 */
public final class PageRules {

	public static final Set<Integer> PAGE_SIZES = Set.of(20, 50, 100);
	public static final int DEFAULT_PAGE_SIZE = 50;
	public static final int MAX_PAGE = 10_000;
	public static final int MAX_TEXT_QUERY = 100;

	private PageRules() {
	}

	/** 0부터. 범위 밖이면 오류를 더하고 0. */
	public static int page(Integer raw, List<FieldErrorItem> errors) {
		if (raw == null) {
			return 0;
		}
		if (raw < 0 || raw > MAX_PAGE) {
			errors.add(new FieldErrorItem("page", "RANGE", "페이지 번호가 범위를 벗어났습니다."));
			return 0;
		}
		return raw;
	}

	public static int size(Integer raw, List<FieldErrorItem> errors) {
		if (raw == null) {
			return DEFAULT_PAGE_SIZE;
		}
		if (!PAGE_SIZES.contains(raw)) {
			errors.add(new FieldErrorItem("size", "NOT_ALLOWED", "페이지 크기는 20, 50, 100 중 하나입니다."));
			return DEFAULT_PAGE_SIZE;
		}
		return raw;
	}

	/** 검색어: 앞뒤 공백 제거, 빈 값은 null, 100자 초과는 오류. */
	public static String text(String raw, String field, List<FieldErrorItem> errors) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip();
		if (value.isEmpty()) {
			return null;
		}
		if (value.length() > MAX_TEXT_QUERY) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", "검색어는 100자 이내로 입력해 주세요."));
			return null;
		}
		return value;
	}

	/** 허용 값 중 하나 또는 null. */
	public static String oneOf(String raw, Set<String> allowed, String field, List<FieldErrorItem> errors) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String value = raw.strip();
		if (!allowed.contains(value)) {
			errors.add(new FieldErrorItem(field, "NOT_ALLOWED", "허용되지 않은 값입니다."));
			return null;
		}
		return value;
	}

}
