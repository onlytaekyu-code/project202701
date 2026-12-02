package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.web.advisory.UploadRules.Decision;
import com.security.web.advisory.UploadRules.DecisionKind;
import com.security.web.advisory.UploadRules.Existing;

/**
 * 업로드 입력 규칙과 중복 판단(SCR-02, D-039-3, TC-03).
 */
class UploadRulesTest {

	private static final YearMonth NOW = YearMonth.of(2026, 12);

	@Test
	void reportMonthFormatAndRange() {
		assertThat(UploadRules.isValidReportMonth("2026-05", NOW)).isTrue();
		assertThat(UploadRules.isValidReportMonth("2000-01", NOW)).isTrue();
		assertThat(UploadRules.isValidReportMonth("2027-01", NOW)).as("다음 달까지 허용").isTrue();

		assertThat(UploadRules.isValidReportMonth("2027-02", NOW)).isFalse();
		assertThat(UploadRules.isValidReportMonth("1999-12", NOW)).isFalse();
		assertThat(UploadRules.isValidReportMonth("2026-13", NOW)).isFalse();
		assertThat(UploadRules.isValidReportMonth("2026-5", NOW)).isFalse();
		assertThat(UploadRules.isValidReportMonth("2026/05", NOW)).isFalse();
		assertThat(UploadRules.isValidReportMonth(null, NOW)).isFalse();
	}

	@Test
	void displayFilenameDropsPathAndRequiresXlsx() {
		assertThat(UploadRules.displayFilename("공지_7월.xlsx")).isEqualTo("공지_7월.xlsx");
		assertThat(UploadRules.displayFilename("C:\\Users\\me\\공지(5월).XLSX")).isEqualTo("공지(5월).XLSX");
		assertThat(UploadRules.displayFilename("../../etc/notice.xlsx")).isEqualTo("notice.xlsx");
		assertThat(UploadRules.displayFilename("  공지.xlsx  ")).isEqualTo("공지.xlsx");

		assertThat(UploadRules.displayFilename("공지.xls")).isNull();
		assertThat(UploadRules.displayFilename("공지.xlsm")).isNull();
		assertThat(UploadRules.displayFilename(".xlsx")).isNull();
		assertThat(UploadRules.displayFilename("a\u0000b.xlsx")).isNull();
		assertThat(UploadRules.displayFilename("a".repeat(256) + ".xlsx")).isNull();
		assertThat(UploadRules.displayFilename(null)).isNull();
	}

	@Test
	void noteIsOptionalAndLimited() {
		assertThat(UploadRules.note(null)).isNull();
		assertThat(UploadRules.note("   ")).isNull();
		assertThat(UploadRules.note(" 재전송본 \n확인 ")).isEqualTo("재전송본 \n확인");
		assertThat(UploadRules.note("가".repeat(500))).hasSize(500);

		assertThat(UploadRules.note("가".repeat(501))).isSameAs(UploadRules.INVALID);
		assertThat(UploadRules.note("a\u0007b")).isSameAs(UploadRules.INVALID);
	}

	@Test
	void newFileIsNew() {
		Decision decision = UploadRules.decide(List.of(), "2026-05", false);

		assertThat(decision.kind()).isEqualTo(DecisionKind.NEW);
	}

	@Test
	void sameFileSameMonthIsDuplicateOfOriginal() {
		UUID original = UUID.randomUUID();
		List<Existing> existing = List.of(new Existing(original, "2026-05"));

		Decision decision = UploadRules.decide(existing, "2026-05", false);

		assertThat(decision.kind()).isEqualTo(DecisionKind.DUPLICATE);
		assertThat(decision.duplicateOf()).isEqualTo(original);
	}

	@Test
	void sameFileSameMonthIsDuplicateEvenWhenConfirmed() {
		UUID original = UUID.randomUUID();
		List<Existing> existing = List.of(new Existing(UUID.randomUUID(), "2026-04"), new Existing(original, "2026-05"));

		Decision decision = UploadRules.decide(existing, "2026-05", true);

		assertThat(decision.kind()).isEqualTo(DecisionKind.DUPLICATE);
		assertThat(decision.duplicateOf()).isEqualTo(original);
	}

	@Test
	void sameFileOtherMonthNeedsConfirmation() {
		List<Existing> existing = List.of(new Existing(UUID.randomUUID(), "2026-07"),
				new Existing(UUID.randomUUID(), "2026-04"), new Existing(UUID.randomUUID(), "2026-07"));

		Decision decision = UploadRules.decide(existing, "2026-05", false);

		assertThat(decision.kind()).isEqualTo(DecisionKind.CONFIRM_OTHER_MONTH);
		assertThat(decision.otherMonths()).containsExactly("2026-04", "2026-07");
	}

	@Test
	void sameFileOtherMonthConfirmedIsNew() {
		List<Existing> existing = List.of(new Existing(UUID.randomUUID(), "2026-04"));

		Decision decision = UploadRules.decide(existing, "2026-05", true);

		assertThat(decision.kind()).isEqualTo(DecisionKind.NEW);
	}

}
