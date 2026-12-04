package com.security.web.advisory;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.security.web.advisory.WorkbookRejectedException.Reason;

/**
 * 공지 XLSX의 시트 하나를 읽는다(SCR-03, sub01 §4.1 "물리 셀 좌표 기준 행 순회", "병합 셀은 실제 병합 범위에서만").
 * <ul>
 * <li>업로드 때와 같은 형식 검사·압축 폭탄 한도를 다시 적용한다(저장 파일도 신뢰하지 않음).</li>
 * <li>셀은 실제 열 번호로 읽는다. 빈 셀이 있어도 뒤 열이 당겨지지 않는다.</li>
 * <li>수식은 계산하지 않고 저장된 결과를 읽으며 수식 셀임을 표시한다. 저장된 결과가 없으면 값을 비우고 그 사실을 표시한다.</li>
 * <li>원래 값(숫자·날짜·참거짓·오류)과 수식 원문을 표시값과 함께 보존한다(원본 셀 보존, sub01 §4.1).</li>
 * <li>숨김 행·숨김 열은 읽되 표시한다(분류 단계에서 경고, D-066).</li>
 * <li>병합 범위 안의 셀은 왼쪽 위 셀 값으로 채우고 병합 값임을 표시한다. 범위 밖으로 값을 넓히지 않는다.</li>
 * <li>날짜 서식 숫자 셀은 날짜로도 읽는다(표시값은 그대로 보존).</li>
 * </ul>
 */
@Component
public class AdvisoryRowReader {

	private static final Logger log = LoggerFactory.getLogger(AdvisoryRowReader.class);
	/** 보존하는 수식 원문 상한(엑셀 수식 최대 길이). */
	static final int MAX_FORMULA_TEXT = 8192;

	/**
	 * @param file       저장된 업로드 파일
	 * @param sheetIndex 시트 순서(0부터)
	 * @param headerRow  헤더 행 번호(1부터)
	 * @throws WorkbookRejectedException 파일을 읽을 수 없거나 한도를 넘을 때
	 * @throws IllegalArgumentException  시트 순서가 범위를 벗어날 때(호출 측이 먼저 확인)
	 */
	public SheetData read(Path file, int sheetIndex, int headerRow) throws WorkbookRejectedException {
		PoiLimits.apply();
		AdvisoryWorkbookInspector.checkContainer(file);
		OPCPackage pkg;
		try {
			pkg = OPCPackage.open(file.toFile(), PackageAccess.READ);
		} catch (InvalidFormatException | NotOfficeXmlFileException | POIXMLException e) {
			throw new WorkbookRejectedException(Reason.NOT_XLSX, e);
		} catch (RuntimeException e) {
			throw new WorkbookRejectedException(Reason.UNREADABLE, e);
		}
		try {
			AdvisoryWorkbookInspector.checkWorkbookType(pkg);
			@SuppressWarnings("resource")
			XSSFWorkbook workbook = new XSSFWorkbook(pkg);
			if (sheetIndex < 0 || sheetIndex >= workbook.getNumberOfSheets()) {
				throw new IllegalArgumentException("sheet index out of range");
			}
			return readSheet(workbook.getSheetAt(sheetIndex), sheetIndex, headerRow);
		} catch (IOException | POIXMLException e) {
			log.info("Workbook could not be read: {}", e.getClass().getSimpleName());
			throw new WorkbookRejectedException(Reason.UNREADABLE, e);
		} catch (EncryptedDocumentException e) {
			throw new WorkbookRejectedException(Reason.ENCRYPTED, e);
		} finally {
			pkg.revert();
		}
	}

	static SheetData readSheet(Sheet sheet, int sheetIndex, int headerRow) throws WorkbookRejectedException {
		if (sheet.getPhysicalNumberOfRows() > AdvisoryWorkbookInspector.MAX_PHYSICAL_ROWS) {
			throw new WorkbookRejectedException(Reason.TOO_MANY_ROWS);
		}
		DataFormatter formatter = new DataFormatter(Locale.KOREA);
		formatter.setUseCachedValuesForFormulaCells(true);
		MergedIndex merged = MergedIndex.of(sheet);

		List<SheetData.Cell> headerCells = List.of();
		List<SheetData.Row> rows = new ArrayList<>();
		int columnCount = 0;
		int lastDataRow = headerRow;
		int dataRowCount = 0;
		int lastRowIndex = sheet.getLastRowNum();
		for (int rowIndex = headerRow - 1; rowIndex <= lastRowIndex; rowIndex++) {
			List<SheetData.Cell> cells = readRow(sheet, rowIndex, formatter, merged);
			if (cells.isEmpty()) {
				continue;
			}
			for (SheetData.Cell cell : cells) {
				columnCount = Math.max(columnCount, cell.column());
			}
			if (rowIndex == headerRow - 1) {
				// 저장된 결과 없는 수식(빈 표시값)은 헤더 값으로 쓰지 않는다.
				headerCells = cells.stream().filter(cell -> !cell.text().isEmpty()).toList();
				continue;
			}
			dataRowCount++;
			if (dataRowCount > AdvisoryWorkbookInspector.MAX_ROWS) {
				throw new WorkbookRejectedException(Reason.TOO_MANY_ROWS);
			}
			Row source = sheet.getRow(rowIndex);
			rows.add(new SheetData.Row(rowIndex + 1, cells, source != null && source.getZeroHeight()));
			lastDataRow = rowIndex + 1;
		}
		// 헤더와 마지막 값 있는 행 사이의 빈 행 수
		int emptyRows = Math.max(0, lastDataRow - headerRow - rows.size());
		return new SheetData(sheetIndex, sheet.getSheetName(), headerRow, headerCells, rows, emptyRows, columnCount,
				hiddenColumns(sheet, columnCount));
	}

	/** 값이 있는 열 범위(최대 100열) 안의 숨김 열 번호(1부터). */
	private static Set<Integer> hiddenColumns(Sheet sheet, int columnCount) {
		Set<Integer> hidden = new HashSet<>();
		for (int columnIndex = 0; columnIndex < Math.min(columnCount, AdvisoryWorkbookInspector.MAX_COLUMNS); columnIndex++) {
			try {
				if (sheet.isColumnHidden(columnIndex)) {
					hidden.add(columnIndex + 1);
				}
			} catch (RuntimeException e) {
				// 열 정보를 읽지 못하면 숨김이 아닌 것으로 본다(값은 그대로 읽는다).
			}
		}
		return hidden;
	}

	private static List<SheetData.Cell> readRow(Sheet sheet, int rowIndex, DataFormatter formatter, MergedIndex merged)
			throws WorkbookRejectedException {
		Row row = sheet.getRow(rowIndex);
		List<SheetData.Cell> cells = new ArrayList<>();
		// 100열 밖에 값이 있으면 거부한다(서식만 있는 셀은 무시). 열 순회는 100열까지만 한다.
		if (row != null && row.getLastCellNum() > AdvisoryWorkbookInspector.MAX_COLUMNS) {
			for (Cell cell : row) {
				if (cell.getColumnIndex() >= AdvisoryWorkbookInspector.MAX_COLUMNS
						&& !AdvisoryWorkbookInspector.cellText(cell, formatter).isEmpty()) {
					throw new WorkbookRejectedException(Reason.TOO_MANY_COLUMNS);
				}
			}
		}
		int maxColumn = row == null ? -1 : Math.min(row.getLastCellNum(), AdvisoryWorkbookInspector.MAX_COLUMNS) - 1;
		// 병합 범위가 행의 마지막 셀보다 오른쪽까지 걸칠 수 있다(병합 범위는 100열 안만 사용).
		maxColumn = Math.max(maxColumn, merged.lastColumnInRow(rowIndex));
		for (int columnIndex = 0; columnIndex <= maxColumn; columnIndex++) {
			Cell cell = row == null ? null : row.getCell(columnIndex);
			boolean fromMerge = false;
			CellRangeAddress region = merged.regionAt(rowIndex, columnIndex);
			if (region != null && (region.getFirstRow() != rowIndex || region.getFirstColumn() != columnIndex)) {
				Row topRow = sheet.getRow(region.getFirstRow());
				cell = topRow == null ? null : topRow.getCell(region.getFirstColumn());
				fromMerge = true;
			}
			SheetData.Cell value = toCell(cell, columnIndex + 1, formatter, fromMerge);
			if (value != null) {
				cells.add(value);
			}
		}
		return cells;
	}

	static SheetData.Cell toCell(Cell cell, int column, DataFormatter formatter, boolean merged) {
		if (cell == null || cell.getCellType() == CellType.BLANK) {
			return null;
		}
		boolean formula = cell.getCellType() == CellType.FORMULA;
		if (formula && !AdvisoryWorkbookInspector.hasCachedValue(cell)) {
			// 저장된 결과가 없는 수식: 값은 비우고 수식 원문만 보존한다(0으로 오인하지 않게).
			return new SheetData.Cell(column, "", "STRING", null, true, merged, null, formulaText(cell), false);
		}
		String text = AdvisoryWorkbookInspector.cellText(cell, formatter);
		if (text.isEmpty()) {
			return null;
		}
		CellType valueType = formula ? cachedType(cell) : cell.getCellType();
		LocalDate date = null;
		String type;
		switch (valueType) {
			case NUMERIC -> {
				if (isDateFormatted(cell)) {
					date = cell.getLocalDateTimeCellValue().toLocalDate();
					type = "DATE";
				} else {
					type = "NUMERIC";
				}
			}
			case BOOLEAN -> type = "BOOLEAN";
			case ERROR -> type = "ERROR";
			default -> type = "STRING";
		}
		// 표시값은 원문 그대로 보존하고 앞뒤 공백만 원문에서 유지한다(분류 단계에서 정리).
		String original = formatter.formatCellValue(cell);
		String display = original == null ? text : original;
		String raw = rawValue(cell, type);
		return new SheetData.Cell(column, display, type, date, formula, merged,
				raw == null || raw.equals(display) ? null : raw, formula ? formulaText(cell) : null, true);
	}

	/** 표시 서식을 적용하기 전 값. 문자열 셀은 표시값과 같으므로 null. */
	private static String rawValue(Cell cell, String type) {
		try {
			return switch (type) {
				case "NUMERIC" -> NumberToTextConverter.toText(cell.getNumericCellValue());
				case "DATE" -> cell.getLocalDateTimeCellValue().toString();
				case "BOOLEAN" -> String.valueOf(cell.getBooleanCellValue());
				case "ERROR" -> FormulaError.forInt(cell.getErrorCellValue()).getString();
				default -> null;
			};
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String formulaText(Cell cell) {
		try {
			String formula = cell.getCellFormula();
			if (formula == null || formula.isEmpty()) {
				return null;
			}
			return formula.length() <= MAX_FORMULA_TEXT ? formula : formula.substring(0, MAX_FORMULA_TEXT);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static CellType cachedType(Cell cell) {
		try {
			return cell.getCachedFormulaResultType();
		} catch (RuntimeException e) {
			return CellType.STRING;
		}
	}

	private static boolean isDateFormatted(Cell cell) {
		try {
			return DateUtil.isCellDateFormatted(cell);
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** 병합 범위 색인. 셀 수가 지나치게 큰 범위(시트 전체 등)와 100열 밖 범위는 값 채우기에 쓰지 않는다. */
	private record MergedIndex(Map<Long, CellRangeAddress> byCell, Map<Integer, Integer> lastColumnByRow) {

		private static final long MAX_REGION_CELLS = 10_000;

		static MergedIndex of(Sheet sheet) {
			Map<Long, CellRangeAddress> byCell = new HashMap<>();
			Map<Integer, Integer> lastColumnByRow = new HashMap<>();
			for (CellRangeAddress region : sheet.getMergedRegions()) {
				long size = (long) (region.getLastRow() - region.getFirstRow() + 1)
						* (region.getLastColumn() - region.getFirstColumn() + 1);
				if (size > MAX_REGION_CELLS || region.getLastColumn() >= AdvisoryWorkbookInspector.MAX_COLUMNS) {
					continue;
				}
				for (int r = region.getFirstRow(); r <= region.getLastRow(); r++) {
					lastColumnByRow.merge(r, region.getLastColumn(), Math::max);
					for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
						byCell.put(key(r, c), region);
					}
				}
			}
			return new MergedIndex(byCell, lastColumnByRow);
		}

		CellRangeAddress regionAt(int row, int column) {
			return byCell.get(key(row, column));
		}

		int lastColumnInRow(int row) {
			return lastColumnByRow.getOrDefault(row, -1);
		}

		private static long key(int row, int column) {
			return ((long) row << 16) | column;
		}
	}

}
