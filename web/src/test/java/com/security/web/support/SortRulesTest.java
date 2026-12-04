package com.security.web.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.support.SortRules.Sort;

/** 목록 정렬 조건(D-063-13): 허용 키만, 방향 asc/desc, 비면 기본(내림차순). */
class SortRulesTest {

	private static final Set<String> ALLOWED = Set.of("name", "updatedAt");

	@Test
	void emptyValueUsesDefaultDescending() {
		List<FieldErrorItem> errors = new ArrayList<>();
		assertThat(SortRules.parse(null, ALLOWED, "updatedAt", errors)).isEqualTo(new Sort("updatedAt", true));
		assertThat(SortRules.parse("  ", ALLOWED, "updatedAt", errors)).isEqualTo(new Sort("updatedAt", true));
		assertThat(errors).isEmpty();
	}

	@Test
	void keyAloneIsAscendingAndDirectionIsCaseInsensitive() {
		List<FieldErrorItem> errors = new ArrayList<>();
		assertThat(SortRules.parse("name", ALLOWED, "updatedAt", errors)).isEqualTo(new Sort("name", false));
		assertThat(SortRules.parse("name,DESC", ALLOWED, "updatedAt", errors)).isEqualTo(new Sort("name", true));
		assertThat(SortRules.parse(" name , asc ", ALLOWED, "updatedAt", errors)).isEqualTo(new Sort("name", false));
		assertThat(errors).isEmpty();
	}

	@Test
	void unknownKeyOrDirectionIsRejectedWithFallback() {
		for (String raw : List.of("password", "name;drop", "name,up", "name,asc,desc", "x".repeat(51),
				"updated_at")) {
			List<FieldErrorItem> errors = new ArrayList<>();
			assertThat(SortRules.parse(raw, ALLOWED, "updatedAt", errors)).as(raw)
					.isEqualTo(new Sort("updatedAt", true));
			assertThat(errors).as(raw).extracting(FieldErrorItem::field).containsExactly("sort");
		}
	}

}
