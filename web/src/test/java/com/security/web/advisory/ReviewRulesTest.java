package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.AdvisoryReviewModels.ReviewQuery;
import com.security.web.advisory.ReviewRules.Parsed;

/**
 * 추출 검토 목록 조건(SCR-04, DEV-02-01).
 */
class ReviewRulesTest {

	private static Parsed parse(String month, String source, String status, String q, Integer page, Integer size) {
		return ReviewRules.parse(new ReviewQuery(month, source, status, q, null, null, page, size));
	}

	private static Parsed parseRow(String row) {
		return ReviewRules.parse(new ReviewQuery(null, null, null, null, row, null, null, null));
	}

	@Test
	void emptyQueryUsesDefaults() {
		Parsed parsed = parse(null, " ", "", null, null, null);

		assertThat(parsed.errors()).isEmpty();
		assertThat(parsed.criteria().getReportMonth()).isNull();
		assertThat(parsed.criteria().getSourcePattern()).isNull();
		assertThat(parsed.criteria().isNotExtracted()).isFalse();
		assertThat(parsed.criteria().getRevisionStatus()).isNull();
		assertThat(parsed.criteria().getTitlePattern()).isNull();
		assertThat(parsed.criteria().getCveId()).isNull();
		assertThat(parsed.criteria().getRowNumber()).isNull();
		assertThat(parsed.criteria().getLimit()).isEqualTo(50);
		assertThat(parsed.criteria().getOffset()).isZero();
	}

	@Test
	void notExtractedIsSeparateFromRevisionStatus() {
		Parsed notExtracted = parse(null, null, "NOT_EXTRACTED", null, null, null);
		assertThat(notExtracted.criteria().isNotExtracted()).isTrue();
		assertThat(notExtracted.criteria().getRevisionStatus()).isNull();

		Parsed draft = parse(null, null, "DRAFT", null, null, null);
		assertThat(draft.criteria().isNotExtracted()).isFalse();
		assertThat(draft.criteria().getRevisionStatus()).isEqualTo("DRAFT");
	}

	@Test
	void cveQueryIsExactUppercaseOtherwiseTitleLike() {
		Parsed cve = parse(null, null, null, " cve-2031-12345 ", null, null);
		assertThat(cve.criteria().getCveId()).isEqualTo("CVE-2031-12345");
		assertThat(cve.criteria().getTitlePattern()).isNull();

		Parsed title = parse(null, null, null, "원격_실행 100%", null, null);
		assertThat(title.criteria().getCveId()).isNull();
		assertThat(title.criteria().getTitlePattern()).isEqualTo("%원격\\_실행 100\\%%");

		// 번호 일부는 CVE 정확 일치가 아니라 제목 검색
		assertThat(parse(null, null, null, "CVE-2031", null, null).criteria().getTitlePattern()).isEqualTo("%CVE-2031%");
	}

	@Test
	void sourceIsEscaped() {
		assertThat(parse(null, "예제_센터", null, null, null, null).criteria().getSourcePattern()).isEqualTo("%예제\\_센터%");
	}

	@Test
	void batchIdAndPagingPassThrough() {
		UUID batchId = UUID.randomUUID();
		Parsed parsed = ReviewRules.parse(new ReviewQuery("2031-07", null, null, null, null, batchId, 2, 20));

		assertThat(parsed.criteria().getBatchId()).isEqualTo(batchId);
		assertThat(parsed.criteria().getReportMonth()).isEqualTo("2031-07");
		assertThat(parsed.criteria().getLimit()).isEqualTo(20);
		assertThat(parsed.criteria().getOffset()).isEqualTo(40);
	}

	@Test
	void rowNumberIsExactWithinExcelRange() {
		assertThat(parseRow(" 12 ").criteria().getRowNumber()).isEqualTo(12);
		assertThat(parseRow("1").criteria().getRowNumber()).isEqualTo(1);
		assertThat(parseRow("1048576").criteria().getRowNumber()).isEqualTo(1_048_576);
		assertThat(parseRow("").criteria().getRowNumber()).isNull();
	}

	@Test
	void rejectsRowOutsideRangeOrNotNumber() {
		for (String raw : new String[] { "0", "1048577", "9999999", "-3", "12a", "1.5", "１２", "12345678" }) {
			Parsed parsed = parseRow(raw);
			assertThat(parsed.criteria()).as(raw).isNull();
			assertThat(parsed.errors()).as(raw).extracting(FieldErrorItem::field).containsExactly("row");
		}
	}

	@Test
	void rejectsInvalidValues() {
		Parsed parsed = parse("2031-13", "a".repeat(101), "APPROVE", "b".repeat(101), -1, 30);

		assertThat(parsed.criteria()).isNull();
		assertThat(parsed.errors()).extracting(FieldErrorItem::field)
				.containsExactlyInAnyOrder("reportMonth", "source", "status", "q", "page", "size");
	}

}
