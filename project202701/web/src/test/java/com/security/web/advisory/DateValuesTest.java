package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/**
 * 공지 날짜 필드 해석(sub01 §4.1 "날짜 실패 원문+경고").
 */
class DateValuesTest {

	private static final LocalDate MAY_1 = LocalDate.of(2026, 5, 1);

	@Test
	void parsesCommonFormats() {
		assertThat(DateValues.parse("2026-05-01")).isEqualTo(MAY_1);
		assertThat(DateValues.parse("2026.05.01")).isEqualTo(MAY_1);
		assertThat(DateValues.parse("2026/5/1")).isEqualTo(MAY_1);
		assertThat(DateValues.parse("2026. 5. 1.")).isEqualTo(MAY_1);
		assertThat(DateValues.parse("2026년 5월 1일")).isEqualTo(MAY_1);
		assertThat(DateValues.parse("20260501")).isEqualTo(MAY_1);
		assertThat(DateValues.parse(" 2026-05-01 14:30:00 ")).as("시각은 버린다").isEqualTo(MAY_1);
		assertThat(DateValues.parse("２０２６-０５-０１")).as("전각 숫자(NFKC)").isEqualTo(MAY_1);
	}

	@Test
	void rejectsAmbiguousOrInvalidValues() {
		assertThat(DateValues.parse("26-05-01")).as("두 자리 연도").isNull();
		assertThat(DateValues.parse("2026-13-01")).isNull();
		assertThat(DateValues.parse("2026-02-30")).isNull();
		assertThat(DateValues.parse("5월 초")).isNull();
		assertThat(DateValues.parse("미정")).isNull();
		assertThat(DateValues.parse("")).isNull();
		assertThat(DateValues.parse((String) null)).isNull();
	}

	@Test
	void usesDateCellValueFirst() {
		SheetData.Cell dateCell = new SheetData.Cell(1, "5/1/26", "DATE", MAY_1, false, false);
		assertThat(DateValues.parse(dateCell)).isEqualTo(MAY_1);
		assertThat(DateValues.parse((SheetData.Cell) null)).isNull();
	}

}
