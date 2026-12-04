package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.security.web.advisory.WorkbookRejectedException.Reason;

/**
 * 시트 읽기(sub01 §4.1: 물리 셀 좌표, 병합 범위, 수식 저장값). 테스트 안에서 가상 파일을 만든다.
 */
class AdvisoryRowReaderTest {

	private final AdvisoryRowReader reader = new AdvisoryRowReader();

	@TempDir
	Path tempDir;

	@Test
	void readsHeaderAndRowsByPhysicalPosition() throws Exception {
		Path file = write(workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "가상 목록");
			set(sheet, 2, 0, "출처");
			set(sheet, 2, 1, "제목");
			set(sheet, 2, 2, "내용");
			set(sheet, 3, 0, "가상기관");
			set(sheet, 3, 2, "제목 칸이 빈 행");
			set(sheet, 6, 0, "가상기관");
			set(sheet, 6, 1, "가상 공지");
			set(sheet, 6, 2, "본문");
		});

		SheetData data = reader.read(file, 0, 3);

		assertThat(data.sheetName()).isEqualTo("공지");
		assertThat(data.headerCells()).extracting(SheetData.Cell::text).containsExactly("출처", "제목", "내용");
		assertThat(data.rows()).extracting(SheetData.Row::rowNumber).containsExactly(4, 7);
		assertThat(data.rows().get(0).cell(2)).as("빈 셀 때문에 열이 당겨지지 않음").isNull();
		assertThat(data.rows().get(0).cell(3).text()).isEqualTo("제목 칸이 빈 행");
		assertThat(data.emptyRows()).as("5·6행").isEqualTo(2);
		assertThat(data.columnCount()).isEqualTo(3);
	}

	@Test
	void fillsMergedValuesOnlyInsideRegion() throws Exception {
		Path file = write(workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "출처");
			set(sheet, 0, 1, "제목");
			set(sheet, 1, 0, "가상기관");
			set(sheet, 1, 1, "공지 1");
			set(sheet, 2, 1, "공지 2");
			set(sheet, 3, 1, "공지 3");
			sheet.addMergedRegion(new CellRangeAddress(1, 2, 0, 0));
		});

		SheetData data = reader.read(file, 0, 1);

		assertThat(data.rows().get(0).cell(1).merged()).isFalse();
		assertThat(data.rows().get(1).cell(1).text()).isEqualTo("가상기관");
		assertThat(data.rows().get(1).cell(1).merged()).isTrue();
		assertThat(data.rows().get(2).cell(1)).as("병합 범위 밖은 채우지 않음").isNull();
	}

	@Test
	void readsDateCellsAndMarksFormulas() throws Exception {
		Path file = write(workbook -> {
			CreationHelper helper = workbook.getCreationHelper();
			CellStyle dateStyle = workbook.createCellStyle();
			dateStyle.setDataFormat(helper.createDataFormat().getFormat("yyyy-mm-dd"));
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "등록일");
			set(sheet, 0, 1, "제목");
			Row row = sheet.createRow(1);
			row.createCell(0).setCellValue(LocalDate.of(2026, 5, 1));
			row.getCell(0).setCellStyle(dateStyle);
			row.createCell(1).setCellFormula("\"가상\"&\"공지\"");
		});

		SheetData.Row row = reader.read(file, 0, 1).rows().get(0);

		assertThat(row.cell(1).type()).isEqualTo("DATE");
		assertThat(row.cell(1).date()).isEqualTo(LocalDate.of(2026, 5, 1));
		assertThat(row.cell(2) == null || row.cell(2).formula()).as("수식 셀은 표시").isTrue();
	}

	@Test
	void headerRowWithoutValuesGivesEmptyHeader() throws Exception {
		Path file = write(workbook -> set(workbook.createSheet("공지"), 4, 0, "값"));

		SheetData data = reader.read(file, 0, 2);

		assertThat(data.headerCells()).isEmpty();
	}

	@Test
	void rejectsNonXlsxFile() throws Exception {
		Path file = tempDir.resolve("fake.xlsx");
		Files.writeString(file, "not a workbook");

		assertThatThrownBy(() -> reader.read(file, 0, 1))
				.isInstanceOf(WorkbookRejectedException.class)
				.extracting(e -> ((WorkbookRejectedException) e).reason())
				.isEqualTo(Reason.NOT_XLSX);
	}

	@Test
	void rejectsSheetIndexOutOfRange() throws Exception {
		Path file = write(workbook -> set(workbook.createSheet("공지"), 0, 0, "값"));

		assertThatThrownBy(() -> reader.read(file, 3, 1)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void formulaWithoutStoredResultIsEmptyAndKeepsFormulaText() throws Exception {
		Path file = write(workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "제목");
			set(sheet, 0, 1, "내용");
			set(sheet, 0, 2, "건수");
			Row row = sheet.createRow(1);
			row.createCell(0).setCellValue("가상 공지");
			row.createCell(1).setCellValue("본문");
			row.createCell(2).setCellFormula("1+1");
		});

		SheetData.Cell cell = reader.read(file, 0, 1).rows().get(0).cell(3);

		assertThat(cell.formula()).isTrue();
		assertThat(cell.cached()).isFalse();
		assertThat(cell.text()).as("저장된 결과가 없으면 0으로 읽지 않는다").isEmpty();
		assertThat(cell.formulaText()).isEqualTo("1+1");
	}

	@Test
	void formulaWithStoredResultKeepsValueAndFormulaText() throws Exception {
		Path file = write(workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "제목");
			set(sheet, 0, 1, "건수");
			Row row = sheet.createRow(1);
			row.createCell(0).setCellValue("가상 공지");
			row.createCell(1).setCellFormula("1+1");
			workbook.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(row.getCell(1));
		});

		SheetData.Cell cell = reader.read(file, 0, 1).rows().get(0).cell(2);

		assertThat(cell.cached()).isTrue();
		assertThat(cell.text()).isEqualTo("2");
		assertThat(cell.type()).isEqualTo("NUMERIC");
		assertThat(cell.formulaText()).isEqualTo("1+1");
		assertThat(cell.raw()).as("표시값과 같으면 원래 값을 따로 두지 않는다").isNull();
	}

	@Test
	void keepsRawNumberAndDateBesideDisplayText() throws Exception {
		Path file = write(workbook -> {
			CreationHelper helper = workbook.getCreationHelper();
			CellStyle thousands = workbook.createCellStyle();
			thousands.setDataFormat(helper.createDataFormat().getFormat("#,##0"));
			CellStyle dateStyle = workbook.createCellStyle();
			dateStyle.setDataFormat(helper.createDataFormat().getFormat("yyyy\"년\" m\"월\" d\"일\""));
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "금액");
			set(sheet, 0, 1, "등록일");
			Row row = sheet.createRow(1);
			row.createCell(0).setCellValue(1234.5);
			row.getCell(0).setCellStyle(thousands);
			row.createCell(1).setCellValue(LocalDate.of(2026, 5, 1));
			row.getCell(1).setCellStyle(dateStyle);
		});

		SheetData.Row row = reader.read(file, 0, 1).rows().get(0);

		assertThat(row.cell(1).text()).isEqualTo("1,235");
		assertThat(row.cell(1).raw()).isEqualTo("1234.5");
		assertThat(row.cell(2).raw()).isEqualTo("2026-05-01T00:00");
	}

	@Test
	void headerCellsSkipFormulasWithoutStoredResult() throws Exception {
		Path file = write(workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "제목");
			sheet.getRow(0).createCell(1).setCellFormula("\"내\"&\"용\"");
			set(sheet, 1, 0, "가상 공지");
		});

		SheetData data = reader.read(file, 0, 1);

		assertThat(data.headerCells()).extracting(SheetData.Cell::column).containsExactly(1);
	}

	@Test
	void marksHiddenRowsAndColumns() throws Exception {
		Path file = write(workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			set(sheet, 0, 0, "제목");
			set(sheet, 0, 1, "내용");
			set(sheet, 0, 2, "메모");
			set(sheet, 1, 0, "가상 공지 1");
			set(sheet, 2, 0, "가상 공지 2");
			set(sheet, 2, 2, "숨긴 값");
			sheet.getRow(2).setZeroHeight(true);
			sheet.setColumnHidden(2, true);
		});

		SheetData data = reader.read(file, 0, 1);

		assertThat(data.rows()).extracting(SheetData.Row::hidden).containsExactly(false, true);
		assertThat(data.hiddenColumns()).containsExactly(3);
		assertThat(data.rows().get(1).cell(3).text()).as("숨김이어도 값은 읽는다").isEqualTo("숨긴 값");
	}

	// ------------------------------------------------------------------ 도우미

	private interface Content {
		void fill(XSSFWorkbook workbook) throws IOException;
	}

	private Path write(Content content) throws IOException {
		Path file = Files.createTempFile(tempDir, "sheet-", ".xlsx");
		try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(file)) {
			content.fill(workbook);
			workbook.write(out);
		}
		return file;
	}

	private static void set(Sheet sheet, int rowIndex, int columnIndex, String value) {
		Row row = sheet.getRow(rowIndex);
		if (row == null) {
			row = sheet.createRow(rowIndex);
		}
		row.createCell(columnIndex).setCellValue(value);
	}

}
