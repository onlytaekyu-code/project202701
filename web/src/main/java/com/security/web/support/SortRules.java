package com.security.web.support;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.security.common.error.FieldErrorItem;

/**
 * 목록 정렬 조건(sub01 §2.1·§6.3 "허용 필드 정렬", {@code sort=updatedAt,desc}, D-063-13).
 * <p>
 * 허용 목록에 있는 키만 돌려주며 Mapper는 이 키를 choose로 고정 SQL에 대응시킨다. 외부 입력이 SQL에 들어가지 않는다(CLAUDE.md §8.1).
 */
public final class SortRules {

	static final int MAX_SORT_LENGTH = 50;

	private SortRules() {
	}

	/**
	 * @param key  허용 정렬 키
	 * @param desc 내림차순이면 true
	 */
	public record Sort(String key, boolean desc) {
	}

	/**
	 * "키" 또는 "키,asc|desc"를 해석한다. 비어 있으면 기본값, 허용되지 않은 키·방향은 오류를 더하고 기본값을 돌려준다.
	 *
	 * @param raw        요청 값
	 * @param allowed    허용 키
	 * @param defaultKey 기본 키(기본 방향은 내림차순: 최신 일시 우선, §2.1)
	 */
	public static Sort parse(String raw, Set<String> allowed, String defaultKey, List<FieldErrorItem> errors) {
		Sort fallback = new Sort(defaultKey, true);
		if (raw == null || raw.isBlank()) {
			return fallback;
		}
		String value = raw.strip();
		if (value.length() > MAX_SORT_LENGTH) {
			errors.add(new FieldErrorItem("sort", "NOT_ALLOWED", "정렬 조건이 올바르지 않습니다."));
			return fallback;
		}
		String[] parts = value.split(",", -1);
		if (parts.length > 2) {
			errors.add(new FieldErrorItem("sort", "NOT_ALLOWED", "정렬 조건이 올바르지 않습니다."));
			return fallback;
		}
		String key = parts[0].strip();
		if (!allowed.contains(key)) {
			errors.add(new FieldErrorItem("sort", "NOT_ALLOWED", "정렬할 수 없는 항목입니다."));
			return fallback;
		}
		if (parts.length == 1) {
			return new Sort(key, false);
		}
		String direction = parts[1].strip().toLowerCase(Locale.ROOT);
		if (!direction.equals("asc") && !direction.equals("desc")) {
			errors.add(new FieldErrorItem("sort", "NOT_ALLOWED", "정렬 방향은 asc 또는 desc입니다."));
			return fallback;
		}
		return new Sort(key, direction.equals("desc"));
	}

}
