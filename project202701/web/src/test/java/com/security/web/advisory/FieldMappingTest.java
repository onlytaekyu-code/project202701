package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;

/**
 * 필드 매핑 검증과 헤더 지문(SCR-03, TC-02).
 */
class FieldMappingTest {

	@Test
	void acceptsValidMapping() {
		List<FieldErrorItem> errors = new ArrayList<>();

		FieldMapping mapping = FieldMapping.validate(0, 3, Map.of("source", 2, "title", 3, "content", 4), 7, errors);

		assertThat(errors).isEmpty();
		assertThat(mapping.column(AdvisoryField.TITLE)).isEqualTo(3);
		assertThat(mapping.toKeyMap()).containsExactly(Map.entry("source", 2), Map.entry("title", 3),
				Map.entry("content", 4));
	}

	@Test
	void requiresTitleAndContent() {
		List<FieldErrorItem> errors = new ArrayList<>();

		FieldMapping mapping = FieldMapping.validate(0, 1, Map.of("source", 1), 5, errors);

		assertThat(mapping).isNull();
		assertThat(errors).extracting(FieldErrorItem::field).containsExactlyInAnyOrder("fieldMap.title", "fieldMap.content");
		assertThat(errors).extracting(FieldErrorItem::code).containsOnly("REQUIRED_FIELD");
	}

	@Test
	void rejectsSameColumnForTwoFields() {
		List<FieldErrorItem> errors = new ArrayList<>();
		Map<String, Integer> fieldMap = new LinkedHashMap<>();
		fieldMap.put("title", 2);
		fieldMap.put("content", 2);

		assertThat(FieldMapping.validate(0, 1, fieldMap, 5, errors)).isNull();
		assertThat(errors).extracting(FieldErrorItem::code).contains("DUPLICATE_COLUMN");
	}

	@Test
	void rejectsUnknownFieldAndOutOfRangeColumn() {
		List<FieldErrorItem> errors = new ArrayList<>();
		Map<String, Integer> fieldMap = new LinkedHashMap<>();
		fieldMap.put("title", 1);
		fieldMap.put("content", 9);
		fieldMap.put("cvss", 2);

		assertThat(FieldMapping.validate(0, 1, fieldMap, 5, errors)).isNull();
		assertThat(errors).extracting(FieldErrorItem::code).contains("COLUMN_OUT_OF_RANGE", "UNKNOWN_FIELD");
	}

	@Test
	void rejectsHeaderRowOutOfRange() {
		List<FieldErrorItem> errors = new ArrayList<>();

		assertThat(FieldMapping.validate(0, 31, Map.of("title", 1, "content", 2), 5, errors)).isNull();
		assertThat(errors).extracting(FieldErrorItem::field).containsExactly("headerRow");
	}

	@Test
	void fingerprintIgnoresSpacingCaseAndWidthButNotOrder() {
		List<SheetData.Cell> a = List.of(cell(1, "출처"), cell(2, "제목"), cell(4, "Content"));
		List<SheetData.Cell> sameAfterNormalize = List.of(cell(1, " 출 처 "), cell(2, "제목"), cell(4, "ＣＯＮＴＥＮＴ"));
		List<SheetData.Cell> shifted = List.of(cell(1, "출처"), cell(3, "제목"), cell(4, "Content"));
		List<SheetData.Cell> reordered = List.of(cell(1, "제목"), cell(2, "출처"), cell(4, "Content"));

		String fingerprint = FieldMapping.headerFingerprint(a);

		assertThat(fingerprint).matches("^[0-9a-f]{64}$");
		assertThat(FieldMapping.headerFingerprint(sameAfterNormalize)).isEqualTo(fingerprint);
		assertThat(FieldMapping.headerFingerprint(shifted)).isNotEqualTo(fingerprint);
		assertThat(FieldMapping.headerFingerprint(reordered)).isNotEqualTo(fingerprint);
	}

	private static SheetData.Cell cell(int column, String text) {
		return new SheetData.Cell(column, text, "STRING", null, false, false);
	}

}
