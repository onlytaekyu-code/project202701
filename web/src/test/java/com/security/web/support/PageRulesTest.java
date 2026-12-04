package com.security.web.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;

/**
 * 목록 페이지·검색 조건 공통 검사(sub01 §2.1·§6.3).
 */
class PageRulesTest {

	@Test
	void defaultsAndAllowedSizes() {
		List<FieldErrorItem> errors = new ArrayList<>();
		assertThat(PageRules.page(null, errors)).isZero();
		assertThat(PageRules.size(null, errors)).isEqualTo(50);
		assertThat(PageRules.size(100, errors)).isEqualTo(100);
		assertThat(errors).isEmpty();
	}

	@Test
	void rejectsOutOfRangePageAndSize() {
		List<FieldErrorItem> errors = new ArrayList<>();
		PageRules.page(-1, errors);
		PageRules.page(10_001, errors);
		PageRules.size(30, errors);
		assertThat(errors).extracting(FieldErrorItem::field).containsExactly("page", "page", "size");
	}

	@Test
	void textIsTrimmedAndLimited() {
		List<FieldErrorItem> errors = new ArrayList<>();
		assertThat(PageRules.text("  abc ", "q", errors)).isEqualTo("abc");
		assertThat(PageRules.text("   ", "q", errors)).isNull();
		assertThat(PageRules.text("x".repeat(101), "q", errors)).isNull();
		assertThat(errors).extracting(FieldErrorItem::code).containsExactly("TOO_LONG");
	}

	@Test
	void oneOfAcceptsOnlyAllowedValues() {
		List<FieldErrorItem> errors = new ArrayList<>();
		assertThat(PageRules.oneOf(" ACTIVE ", Set.of("ACTIVE"), "status", errors)).isEqualTo("ACTIVE");
		assertThat(PageRules.oneOf("", Set.of("ACTIVE"), "status", errors)).isNull();
		assertThat(PageRules.oneOf("DROP", Set.of("ACTIVE"), "status", errors)).isNull();
		assertThat(errors).extracting(FieldErrorItem::field).containsExactly("status");
	}

}
