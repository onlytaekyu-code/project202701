package com.security.web.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.security.common.code.vuln.CodeGroup;
import com.security.common.error.FieldErrorItem;

/** 공통코드 입력 규칙(SCR-17 공통코드 탭, D-063-12). */
class CodeRulesTest {

	@Test
	void groupAcceptsPathStyleAndEnumNames() {
		assertThat(CodeRules.group("product-category")).isEqualTo(CodeGroup.PRODUCT_CATEGORY);
		assertThat(CodeRules.group("asset-type")).isEqualTo(CodeGroup.ASSET_TYPE);
		assertThat(CodeRules.group("ASSET_TYPE")).isEqualTo(CodeGroup.ASSET_TYPE);
		assertThat(CodeRules.group("environment")).isNull();
		assertThat(CodeRules.group(null)).isNull();
	}

	@Test
	void codeFormatIsCheckedOnlyOnCreate() {
		assertThat(CodeRules.errors("WEB_SERVER2", true, "웹 서버", 10)).isEmpty();
		for (String bad : new String[] { "A", "web", "1ABC", "AB-C", "A".repeat(33), null }) {
			assertThat(CodeRules.errors(bad, true, "라벨", 10)).as(String.valueOf(bad))
					.extracting(FieldErrorItem::field).containsExactly("code");
		}
		assertThat(CodeRules.errors("web", false, "라벨", 10)).isEmpty();
	}

	@Test
	void labelAndSortOrderAreRequiredAndBounded() {
		assertThat(CodeRules.errors("AB", true, CodeRules.label("  "), null)).extracting(FieldErrorItem::field)
				.containsExactly("label", "sortOrder");
		assertThat(CodeRules.errors("AB", true, "가".repeat(51), 1)).extracting(FieldErrorItem::code)
				.containsExactly("TOO_LONG");
		assertThat(CodeRules.errors("AB", true, "라벨", 0)).extracting(FieldErrorItem::field)
				.containsExactly("sortOrder");
		assertThat(CodeRules.errors("AB", true, "라벨", 10000)).extracting(FieldErrorItem::field)
				.containsExactly("sortOrder");
		assertThat(CodeRules.label("  웹   서버 ")).isEqualTo("웹 서버");
	}

}
