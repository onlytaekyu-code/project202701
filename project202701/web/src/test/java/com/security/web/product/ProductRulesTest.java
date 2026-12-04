package com.security.web.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.persistence.product.ProductRows.RuleValueRow;
import com.security.web.product.ProductRules.ProductInput;

/**
 * 표준 제품 입력 검사·버전 규칙 변경 영향(SCR-17, D-047-9, D-050).
 */
class ProductRulesTest {

	private static final Set<String> CATEGORIES = Set.of("WEB_WAS", "DBMS");

	private static ProductInput input(String vendor, String product, String category, String scheme, String omitted,
			String cpe, String purl) {
		return ProductRules.clean(new ProductInput(vendor, product, category, scheme, omitted, cpe, purl));
	}

	private static List<String> fields(List<FieldErrorItem> errors) {
		return errors.stream().map(e -> e.field() + ":" + e.code()).toList();
	}

	@Test
	void validNumericProductHasNoErrors() {
		ProductInput ok = input(" Example  Corp ", "Sample Server", "WEB_WAS", "NUMERIC_DOTTED", "ZERO_FILL",
				"cpe:2.3:a:example:sample_server:*:*:*:*:*:*:*:*", "pkg:generic/example/sample-server");
		assertThat(ProductRules.errors(ok, CATEGORIES)).isEmpty();
		assertThat(ok.vendorName()).isEqualTo("Example Corp");
	}

	@Test
	void requiresNamesCategoryAndScheme() {
		ProductInput missing = input(" ", null, "UNKNOWN", "SEMVER", null, null, null);
		assertThat(fields(ProductRules.errors(missing, CATEGORIES))).containsExactlyInAnyOrder(
				"vendorName:REQUIRED", "productName:REQUIRED", "categoryCode:NOT_ALLOWED", "versionScheme:NOT_ALLOWED");
	}

	@Test
	void omittedComponentOnlyForNumericScheme() {
		assertThat(fields(ProductRules.errors(input("A", "B", "DBMS", "NUMERIC_DOTTED", null, null, null), CATEGORIES)))
				.containsExactly("omittedComponent:REQUIRED");
		assertThat(fields(ProductRules.errors(input("A", "B", "DBMS", "VENDOR_DEFINED", "ZERO_FILL", null, null),
				CATEGORIES))).containsExactly("omittedComponent:NOT_ALLOWED");
		assertThat(ProductRules.errors(input("A", "B", "DBMS", "UNSUPPORTED", " ", null, null), CATEGORIES)).isEmpty();
	}

	@Test
	void rejectsMalformedIdentifiersAndLongNames() {
		ProductInput bad = input("A".repeat(201), "B", "DBMS", "UNSUPPORTED", null, "cpe:/a:example:x",
				"generic/example");
		assertThat(fields(ProductRules.errors(bad, CATEGORIES))).containsExactlyInAnyOrder("vendorName:TOO_LONG",
				"cpe:FORMAT", "purl:FORMAT");
	}

	@Test
	void aliasRequiresProductName() {
		assertThat(fields(ProductRules.aliasErrors(null, null))).containsExactly("productAlias:REQUIRED");
		assertThat(ProductRules.aliasErrors(null, "Sample")).isEmpty();
		assertThat(fields(ProductRules.aliasErrors("V".repeat(201), "Sample"))).containsExactly("vendorAlias:TOO_LONG");
	}

	@Test
	void detectsSchemeChange() {
		assertThat(ProductRules.schemeChanged("NUMERIC_DOTTED", "ZERO_FILL", "NUMERIC_DOTTED", "ZERO_FILL")).isFalse();
		assertThat(ProductRules.schemeChanged("NUMERIC_DOTTED", "ZERO_FILL", "NUMERIC_DOTTED", "AS_WRITTEN")).isTrue();
		assertThat(ProductRules.schemeChanged("VENDOR_DEFINED", null, "NUMERIC_DOTTED", "ZERO_FILL")).isTrue();
	}

	@Test
	void fitsChecksValuesOnlyForNumericScheme() {
		assertThat(ProductRules.fits("NUMERIC_DOTTED", Arrays.asList("2.4.0", null, "2.4.62"))).isTrue();
		assertThat(ProductRules.fits("NUMERIC_DOTTED", List.of("2.4.0", "15.0(2)SE"))).isFalse();
		assertThat(ProductRules.fits("VENDOR_DEFINED", List.of("15.0(2)SE"))).isTrue();
	}

	@Test
	void impactCountsRuleRowsAndUnfitRows() {
		UUID fit = UUID.randomUUID();
		UUID unfit = UUID.randomUUID();
		List<RuleValueRow> rows = List.of(row(fit, "1.0", "2.0", null, null), row(fit, null, null, "1.5", null),
				row(unfit, null, null, "15.0(2)SE", null));

		ProductService.Impact impact = ProductService.impactOf(rows, "NUMERIC_DOTTED");

		assertThat(impact.affected()).isEqualTo(2);
		assertThat(impact.unfit()).containsExactly(unfit);
		assertThat(ProductService.impactOf(rows, "VENDOR_DEFINED").unfit()).isEmpty();
		assertThat(ProductService.impactOf(List.of(), "NUMERIC_DOTTED").impact().affectedRuleCount()).isZero();
	}

	@Test
	void sameNameComparesNormalizedVendorAndProduct() {
		assertThat(ProductRules.sameName(" example  CORP", "Sample Server", "Example Corp", "sample server")).isTrue();
		assertThat(ProductRules.sameName(null, "Sample", "", "SAMPLE")).isTrue();
		assertThat(ProductRules.sameName("Example", "Sample", "Example", "Sample Pro")).isFalse();
		assertThat(ProductRules.sameName("Other", "Sample", "Example", "Sample")).isFalse();
	}

	@Test
	void proposalIsEmptyOnlyWhenEveryValueIsMissing() {
		assertThat(ProductRules.isEmpty(null)).isTrue();
		assertThat(ProductRules.isEmpty(input(null, null, null, null, null, null, null))).isTrue();
		assertThat(ProductRules.isEmpty(input(null, null, null, null, null, null, "pkg:generic/x/y"))).isFalse();
		assertThat(ProductRules.isEmpty(input("Example", "Sample", "WEB_WAS", "UNSUPPORTED", null, null, null)))
				.isFalse();
	}

	private static RuleValueRow row(UUID id, String lower, String upper, String exact, String branch) {
		RuleValueRow row = new RuleValueRow();
		row.affectedProductId = id;
		row.lowerBound = lower;
		row.upperBound = upper;
		row.exactVersion = exact;
		row.branch = branch;
		return row;
	}

}
