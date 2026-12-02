package com.security.web.advisory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 원본 행을 수신 행 후보로 분류한다(SCR-03 업무 규칙, sub01 §4.1). 상태 없는 판단이며 단위 테스트로 확인한다.
 * <ul>
 * <li>제목과 내용이 모두 있으면 RECEIVED(정상).</li>
 * <li>둘 중 하나만 있으면 CANDIDATE(후보, 승인 제한). 수신 행으로 보존한다.</li>
 * <li>둘 다 없으면 EXCLUDED(NO_TITLE_CONTENT). 반복된 헤더 행은 EXCLUDED(REPEATED_HEADER). 사유와 원본 셀은 보존한다.</li>
 * <li>완전히 빈 행은 수신 행을 만들지 않고 건수만 센다({@link SheetData#emptyRows()}).</li>
 * <li>경고: 출처 없음, 날짜 해석 실패(원문 보존), 출처·제목·내용 셀이 수식, 병합 범위 값 사용.</li>
 * </ul>
 * 값은 셀 원문을 앞뒤 공백만 정리해 쓴다. 같은 제목·본문이어도 행마다 따로 보존한다(중복 판단은 DEV-02).
 */
final class ReceiptClassifier {

	static final String RECEIVED = "RECEIVED";
	static final String CANDIDATE = "CANDIDATE";
	static final String EXCLUDED = "EXCLUDED";
	static final String REPEATED_HEADER = "REPEATED_HEADER";
	static final String NO_TITLE_CONTENT = "NO_TITLE_CONTENT";

	private ReceiptClassifier() {
	}

	/**
	 * 분류 결과.
	 *
	 * @param rowNumber       엑셀 행 번호
	 * @param status          RECEIVED, CANDIDATE, EXCLUDED
	 * @param exclusionReason EXCLUDED일 때 사유
	 * @param warnings        경고 코드
	 * @param values          표준 필드 값(앞뒤 공백 정리, 빈 값 제외)
	 * @param dates           날짜 필드 해석 결과(해석 못 하면 없음)
	 * @param rawCells        값 있는 셀 전체(매핑하지 않은 열 포함)
	 */
	record ClassifiedRow(int rowNumber, String status, String exclusionReason, List<String> warnings,
			Map<AdvisoryField, String> values, Map<AdvisoryField, LocalDate> dates, List<RawCell> rawCells) {

		String value(AdvisoryField field) {
			return values.get(field);
		}

		LocalDate date(AdvisoryField field) {
			return dates.get(field);
		}
	}

	/**
	 * 원본 셀 보존 형식(advisory_receipt.raw_cells).
	 *
	 * @param c 열 번호
	 * @param v 표시값(원문)
	 * @param t 셀 유형
	 * @param f 수식 셀
	 * @param m 병합 범위 값
	 */
	record RawCell(int c, String v, String t, boolean f, boolean m) {
	}

	private static final List<AdvisoryField> DATE_FIELDS = List.of(AdvisoryField.REGISTERED_AT,
			AdvisoryField.ACTION_DUE_DATE, AdvisoryField.COMPLETED_AT);
	private static final List<AdvisoryField> CORE_FIELDS = List.of(AdvisoryField.SOURCE, AdvisoryField.TITLE,
			AdvisoryField.CONTENT);

	/**
	 * @param row         값이 하나 이상 있는 행
	 * @param mapping     검증된 매핑
	 * @param headerCells 헤더 행 셀(반복 헤더 판단용)
	 */
	static ClassifiedRow classify(SheetData.Row row, FieldMapping mapping, List<SheetData.Cell> headerCells) {
		Map<AdvisoryField, String> values = new EnumMap<>(AdvisoryField.class);
		Map<AdvisoryField, LocalDate> dates = new EnumMap<>(AdvisoryField.class);
		List<String> warnings = new ArrayList<>();
		boolean mergedUsed = false;
		boolean formulaInCore = false;
		for (Map.Entry<AdvisoryField, Integer> entry : mapping.columns().entrySet()) {
			SheetData.Cell cell = row.cell(entry.getValue());
			if (cell == null) {
				continue;
			}
			String value = cell.text().strip();
			if (value.isEmpty()) {
				continue;
			}
			values.put(entry.getKey(), value);
			mergedUsed |= cell.merged();
			formulaInCore |= cell.formula() && CORE_FIELDS.contains(entry.getKey());
			if (DATE_FIELDS.contains(entry.getKey())) {
				LocalDate date = DateValues.parse(cell);
				if (date != null) {
					dates.put(entry.getKey(), date);
				} else {
					warnings.add(entry.getKey().name() + "_UNPARSED");
				}
			}
		}
		List<RawCell> rawCells = row.cells().stream()
				.map(cell -> new RawCell(cell.column(), cell.text(), cell.type(), cell.formula(), cell.merged()))
				.toList();

		if (isRepeatedHeader(row, mapping, headerCells)) {
			return new ClassifiedRow(row.rowNumber(), EXCLUDED, REPEATED_HEADER, List.of(), values, dates, rawCells);
		}
		boolean hasTitle = values.containsKey(AdvisoryField.TITLE);
		boolean hasContent = values.containsKey(AdvisoryField.CONTENT);
		if (!hasTitle && !hasContent) {
			return new ClassifiedRow(row.rowNumber(), EXCLUDED, NO_TITLE_CONTENT, List.copyOf(warnings), values, dates,
					rawCells);
		}
		if (!hasTitle) {
			warnings.add("TITLE_MISSING");
		}
		if (!hasContent) {
			warnings.add("CONTENT_MISSING");
		}
		if (mapping.column(AdvisoryField.SOURCE) != null && !values.containsKey(AdvisoryField.SOURCE)) {
			warnings.add("SOURCE_MISSING");
		}
		if (formulaInCore) {
			warnings.add("FORMULA_IN_CORE_FIELD");
		}
		if (mergedUsed) {
			warnings.add("MERGED_VALUE");
		}
		String status = hasTitle && hasContent ? RECEIVED : CANDIDATE;
		return new ClassifiedRow(row.rowNumber(), status, null, List.copyOf(warnings), values, dates, rawCells);
	}

	/**
	 * 반복 헤더: 매핑한 열 중 헤더 값이 있는 열에서, 같은 정규화 값이 절반 이상(최소 2칸) 나오면 헤더가 다시 나온 행으로 본다.
	 */
	static boolean isRepeatedHeader(SheetData.Row row, FieldMapping mapping, List<SheetData.Cell> headerCells) {
		Map<Integer, String> headerKeys = new HashMap<>();
		for (SheetData.Cell cell : headerCells) {
			String key = HeaderText.matchKey(cell.text());
			if (!key.isEmpty()) {
				headerKeys.put(cell.column(), key);
			}
		}
		int compared = 0;
		int same = 0;
		for (Integer column : mapping.columns().values()) {
			String headerKey = headerKeys.get(column);
			if (headerKey == null) {
				continue;
			}
			compared++;
			SheetData.Cell cell = row.cell(column);
			if (cell != null && headerKey.equals(HeaderText.matchKey(cell.text()))) {
				same++;
			}
		}
		return same >= 2 && same * 2 >= compared;
	}

}
