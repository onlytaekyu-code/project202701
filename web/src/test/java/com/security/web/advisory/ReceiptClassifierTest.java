package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.security.web.advisory.AdvisoryMappingModels.PreviewCounts;
import com.security.web.advisory.ReceiptClassifier.ClassifiedRow;

/**
 * 수신 행 분류(SCR-03 업무 규칙, TC-01·TC-02·TC-05). 가상 데이터만 쓴다.
 * 매핑: 1열 출처, 2열 제목, 3열 내용, 4열 등록일.
 */
class ReceiptClassifierTest {

	private static final FieldMapping MAPPING = new FieldMapping(0, 1, Map.of(
			AdvisoryField.SOURCE, 1, AdvisoryField.TITLE, 2, AdvisoryField.CONTENT, 3, AdvisoryField.REGISTERED_AT, 4));
	private static final List<SheetData.Cell> HEADER = List.of(cell(1, "출처"), cell(2, "제목"), cell(3, "내용"),
			cell(4, "등록일"));

	@Test
	void titleAndContentIsReceived() {
		ClassifiedRow row = classify(row(5, cell(1, "가상기관"), cell(2, " 가상 공지 "), cell(3, "본문\n둘째 줄"),
				cell(4, "2026-05-01")));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.RECEIVED);
		assertThat(row.exclusionReason()).isNull();
		assertThat(row.warnings()).isEmpty();
		assertThat(row.value(AdvisoryField.TITLE)).as("앞뒤 공백만 정리").isEqualTo("가상 공지");
		assertThat(row.value(AdvisoryField.CONTENT)).as("줄바꿈 보존").isEqualTo("본문\n둘째 줄");
		assertThat(row.date(AdvisoryField.REGISTERED_AT)).isEqualTo(LocalDate.of(2026, 5, 1));
	}

	@Test
	void missingTitleOrContentIsCandidate() {
		ClassifiedRow noContent = classify(row(6, cell(1, "가상기관"), cell(2, "제목만")));
		ClassifiedRow noTitle = classify(row(7, cell(1, "가상기관"), cell(3, "본문만")));

		assertThat(noContent.status()).isEqualTo(ReceiptClassifier.CANDIDATE);
		assertThat(noContent.warnings()).contains("CONTENT_MISSING");
		assertThat(noTitle.status()).isEqualTo(ReceiptClassifier.CANDIDATE);
		assertThat(noTitle.warnings()).contains("TITLE_MISSING");
	}

	@Test
	void noTitleAndContentIsExcludedButKeepsCells() {
		ClassifiedRow row = classify(row(8, cell(1, "가상기관"), cell(5, "메모")));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.EXCLUDED);
		assertThat(row.exclusionReason()).isEqualTo(ReceiptClassifier.NO_TITLE_CONTENT);
		assertThat(row.rawCells()).extracting(ReceiptClassifier.RawCell::c).containsExactly(1, 5);
	}

	@Test
	void repeatedHeaderIsExcluded() {
		ClassifiedRow row = classify(row(40, cell(1, "출처"), cell(2, " 제 목 "), cell(3, "내용"), cell(4, "등록일")));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.EXCLUDED);
		assertThat(row.exclusionReason()).isEqualTo(ReceiptClassifier.REPEATED_HEADER);
	}

	@Test
	void singleCellEqualToHeaderIsNotRepeatedHeader() {
		ClassifiedRow row = classify(row(9, cell(1, "출처"), cell(2, "가상 공지"), cell(3, "본문")));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.RECEIVED);
	}

	@Test
	void warnsSourceMissingUnparsedDateFormulaAndMerge() {
		ClassifiedRow row = classify(row(10,
				new SheetData.Cell(2, "가상 공지", "STRING", null, true, false),
				new SheetData.Cell(3, "본문", "STRING", null, false, true),
				cell(4, "5월 초")));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.RECEIVED);
		assertThat(row.warnings()).containsExactlyInAnyOrder("SOURCE_MISSING", "REGISTERED_AT_UNPARSED",
				"FORMULA_IN_CORE_FIELD", "MERGED_VALUE");
		assertThat(row.value(AdvisoryField.REGISTERED_AT)).as("해석 실패해도 원문 보존").isEqualTo("5월 초");
		assertThat(row.date(AdvisoryField.REGISTERED_AT)).isNull();
	}

	@Test
	void unmappedColumnsAreKeptInRawCells() {
		ClassifiedRow row = classify(row(11, cell(2, "가상 공지"), cell(3, "본문"), cell(7, "알 수 없는 열 값")));

		assertThat(row.rawCells()).extracting(ReceiptClassifier.RawCell::v).contains("알 수 없는 열 값");
	}

	@Test
	void sameContentRowsAreKeptSeparately() {
		ClassifiedRow first = classify(row(12, cell(1, "가상기관"), cell(2, "같은 제목"), cell(3, "같은 본문")));
		ClassifiedRow second = classify(row(13, cell(1, "가상기관"), cell(2, "같은 제목"), cell(3, "같은 본문")));

		assertThat(first.status()).isEqualTo(ReceiptClassifier.RECEIVED);
		assertThat(second.status()).isEqualTo(ReceiptClassifier.RECEIVED);
		assertThat(first.rowNumber()).isNotEqualTo(second.rowNumber());
	}

	@Test
	void countsSummarizeStatusesAndWarnings() {
		List<ClassifiedRow> rows = new ArrayList<>();
		rows.add(classify(row(2, cell(1, "가"), cell(2, "제목"), cell(3, "본문"))));
		rows.add(classify(row(3, cell(2, "제목만"))));
		rows.add(classify(row(4, cell(1, "출처"), cell(2, "제목"), cell(3, "내용"), cell(4, "등록일"))));
		rows.add(classify(row(5, cell(5, "메모"))));

		PreviewCounts counts = AdvisoryMappingService.count(rows, 3, MAPPING);

		assertThat(counts.dataRows()).isEqualTo(4);
		assertThat(counts.received()).isEqualTo(1);
		assertThat(counts.candidate()).isEqualTo(1);
		assertThat(counts.excluded()).isEqualTo(2);
		assertThat(counts.repeatedHeader()).isEqualTo(1);
		assertThat(counts.noTitleContent()).isEqualTo(1);
		assertThat(counts.emptyRows()).isEqualTo(3);
		assertThat(counts.withWarnings()).isEqualTo(1);
		assertThat(counts.warningCounts()).containsEntry("CONTENT_MISSING", 1).containsEntry("SOURCE_MISSING", 1);
		assertThat(counts.sourceMapped()).isTrue();
	}

	@Test
	void previewTextIsTruncatedToOneLine() {
		assertThat(AdvisoryMappingService.truncate("가\n나   다", 10)).isEqualTo("가 나 다");
		assertThat(AdvisoryMappingService.truncate("가".repeat(130), 120)).hasSize(121).endsWith("…");
		assertThat(AdvisoryMappingService.truncate(null, 10)).isNull();
	}

	@Test
	void formulaWithoutCachedValueInMappedColumnIsWarnedAndTreatedAsEmpty() {
		SheetData.Cell noCache = new SheetData.Cell(2, "", "STRING", null, true, false, null, "A1&B1", false);
		ClassifiedRow row = classify(row(5, cell(1, "가상기관"), noCache, cell(3, "본문")));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.CANDIDATE);
		assertThat(row.value(AdvisoryField.TITLE)).isNull();
		assertThat(row.warnings()).contains("TITLE_MISSING", "FORMULA_NO_CACHED_VALUE");
		ReceiptClassifier.RawCell raw = row.rawCells().get(1);
		assertThat(raw.x()).isEqualTo("A1&B1");
		assertThat(raw.k()).isFalse();
	}

	@Test
	void rawCellsKeepOriginalValueAndOmitEmptyExtras() throws Exception {
		SheetData.Cell number = new SheetData.Cell(5, "1,235", "NUMERIC", null, false, false, "1234.5", null, true);
		ClassifiedRow row = classify(row(5, cell(2, "가상 공지"), cell(3, "본문"), number));

		ReceiptClassifier.RawCell plain = row.rawCells().get(0);
		ReceiptClassifier.RawCell numeric = row.rawCells().get(2);
		assertThat(numeric.r()).isEqualTo("1234.5");
		String json = tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(List.of(plain, numeric));
		assertThat(json).doesNotContain("\"x\"").doesNotContain("\"k\"").contains("\"r\":\"1234.5\"");
	}

	@Test
	void hiddenRowAndMappedHiddenColumnAreWarnedButKept() {
		SheetData.Row hiddenRow = new SheetData.Row(6, List.of(cell(1, "가상기관"), cell(2, "가상 공지"), cell(3, "본문"),
				cell(9, "숨김 메모")), true);

		ClassifiedRow row = ReceiptClassifier.classify(hiddenRow, MAPPING, HEADER, java.util.Set.of(3, 9));

		assertThat(row.status()).isEqualTo(ReceiptClassifier.RECEIVED);
		assertThat(row.warnings()).contains("HIDDEN_ROW", "HIDDEN_COLUMN");
		assertThat(row.rawCells()).filteredOn(raw -> Boolean.TRUE.equals(raw.h()))
				.extracting(ReceiptClassifier.RawCell::c).containsExactly(3, 9);
	}

	@Test
	void unmappedHiddenColumnIsNotWarned() {
		ClassifiedRow row = ReceiptClassifier.classify(row(6, cell(2, "가상 공지"), cell(3, "본문"), cell(9, "숨김 메모")),
				MAPPING, HEADER, java.util.Set.of(9));

		assertThat(row.warnings()).doesNotContain("HIDDEN_COLUMN", "HIDDEN_ROW");
		assertThat(row.rawCells().get(2).h()).isTrue();
	}

	private static ClassifiedRow classify(SheetData.Row row) {
		return ReceiptClassifier.classify(row, MAPPING, HEADER);
	}

	private static SheetData.Row row(int rowNumber, SheetData.Cell... cells) {
		return new SheetData.Row(rowNumber, List.of(cells));
	}

	private static SheetData.Cell cell(int column, String text) {
		return new SheetData.Cell(column, text, "STRING", null, false, false);
	}

}
