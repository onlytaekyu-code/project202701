package com.security.web.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.inventory.AssetRules.AssetInput;

/** 자산 입력 규칙(SCR-08, D-063 AI 진행 3). 문서용 예약 대역(192.0.2.0/24, 2001:db8::/32)만 쓴다. */
class AssetRulesTest {

	private static final UUID SYSTEM = UUID.fromString("00000000-0000-7000-8000-000000000002");
	private static final Set<String> TYPES = Set.of("SERVER", "NETWORK", "LOGICAL");

	@Test
	void ipv4IsAcceptedOnlyInDottedDecimal() {
		assertThat(AssetRules.normalizeIp(" 192.0.2.10 ")).isEqualTo("192.0.2.10");
		assertThat(AssetRules.normalizeIp("0.0.0.0")).isEqualTo("0.0.0.0");
		for (String bad : List.of("192.0.2.256", "192.0.2", "192.0.2.010", "3221225985", "0x7f.0.0.1", "host.example",
				"192.0.2.1/24", "")) {
			assertThat(AssetRules.normalizeIp(bad)).as(bad).isNull();
		}
		assertThat(AssetRules.normalizeIp(null)).isNull();
	}

	@Test
	void ipv6IsNormalizedToRfc5952() {
		assertThat(AssetRules.normalizeIp("2001:DB8:0:0:0:0:0:1")).isEqualTo("2001:db8::1");
		assertThat(AssetRules.normalizeIp("2001:db8:0:0:1:0:0:1")).isEqualTo("2001:db8::1:0:0:1");
		assertThat(AssetRules.normalizeIp("2001:db8:0:1:1:1:1:1")).isEqualTo("2001:db8:0:1:1:1:1:1");
		assertThat(AssetRules.normalizeIp("::1")).isEqualTo("::1");
		assertThat(AssetRules.normalizeIp("::")).isEqualTo("::");
		// 길이가 같은 0 묶음이 둘이면 앞쪽을 줄인다(RFC 5952 4.2.3).
		assertThat(AssetRules.normalizeIp("fe80:0:0:0:1:0:0:0")).isEqualTo("fe80::1:0:0:0");
		for (String bad : List.of("fe80::1%eth0", "[2001:db8::1]", "2001:db8::1/64", "2001:db8:::1", "gggg::1")) {
			assertThat(AssetRules.normalizeIp(bad)).as(bad).isNull();
		}
	}

	@Test
	void ipsAreDeduplicatedAfterNormalization() {
		assertThat(AssetRules.normalizeIps(List.of("2001:db8::1", "2001:DB8:0::1", "192.0.2.1", "192.0.2.1")))
				.containsExactly("2001:db8::1", "192.0.2.1");
		assertThat(AssetRules.normalizeIps(null)).isEmpty();
	}

	@Test
	void validInputHasNoErrors() {
		AssetInput input = AssetRules.clean(new AssetInput(SYSTEM, "  demo-web-01 ", "SERVER", " 웹 ",
				Arrays.asList(" 192.0.2.1 ", "", null), null));
		assertThat(input.hostname()).isEqualTo("demo-web-01");
		assertThat(input.ipAddresses()).containsExactly("192.0.2.1");
		assertThat(AssetRules.errors(input, TYPES)).isEmpty();
	}

	@Test
	void errorsCoverRequiredTypeIpFormatAndCount() {
		AssetInput missing = AssetRules.clean(new AssetInput(null, " ", "STORAGE", null, List.of("bad-ip"), null));
		assertThat(AssetRules.errors(missing, TYPES)).extracting(FieldErrorItem::field)
				.containsExactlyInAnyOrder("systemId", "hostname", "assetType", "ipAddresses");
		AssetInput tooMany = AssetRules.clean(new AssetInput(SYSTEM, "h", "SERVER", null,
				Collections.nCopies(17, "192.0.2.1"), null));
		assertThat(AssetRules.errors(tooMany, TYPES)).extracting(FieldErrorItem::code).containsExactly("TOO_MANY");
		AssetInput longName = AssetRules.clean(new AssetInput(SYSTEM, "h".repeat(201), "SERVER", null, null, null));
		assertThat(AssetRules.errors(longName, TYPES)).extracting(FieldErrorItem::code).containsExactly("TOO_LONG");
	}

	@Test
	void retireNeedsReason() {
		assertThat(AssetRules.statusErrors("RETIRED", null)).extracting(FieldErrorItem::field)
				.containsExactly("reason");
		assertThat(AssetRules.statusErrors("RETIRED", "가상 사유")).isEmpty();
		assertThat(AssetRules.statusErrors("ACTIVE", null)).isEmpty();
		assertThat(AssetRules.statusErrors("SUSPENDED", null)).extracting(FieldErrorItem::field)
				.containsExactly("status");
	}

}
