package com.security.web.advisory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.util.CellReference;

import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.AdvisoryMappingModels.HeaderWarning;

/**
 * 검증된 필드 매핑: 시트·헤더 행과 표준 필드별 열 번호(SCR-03).
 *
 * @param sheetIndex 시트 순서(0부터)
 * @param headerRow  헤더 행 번호(1부터)
 * @param columns    표준 필드 -> 열 번호(1부터). 열 하나는 필드 하나에만 쓴다
 */
public record FieldMapping(int sheetIndex, int headerRow, Map<AdvisoryField, Integer> columns) {

	static final int MAX_HEADER_ROW = 30;

	public FieldMapping {
		EnumMap<AdvisoryField, Integer> copy = new EnumMap<>(AdvisoryField.class);
		copy.putAll(columns);
		columns = copy;
	}

	public Integer column(AdvisoryField field) {
		return columns.get(field);
	}

	/** 저장용 JSON 맵: 표준 필드 이름 -> 열 번호(필드 순서). */
	public Map<String, Integer> toKeyMap() {
		Map<String, Integer> map = new LinkedHashMap<>();
		for (Map.Entry<AdvisoryField, Integer> entry : columns.entrySet()) {
			map.put(entry.getKey().key(), entry.getValue());
		}
		return map;
	}

	/**
	 * 요청 값을 검증한다(sub01 SCR-03 "유효 매핑 없는 확정 불가", "중복 열 검토").
	 * 시트 범위·헤더 행 값 존재는 시트를 읽은 뒤 서비스가 따로 확인한다.
	 *
	 * @param fieldMap    표준 필드 이름 -> 열 번호
	 * @param columnCount 시트의 마지막 열 번호
	 * @param errors      오류를 추가할 목록
	 * @return 오류가 없으면 매핑, 있으면 null
	 */
	static FieldMapping validate(int sheetIndex, int headerRow, Map<String, Integer> fieldMap, int columnCount,
			List<FieldErrorItem> errors) {
		int before = errors.size();
		if (headerRow < 1 || headerRow > MAX_HEADER_ROW) {
			errors.add(new FieldErrorItem("headerRow", "OUT_OF_RANGE", "헤더 행은 1~30 사이로 지정해 주세요."));
		}
		EnumMap<AdvisoryField, Integer> columns = new EnumMap<>(AdvisoryField.class);
		Map<Integer, AdvisoryField> usedColumns = new LinkedHashMap<>();
		if (fieldMap != null) {
			for (Map.Entry<String, Integer> entry : fieldMap.entrySet()) {
				AdvisoryField field = byKey(entry.getKey());
				Integer column = entry.getValue();
				if (field == null) {
					errors.add(new FieldErrorItem("fieldMap", "UNKNOWN_FIELD", "알 수 없는 표준 필드가 있습니다."));
					continue;
				}
				if (column == null) {
					continue;
				}
				if (column < 1 || column > Math.max(columnCount, 1)) {
					errors.add(new FieldErrorItem("fieldMap." + field.key(), "COLUMN_OUT_OF_RANGE",
							field.label() + ": 시트에 없는 열입니다."));
					continue;
				}
				AdvisoryField other = usedColumns.putIfAbsent(column, field);
				if (other != null) {
					errors.add(new FieldErrorItem("fieldMap." + field.key(), "DUPLICATE_COLUMN",
							field.label() + ": " + other.label() + "와(과) 같은 열을 쓸 수 없습니다."));
					continue;
				}
				columns.put(field, column);
			}
		}
		for (AdvisoryField required : List.of(AdvisoryField.TITLE, AdvisoryField.CONTENT)) {
			if (!columns.containsKey(required)) {
				errors.add(new FieldErrorItem("fieldMap." + required.key(), "REQUIRED_FIELD",
						required.label() + " 열을 지정해 주세요."));
			}
		}
		return errors.size() == before ? new FieldMapping(sheetIndex, headerRow, columns) : null;
	}

	private static AdvisoryField byKey(String key) {
		for (AdvisoryField field : AdvisoryField.values()) {
			if (field.key().equals(key)) {
				return field;
			}
		}
		return null;
	}

	/**
	 * 별칭 일치 제안과 헤더 검토 경고(SCR-03 "중복 열 검토", D-065).
	 *
	 * @param suggested 표준 필드 이름 -> 열 번호. 별칭에 맞는 열이 정확히 하나인 필드만 제안한다
	 * @param warnings  같은 이름의 헤더(DUPLICATE_HEADER), 별칭에 맞는 열이 여럿인 필드(AMBIGUOUS_FIELD)
	 */
	record AliasSuggestion(Map<String, Integer> suggested, List<HeaderWarning> warnings) {
	}

	/**
	 * 헤더 셀로 매핑을 제안한다. 첫 열을 조용히 고르지 않고, 후보가 여럿이면 제안하지 않고 경고한다.
	 *
	 * @param headerCells 헤더 행의 값 있는 셀
	 */
	static AliasSuggestion suggestByAlias(List<SheetData.Cell> headerCells) {
		List<SheetData.Cell> sorted = headerCells.stream()
				.filter(cell -> !cell.text().isBlank())
				.sorted(Comparator.comparingInt(SheetData.Cell::column))
				.toList();
		Map<String, List<SheetData.Cell>> byText = new LinkedHashMap<>();
		Map<AdvisoryField, List<Integer>> byField = new EnumMap<>(AdvisoryField.class);
		for (SheetData.Cell cell : sorted) {
			String key = HeaderText.matchKey(cell.text());
			if (!key.isEmpty()) {
				byText.computeIfAbsent(key, k -> new ArrayList<>()).add(cell);
			}
			AdvisoryField field = AdvisoryField.fromHeader(cell.text());
			if (field != null) {
				byField.computeIfAbsent(field, k -> new ArrayList<>()).add(cell.column());
			}
		}
		List<HeaderWarning> warnings = new ArrayList<>();
		for (List<SheetData.Cell> cells : byText.values()) {
			if (cells.size() > 1) {
				List<String> letters = cells.stream().map(cell -> letter(cell.column())).toList();
				warnings.add(new HeaderWarning("DUPLICATE_HEADER", null, letters,
						"같은 이름의 헤더 '" + HeaderText.display(cells.get(0).text()) + "'가 여러 열("
								+ String.join(", ", letters) + ")에 있습니다. 사용할 열을 확인해 주세요."));
			}
		}
		Map<String, Integer> suggested = new LinkedHashMap<>();
		for (Map.Entry<AdvisoryField, List<Integer>> entry : byField.entrySet()) {
			List<Integer> columns = entry.getValue();
			if (columns.size() == 1) {
				suggested.put(entry.getKey().key(), columns.get(0));
				continue;
			}
			List<String> letters = columns.stream().map(FieldMapping::letter).toList();
			warnings.add(new HeaderWarning("AMBIGUOUS_FIELD", entry.getKey().key(), letters,
					entry.getKey().label() + "에 맞는 열이 여럿(" + String.join(", ", letters)
							+ ")이라 자동으로 고르지 않았습니다. 직접 지정해 주세요."));
		}
		return new AliasSuggestion(suggested, List.copyOf(warnings));
	}

	private static String letter(int column) {
		return CellReference.convertNumToColString(column - 1);
	}

	/**
	 * 헤더 지문: 1열부터 마지막 값 있는 헤더 열까지 정규화한 헤더 값(빈 열 포함)을 순서대로 이은 SHA-256.
	 * 같은 양식이면 같은 값이 된다(공백·대소문자·전각 차이 무시).
	 */
	static String headerFingerprint(List<SheetData.Cell> headerCells) {
		int last = 0;
		for (SheetData.Cell cell : headerCells) {
			last = Math.max(last, cell.column());
		}
		List<String> keys = new ArrayList<>(last);
		for (int column = 1; column <= last; column++) {
			keys.add("");
		}
		for (SheetData.Cell cell : headerCells) {
			keys.set(cell.column() - 1, HeaderText.matchKey(cell.text()));
		}
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(String.join("\u001f", keys).getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 not available", e);
		}
	}

}
