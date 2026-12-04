package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryQuery;
import com.security.web.advisory.HistoryRules.Parsed;

/**
 * 업로드 이력·수신 행 조회 조건 검증(SCR-06, DEV-01-03).
 */
class HistoryRulesTest {

	private static Parsed parse(String from, String to, String month, String status, String q, Integer page,
			Integer size) {
		return HistoryRules.parse("ADVISORY", new HistoryQuery(from, to, month, status, q, null, page, size, null));
	}

	private static List<String> fields(Parsed parsed) {
		return parsed.errors().stream().map(FieldErrorItem::field).toList();
	}

	private static Parsed sorted(String sort) {
		return HistoryRules.parse("ADVISORY", new HistoryQuery(null, null, null, null, null, null, null, null, sort));
	}

	@Test
	void sortDefaultsToNewestRegistration() {
		Parsed parsed = sorted(null);

		assertThat(parsed.errors()).isEmpty();
		assertThat(parsed.criteria().getSortField()).isEqualTo("CREATED_AT");
		assertThat(parsed.criteria().isSortDesc()).isTrue();
	}

	@Test
	void sortAcceptsAllowedFieldsAndDirections() {
		assertThat(sorted("reportMonth,asc").criteria().getSortField()).isEqualTo("REPORT_MONTH");
		assertThat(sorted("reportMonth,asc").criteria().isSortDesc()).isFalse();
		assertThat(sorted("filename,desc").criteria().getSortField()).isEqualTo("FILENAME");
		assertThat(sorted("committedAt,desc").criteria().getSortField()).isEqualTo("COMMITTED_AT");
	}

	@Test
	void sortRejectsUnknownValues() {
		for (String sort : new String[] { "b.id,desc", "createdAt", "createdAt,DESC", "createdAt,desc,x", "status,asc" }) {
			assertThat(fields(sorted(sort))).as(sort).containsExactly("sort");
		}
	}

	@Test
	void emptyQueryUsesDefaults() {
		Parsed parsed = parse(null, "", "  ", null, "", null, null);

		assertThat(parsed.errors()).isEmpty();
		assertThat(parsed.page()).isZero();
		assertThat(parsed.size()).isEqualTo(50);
		assertThat(parsed.criteria().getKind()).isEqualTo("ADVISORY");
		assertThat(parsed.criteria().getCreatedFrom()).isNull();
		assertThat(parsed.criteria().getCreatedTo()).isNull();
		assertThat(parsed.criteria().getReportMonth()).isNull();
		assertThat(parsed.criteria().getStatus()).isNull();
		assertThat(parsed.criteria().getFilenamePattern()).isNull();
		assertThat(parsed.criteria().getSourcePattern()).isNull();
		assertThat(parsed.criteria().getLimit()).isEqualTo(50);
		assertThat(parsed.criteria().getOffset()).isZero();
	}

	@Test
	void dateRangeIsWholeDaysInKorea() {
		Parsed parsed = parse("2026-12-01", "2026-12-02", null, null, null, null, null);

		assertThat(parsed.errors()).isEmpty();
		// 화면 날짜는 한국 시각 기준. 끝 날짜는 다음 날 0시 전까지(상한 제외).
		assertThat(parsed.criteria().getCreatedFrom().toInstant())
				.isEqualTo(OffsetDateTime.of(2026, 11, 30, 15, 0, 0, 0, ZoneOffset.UTC).toInstant());
		assertThat(parsed.criteria().getCreatedTo().toInstant())
				.isEqualTo(OffsetDateTime.of(2026, 12, 2, 15, 0, 0, 0, ZoneOffset.UTC).toInstant());
	}

	@Test
	void sameStartAndEndDayIsAllowed() {
		assertThat(parse("2026-12-02", "2026-12-02", null, null, null, null, null).errors()).isEmpty();
	}

	@Test
	void rejectsReversedOrMalformedDates() {
		assertThat(fields(parse("2026-12-03", "2026-12-02", null, null, null, null, null))).containsExactly("to");
		assertThat(fields(parse("2026-2-01", null, null, null, null, null, null))).containsExactly("from");
		assertThat(fields(parse("2026-02-30", null, null, null, null, null, null))).containsExactly("from");
		assertThat(fields(parse(null, "2026/12/02", null, null, null, null, null))).containsExactly("to");
	}

	@Test
	void reportMonthMustBeYearMonth() {
		assertThat(parse(null, null, "2026-05", null, null, null, null).criteria().getReportMonth())
				.isEqualTo("2026-05");
		assertThat(fields(parse(null, null, "2026-13", null, null, null, null))).containsExactly("reportMonth");
		assertThat(fields(parse(null, null, "2026-5", null, null, null, null))).containsExactly("reportMonth");
	}

	@Test
	void statusMustBeKnown() {
		for (String status : List.of("RECEIVED", "MAPPED", "PREVIEWED", "COMMITTED", "FAILED", "DUPLICATE")) {
			assertThat(parse(null, null, null, status, null, null, null).criteria().getStatus()).isEqualTo(status);
		}
		assertThat(fields(parse(null, null, null, "committed", null, null, null))).containsExactly("status");
		assertThat(fields(parse(null, null, null, "DELETED", null, null, null))).containsExactly("status");
	}

	@Test
	void filenameQueryIsEscapedForLike() {
		Parsed parsed = parse(null, null, null, null, " 50%_공지\\ ", null, null);

		assertThat(parsed.criteria().getFilenamePattern()).isEqualTo("%50\\%\\_공지\\\\%");
	}

	@Test
	void filenameQueryLengthLimit() {
		assertThat(parse(null, null, null, null, "a".repeat(100), null, null).errors()).isEmpty();
		assertThat(fields(parse(null, null, null, null, "a".repeat(101), null, null))).containsExactly("q");
	}

	@Test
	void sourceQueryIsEscapedAndLimited() {
		Parsed parsed = HistoryRules.parse("ADVISORY",
				new HistoryQuery(null, null, null, null, null, " KISA_보안% ", null, null, null));
		assertThat(parsed.criteria().getSourcePattern()).isEqualTo("%KISA\\_보안\\%%");

		Parsed tooLong = HistoryRules.parse("ADVISORY",
				new HistoryQuery(null, null, null, null, null, "a".repeat(101), null, null, null));
		assertThat(fields(tooLong)).containsExactly("source");
	}

	@Test
	void pageAndSizeBecomeLimitAndOffset() {
		Parsed parsed = parse(null, null, null, null, null, 3, 20);

		assertThat(parsed.criteria().getLimit()).isEqualTo(20);
		assertThat(parsed.criteria().getOffset()).isEqualTo(60);
	}

	@Test
	void rejectsOutOfRangePageAndSize() {
		assertThat(fields(parse(null, null, null, null, null, -1, null))).containsExactly("page");
		assertThat(fields(parse(null, null, null, null, null, 10_001, null))).containsExactly("page");
		assertThat(fields(parse(null, null, null, null, null, null, 30))).containsExactly("size");
		assertThat(fields(parse(null, null, null, null, null, null, 0))).containsExactly("size");
	}

	@Test
	void reportsEveryInvalidField() {
		Parsed parsed = parse("x", "y", "z", "BAD", "a".repeat(101), -1, 7);

		assertThat(parsed.criteria()).isNull();
		assertThat(fields(parsed)).containsExactlyInAnyOrder("from", "to", "reportMonth", "status", "q", "page",
				"size");
	}

	@Test
	void receiptFilterAllowsStatusesAndWarning() {
		List<FieldErrorItem> errors = new ArrayList<>();

		assertThat(HistoryRules.receiptFilter(null, errors)).isNull();
		assertThat(HistoryRules.receiptFilter(" ", errors)).isNull();
		assertThat(HistoryRules.receiptFilter("RECEIVED", errors)).isEqualTo("RECEIVED");
		assertThat(HistoryRules.receiptFilter("CANDIDATE", errors)).isEqualTo("CANDIDATE");
		assertThat(HistoryRules.receiptFilter("EXCLUDED", errors)).isEqualTo("EXCLUDED");
		assertThat(HistoryRules.receiptFilter("WARNING", errors)).isEqualTo("WARNING");
		assertThat(errors).isEmpty();

		assertThat(HistoryRules.receiptFilter("EMPTY", errors)).isNull();
		assertThat(errors).extracting(FieldErrorItem::field).containsExactly("filter");
	}

	@Test
	void downloadFilenameFallsBackWhenOriginalIsUnusable() {
		assertThat(HistoryRules.downloadFilename("공지(5월).xlsx", "2026-05")).isEqualTo("공지(5월).xlsx");
		assertThat(HistoryRules.downloadFilename("C:\\temp\\공지.xlsx", "2026-05")).isEqualTo("공지.xlsx");
		assertThat(HistoryRules.downloadFilename(null, "2026-05")).isEqualTo("advisory-2026-05.xlsx");
		assertThat(HistoryRules.downloadFilename("notice.xls", "2026-05")).isEqualTo("advisory-2026-05.xlsx");
		assertThat(HistoryRules.downloadFilename("a\nb.xlsx", "2026-05")).isEqualTo("advisory-2026-05.xlsx");
	}

}
