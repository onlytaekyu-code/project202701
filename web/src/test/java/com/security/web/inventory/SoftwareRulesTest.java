package com.security.web.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.inventory.SoftwareRules.SoftwareInput;

/** 설치 제품 입력 규칙(SCR-08, §4.3·§5.1, D-063-9·10·11). 가상 제조사·제품명만 쓴다. */
class SoftwareRulesTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
	private static final Set<String> CATEGORIES = Set.of("OS", "WAS", "DBMS");

	private static SoftwareInput input(String version, boolean versionUnknown, String status, Boolean checkEnabled,
			String excludeReason, String evidence, String verifiedOn, boolean verifiedUnknown) {
		return new SoftwareInput(null, " Demo  Vendor ", "Demo Server", "WAS", version, versionUnknown, null, null,
				null, null, null, null, null, null, null, status, checkEnabled, excludeReason, evidence, verifiedOn,
				verifiedUnknown, null);
	}

	private static List<String> fields(SoftwareInput raw) {
		return SoftwareRules.errors(SoftwareRules.clean(raw), CATEGORIES, TODAY).stream().map(FieldErrorItem::field)
				.toList();
	}

	@Test
	void validInputIsCleanedWithDefaults() {
		SoftwareInput clean = SoftwareRules.clean(input(" 10.1.2 ", false, null, null, "무시", null, "2026-12-01", false));
		assertThat(clean.vendorRaw()).isEqualTo("Demo Vendor");
		assertThat(clean.versionRaw()).isEqualTo("10.1.2");
		assertThat(clean.status()).isEqualTo("IN_USE");
		assertThat(clean.checkEnabled()).isTrue();
		// 점검 포함이면 제외 사유는 버린다.
		assertThat(clean.excludeReason()).isNull();
		assertThat(SoftwareRules.errors(clean, CATEGORIES, TODAY)).isEmpty();
	}

	@Test
	void unknownVersionMustBeEmptyAndPlaceholderWordsAreRejected() {
		assertThat(fields(input(null, true, null, null, null, null, null, true))).isEmpty();
		assertThat(fields(input("1.0", true, null, null, null, null, null, true))).containsExactly("versionRaw");
		assertThat(fields(input(null, false, null, null, null, null, null, true))).containsExactly("versionRaw");
		for (String word : List.of("0", "latest", "LATEST", "최신", "미상", "unknown", "?", "-", "N/A")) {
			List<FieldErrorItem> errors = SoftwareRules.errors(
					SoftwareRules.clean(input(word, false, null, null, null, null, null, true)), CATEGORIES, TODAY);
			assertThat(errors).as(word).extracting(FieldErrorItem::code).containsExactly("UNKNOWN_VALUE");
		}
		// 0으로 시작하는 실제 버전은 받는다.
		assertThat(fields(input("0.9.1", false, null, null, null, null, null, true))).isEmpty();
		assertThat(fields(input("1.0\n2.0", false, null, null, null, null, null, true))).containsExactly("versionRaw");
	}

	@Test
	void excludeNeedsReasonAndNotUsedNeedsEvidence() {
		assertThat(fields(input("1", false, null, false, null, null, null, true))).containsExactly("excludeReason");
		assertThat(fields(input("1", false, null, false, "가상 사유", null, null, true))).isEmpty();
		assertThat(fields(input("1", false, "NOT_USED", null, null, null, null, true))).containsExactly("evidence");
		assertThat(fields(input("1", false, "NOT_USED", null, null, "가상 근거", null, true))).isEmpty();
		assertThat(fields(input("1", false, "REMOVED", null, null, null, null, true))).containsExactly("status");
	}

	@Test
	void verifiedDateIsDateOrExplicitUnknown() {
		assertThat(fields(input("1", false, null, null, null, null, null, false))).containsExactly("verifiedOn");
		assertThat(fields(input("1", false, null, null, null, null, "2026-12-04", true))).containsExactly("verifiedOn");
		assertThat(fields(input("1", false, null, null, null, null, "2026-12-05", false))).containsExactly("verifiedOn");
		assertThat(fields(input("1", false, null, null, null, null, "1999-12-31", false))).containsExactly("verifiedOn");
		assertThat(fields(input("1", false, null, null, null, null, "2026/12/01", false))).containsExactly("verifiedOn");
		assertThat(fields(input("1", false, null, null, null, null, "2026-12-04", false))).isEmpty();
	}

	@Test
	void requiredNamesCategoryPortsAndIdentifiers() {
		SoftwareInput bad = new SoftwareInput(null, " ", null, "MIDDLEWARE", "1", false, null, null, null, null, null,
				null, List.of(0, 443), "cpe:bad", "npm/x", null, null, null, null, null, true, null);
		assertThat(fields(bad)).containsExactlyInAnyOrder("vendorRaw", "productRaw", "categoryCode", "ports", "cpe",
				"purl");
		SoftwareInput ok = new SoftwareInput(null, "v", "p", "OS", "1", false, null, null, null, null, null, null,
				List.of(443, 8443), null, null, null, null, null, null, null, true, null);
		assertThat(fields(ok)).isEmpty();
	}

	@Test
	void portsTextIsSortedAndDeduplicated() {
		assertThat(SoftwareRules.portsText(List.of(8443, 443, 443))).isEqualTo("443,8443");
		assertThat(SoftwareRules.portsText(List.of())).isNull();
		assertThat(SoftwareRules.portsText(null)).isNull();
	}

	@Test
	void instanceKeyIgnoresCaseSpacingAndPathSeparators() {
		String key = SoftwareRules.instanceKey(null, "Demo Vendor", "Demo Server", "C:\\Demo\\Server\\", null);
		assertThat(key).hasSize(64).matches("[0-9a-f]{64}");
		assertThat(SoftwareRules.instanceKey(null, " demo  vendor", "DEMO SERVER", "C:/Demo/Server", " "))
				.isEqualTo(key);
		// 경로 대소문자, 다른 설치 경로, 표준 제품 연결은 다른 설치로 본다.
		assertThat(SoftwareRules.instanceKey(null, "Demo Vendor", "Demo Server", "c:/demo/server", null))
				.isNotEqualTo(key);
		assertThat(SoftwareRules.instanceKey(null, "Demo Vendor", "Demo Server", "D:/Demo/Server", null))
				.isNotEqualTo(key);
		UUID product = UUID.fromString("00000000-0000-7000-8000-000000000003");
		assertThat(SoftwareRules.instanceKey(product, "x", "y", null, null))
				.isEqualTo(SoftwareRules.instanceKey(product, "other", "names", null, null));
	}

	@Test
	void versionMismatchOnlyForNumericScheme() {
		assertThat(SoftwareRules.versionMismatch("NUMERIC_DOTTED", "10.0.1")).isFalse();
		assertThat(SoftwareRules.versionMismatch("NUMERIC_DOTTED", "10.0.1-beta")).isTrue();
		assertThat(SoftwareRules.versionMismatch("NUMERIC_DOTTED", null)).isFalse();
		assertThat(SoftwareRules.versionMismatch(null, "abc")).isFalse();
	}

}
