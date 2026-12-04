package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.openxml4j.opc.PackagingURIHelper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.security.web.advisory.WorkbookRejectedException.Reason;
import com.security.web.advisory.WorkbookSummary.HeaderCandidate;
import com.security.web.advisory.WorkbookSummary.SheetSummary;

/**
 * 공지 XLSX 형식 검사·분석(SCR-02, D-039). 테스트 안에서 가상 데이터로 파일을 만든다(공지 원본을 쓰지 않음).
 */
class AdvisoryWorkbookInspectorTest {

	private final AdvisoryWorkbookInspector inspector = new AdvisoryWorkbookInspector();

	@TempDir
	Path tempDir;

	@Test
	void findsHeaderRowBelowTitleRows() throws Exception {
		Path file = write("notice.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Sheet sheet = workbook.createSheet("10월");
			row(sheet, 0, "가상 보안공지 목록");
			row(sheet, 1, "작성일", "2026-10-31");
			row(sheet, 2, "tenant_id", "출처", "제목", "내용", "조치 필요사항", "비고", "조치예정일");
			row(sheet, 3, "T1", "가상기관", "가상 공지 1", "본문 1", "패치", "", "2026-11-01");
			row(sheet, 4, "T1", "가상기관", "가상 공지 2", "본문 2", "", "", "");
		});

		WorkbookSummary summary = inspector.inspect(file);

		assertThat(summary.sheets()).hasSize(1);
		SheetSummary sheet = summary.sheets().get(0);
		assertThat(sheet.name()).isEqualTo("10월");
		assertThat(sheet.hidden()).isFalse();
		assertThat(sheet.rowCount()).isEqualTo(5);
		assertThat(sheet.columnCount()).isEqualTo(7);
		HeaderCandidate best = sheet.headerCandidates().get(0);
		assertThat(best.rowNumber()).as("엑셀 행 번호(1부터)").isEqualTo(3);
		assertThat(best.matchedFields()).isEqualTo(7);
		assertThat(best.cells()).extracting(WorkbookSummary.HeaderCell::field)
				.containsExactly("tenant_name", "source", "title", "content", "required_action", "remark", "action_due_date");
		assertThat(sheet.headerCandidates()).hasSizeLessThanOrEqualTo(AdvisoryWorkbookInspector.MAX_HEADER_CANDIDATES);
	}

	@Test
	void keepsColumnPositionsWhenCellsAreEmpty() throws Exception {
		Path file = write("gap.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Sheet sheet = workbook.createSheet("시트");
			Row header = sheet.createRow(0);
			header.createCell(0).setCellValue("출처");
			header.createCell(3).setCellValue("제목");
		});

		HeaderCandidate best = inspector.inspect(file).sheets().get(0).headerCandidates().get(0);

		assertThat(best.cells()).extracting(WorkbookSummary.HeaderCell::column).containsExactly(1, 4);
	}

	@Test
	void reportsHiddenSheetsAndSkipsEmptyRows() throws Exception {
		Path file = write("hidden.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Sheet visible = workbook.createSheet("공지");
			row(visible, 0, "출처", "제목", "내용");
			visible.createRow(1);
			row(visible, 5, "가상기관", "가상 공지", "본문");
			Sheet hidden = workbook.createSheet("메모");
			row(hidden, 0, "임시");
			workbook.setSheetHidden(1, true);
		});

		WorkbookSummary summary = inspector.inspect(file);

		assertThat(summary.sheets()).extracting(SheetSummary::hidden).containsExactly(false, true);
		assertThat(summary.sheets().get(0).rowCount()).isEqualTo(2);
	}

	@Test
	void readsCachedFormulaResultWithoutEvaluating() throws Exception {
		Path file = write("formula.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Sheet sheet = workbook.createSheet("공지");
			Row header = sheet.createRow(0);
			header.createCell(0).setCellValue("출처");
			header.createCell(1).setCellFormula("\"제\"&\"목\"");
			header.createCell(2).setCellValue("내용");
		});

		HeaderCandidate best = inspector.inspect(file).sheets().get(0).headerCandidates().get(0);

		// 계산된 결과가 파일에 없으면 수식 문자열도, 계산하지 않은 0도 아닌 값 없음으로 본다(D-065).
		assertThat(best.cells()).extracting(WorkbookSummary.HeaderCell::column).containsExactly(1, 3);
		assertThat(best.cells()).extracting(WorkbookSummary.HeaderCell::text).doesNotContain("\"제\"&\"목\"", "0");
	}

	@Test
	void rejectsMacroEnabledWorkbook() throws Exception {
		Path file = write("macro.xlsx", XSSFWorkbookType.XLSM, workbook -> row(workbook.createSheet("s"), 0, "출처", "제목"));

		assertRejected(file, Reason.MACRO_NOT_ALLOWED);
	}

	@Test
	void rejectsNonXlsxContent() throws Exception {
		Path file = tempDir.resolve("fake.xlsx");
		Files.writeString(file, "출처,제목\n가상,공지\n", StandardCharsets.UTF_8);

		assertRejected(file, Reason.NOT_XLSX);
	}

	@Test
	void rejectsWorkbookWithoutValues() throws Exception {
		Path file = write("empty.xlsx", XSSFWorkbookType.XLSX, workbook -> workbook.createSheet("빈 시트"));

		assertRejected(file, Reason.EMPTY);
	}

	@Test
	void rejectsTooManySheets() throws Exception {
		Path file = write("sheets.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			for (int i = 0; i <= AdvisoryWorkbookInspector.MAX_SHEETS; i++) {
				row(workbook.createSheet("s" + i), 0, "값");
			}
		});

		assertRejected(file, Reason.TOO_MANY_SHEETS);
	}

	@Test
	void rejectsTooManyRows() throws Exception {
		Path file = write("rows.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Sheet sheet = workbook.createSheet("s");
			for (int i = 0; i <= AdvisoryWorkbookInspector.MAX_ROWS; i++) {
				row(sheet, i, "v" + i);
			}
		});

		assertRejected(file, Reason.TOO_MANY_ROWS);
	}

	@Test
	void acceptsExactlyMaxRows() throws Exception {
		Path file = write("rows-max.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Sheet sheet = workbook.createSheet("s");
			for (int i = 0; i < AdvisoryWorkbookInspector.MAX_ROWS; i++) {
				row(sheet, i, "v" + i);
			}
		});

		assertThat(inspector.inspect(file).sheets().get(0).rowCount()).isEqualTo(AdvisoryWorkbookInspector.MAX_ROWS);
	}

	@Test
	void rejectsTooManyColumns() throws Exception {
		Path file = write("cols.xlsx", XSSFWorkbookType.XLSX, workbook -> {
			Row row = workbook.createSheet("s").createRow(0);
			row.createCell(AdvisoryWorkbookInspector.MAX_COLUMNS).setCellValue("too far");
		});

		assertRejected(file, Reason.TOO_MANY_COLUMNS);
	}

	@Test
	void truncatesLongHeaderText() throws Exception {
		String longText = "가".repeat(AdvisoryWorkbookInspector.MAX_HEADER_TEXT + 10);
		Path file = write("long.xlsx", XSSFWorkbookType.XLSX, workbook -> row(workbook.createSheet("s"), 0, "출처", longText));

		HeaderCandidate best = inspector.inspect(file).sheets().get(0).headerCandidates().get(0);

		assertThat(best.cells().get(1).text()).hasSize(AdvisoryWorkbookInspector.MAX_HEADER_TEXT);
	}

	// ------------------------------------------------------------------ 도우미

	@Test
	void workbookWithExternalLinkPartIsAcceptedWithWarning() throws Exception {
		Path file = write("external.xlsx", XSSFWorkbookType.XLSX, workbook -> row(workbook.createSheet("공지"), 0, "출처", "제목"));
		addPart(file, "/xl/externalLinks/externalLink1.xml", AdvisoryWorkbookInspector.EXTERNAL_LINK_CONTENT_TYPE);

		WorkbookSummary summary = inspector.inspect(file);

		assertThat(summary.warnings()).containsExactly(WorkbookSummary.EXTERNAL_LINKS);
		assertThat(summary.sheets()).hasSize(1);
	}

	@Test
	void workbookWithDataConnectionIsAcceptedWithWarning() throws Exception {
		Path file = write("connection.xlsx", XSSFWorkbookType.XLSX, workbook -> row(workbook.createSheet("공지"), 0, "출처", "제목"));
		addPart(file, "/xl/connections.xml", AdvisoryWorkbookInspector.CONNECTIONS_CONTENT_TYPE);

		assertThat(inspector.inspect(file).warnings()).containsExactly(WorkbookSummary.EXTERNAL_LINKS);
	}

	@Test
	void plainWorkbookHasNoWarnings() throws Exception {
		Path file = write("plain.xlsx", XSSFWorkbookType.XLSX, workbook -> row(workbook.createSheet("공지"), 0, "출처", "제목"));

		assertThat(inspector.inspect(file).warnings()).isEmpty();
	}

	/** 가상 파트를 패키지에 더한다(관계 없이 파트만, 내용은 가상 XML). */
	private static void addPart(Path file, String partName, String contentType) throws Exception {
		try (OPCPackage pkg = OPCPackage.open(file.toFile(), PackageAccess.READ_WRITE)) {
			PackagePart part = pkg.createPart(PackagingURIHelper.createPartName(partName), contentType);
			try (OutputStream out = part.getOutputStream()) {
				out.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><virtual/>".getBytes(StandardCharsets.UTF_8));
			}
		}
	}

	private interface WorkbookContent {
		void fill(XSSFWorkbook workbook) throws IOException;
	}

	private Path write(String name, XSSFWorkbookType type, WorkbookContent content) throws IOException {
		Path file = tempDir.resolve(name);
		try (XSSFWorkbook workbook = new XSSFWorkbook(type); OutputStream out = Files.newOutputStream(file)) {
			content.fill(workbook);
			workbook.write(out);
		}
		return file;
	}

	private static void row(Sheet sheet, int index, String... values) {
		Row row = sheet.createRow(index);
		for (int i = 0; i < values.length; i++) {
			if (!values[i].isEmpty()) {
				row.createCell(i).setCellValue(values[i]);
			}
		}
	}

	private void assertRejected(Path file, Reason reason) {
		assertThatThrownBy(() -> inspector.inspect(file))
				.isInstanceOf(WorkbookRejectedException.class)
				.extracting(e -> ((WorkbookRejectedException) e).reason())
				.isEqualTo(reason);
	}

}
