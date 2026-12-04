package com.security.web.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.persistence.inventory.InventoryRows.NameRow;
import com.security.web.inventory.OrganizationRules.SystemInput;

/** 회사·팀·시스템 입력 규칙(SCR-07, TC-07, D-063-2·4). 가상 이름만 쓴다. */
class OrganizationRulesTest {

	private static final UUID TEAM = UUID.fromString("00000000-0000-7000-8000-000000000001");

	private static NameRow row(String name) {
		NameRow row = new NameRow();
		row.id = UUID.randomUUID();
		row.name = name;
		row.nameNorm = OrganizationRules.normalizeName(name);
		return row;
	}

	@Test
	void duplicateIsCheckedOnNormalizedNameExcludingSelf() {
		NameRow existing = row("가상 결제 시스템");
		List<NameRow> siblings = List.of(existing);
		assertThat(OrganizationRules.duplicated("  가상   결제 시스템 ", siblings, null)).isTrue();
		assertThat(OrganizationRules.duplicated("ＡＢＣ", List.of(row("abc")), null)).isTrue();
		// 자기 자신의 이름으로 저장하는 수정은 중복이 아니다.
		assertThat(OrganizationRules.duplicated("가상 결제 시스템", siblings, existing.id)).isFalse();
		assertThat(OrganizationRules.duplicated("가상 정산 시스템", siblings, null)).isFalse();
	}

	@Test
	void namesDifferingOnlyByWhitespaceAreDuplicates() {
		// 공백 위치·개수만 다르면 같은 이름(D-065). 전각 공백도 공백으로 본다.
		assertThat(OrganizationRules.normalizeName(" 가상회사 A ")).isEqualTo("가상회사a");
		assertThat(OrganizationRules.duplicated("가상회사A", List.of(row("가상회사 A")), null)).isTrue();
		assertThat(OrganizationRules.duplicated("가상　회사Ａ", List.of(row("가상회사A")), null)).isTrue();
		assertThat(OrganizationRules.similarNames("가상회사A", List.of(row("가상회사 A")), null)).isEmpty();
	}

	@Test
	void rowsSavedWithTheOldNormStillCountAsDuplicates() {
		// 규칙 변경 전에 저장한 name_norm(공백 유지)과 상관없이 이름에서 다시 계산해 비교한다.
		NameRow legacy = row("가상 회사 B");
		legacy.nameNorm = "가상 회사 b";
		assertThat(OrganizationRules.duplicated("가상회사B", List.of(legacy), null)).isTrue();
	}

	@Test
	void namesDifferingOnlyBySymbolsNeedConfirmation() {
		List<NameRow> siblings = List.of(row("Demo-Portal"), row("Other"));
		assertThat(OrganizationRules.duplicated("Demo Portal", siblings, null)).isFalse();
		assertThat(OrganizationRules.similarNames("Demo Portal", siblings, null)).containsExactly("Demo-Portal");
		assertThat(OrganizationRules.similarNames("Demo-Portal", siblings, null)).isEmpty();
		assertThat(OrganizationRules.similarNames("---", siblings, null)).isEmpty();
	}

	@Test
	void systemInputIsCleanedAndCriticalityDefaultsToUndecided() {
		SystemInput clean = OrganizationRules
				.clean(new SystemInput(TEAM, "  가상  시스템 ", " PROD ", "  ", " 담당 A ", "  "));
		assertThat(clean.name()).isEqualTo("가상 시스템");
		assertThat(clean.environment()).isEqualTo("PROD");
		assertThat(clean.criticality()).isEqualTo("UNDECIDED");
		assertThat(clean.manager()).isEqualTo("담당 A");
		assertThat(clean.note()).isNull();
		assertThat(OrganizationRules.systemErrors(clean)).isEmpty();
	}

	@Test
	void systemErrorsCoverRequiredEnumAndLength() {
		SystemInput input = OrganizationRules
				.clean(new SystemInput(null, " ", "LIVE", "URGENT", "m".repeat(101), "n".repeat(1001)));
		assertThat(OrganizationRules.systemErrors(input)).extracting(FieldErrorItem::field)
				.containsExactlyInAnyOrder("teamId", "name", "environment", "criticality", "manager", "note");
		SystemInput longName = OrganizationRules.clean(new SystemInput(TEAM, "가".repeat(101), "DEV", null, null, null));
		assertThat(OrganizationRules.systemErrors(longName)).extracting(FieldErrorItem::code)
				.containsExactly("TOO_LONG");
	}

	@Test
	void suspendAndRetireNeedReason() {
		assertThat(OrganizationRules.systemStatusErrors("SUSPENDED", null)).extracting(FieldErrorItem::field)
				.containsExactly("reason");
		assertThat(OrganizationRules.systemStatusErrors("RETIRED", null)).extracting(FieldErrorItem::field)
				.containsExactly("reason");
		assertThat(OrganizationRules.systemStatusErrors("RETIRED", "가상 사유")).isEmpty();
		assertThat(OrganizationRules.systemStatusErrors("OPERATING", null)).isEmpty();
		assertThat(OrganizationRules.systemStatusErrors("DELETED", "x")).extracting(FieldErrorItem::field)
				.containsExactly("status");
		assertThat(OrganizationRules.systemStatusErrors("operating", null)).isNotEmpty();
	}

	@Test
	void organizationStatusAllowsOnlyActiveOrInactive() {
		assertThat(OrganizationRules.organizationStatusErrors("ACTIVE")).isEmpty();
		assertThat(OrganizationRules.organizationStatusErrors("INACTIVE")).isEmpty();
		assertThat(OrganizationRules.organizationStatusErrors("RETIRED")).hasSize(1);
		assertThat(OrganizationRules.organizationStatusErrors(null)).hasSize(1);
	}

	@Test
	void textLimitAddsError() {
		List<FieldErrorItem> errors = new ArrayList<>();
		OrganizationRules.text(errors, "reason", "r".repeat(1000), OrganizationRules.MAX_REASON);
		assertThat(errors).isEmpty();
		OrganizationRules.text(errors, "reason", "r".repeat(1001), OrganizationRules.MAX_REASON);
		assertThat(errors).extracting(FieldErrorItem::code).containsExactly("TOO_LONG");
	}

}
