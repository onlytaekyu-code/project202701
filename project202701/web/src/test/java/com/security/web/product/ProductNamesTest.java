package com.security.web.product;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 표준 제품·별칭 이름 정규화(D-050-1·3).
 */
class ProductNamesTest {

	@Test
	void normalizeFoldsWidthCaseAndSpaces() {
		assertThat(ProductNames.normalize("  Ｓａｍｐｌｅ\u3000Web\t\tServer ")).isEqualTo("sample web server");
		assertThat(ProductNames.normalize("Sample\nServer")).isEqualTo("sample server");
	}

	@Test
	void normalizeNullAndBlankAreEmpty() {
		assertThat(ProductNames.normalize(null)).isEmpty();
		assertThat(ProductNames.normalize(" \t ")).isEmpty();
	}

	@Test
	void displayKeepsCaseButCleansSpaces() {
		assertThat(ProductNames.display("  Example   Corp ")).isEqualTo("Example Corp");
		assertThat(ProductNames.display("   ")).isNull();
		assertThat(ProductNames.display(null)).isNull();
	}

}
