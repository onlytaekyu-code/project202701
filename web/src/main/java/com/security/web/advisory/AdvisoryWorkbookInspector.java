package com.security.web.advisory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ooxml.POIXMLException;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.security.web.advisory.WorkbookRejectedException.Reason;
import com.security.web.advisory.WorkbookSummary.HeaderCandidate;
import com.security.web.advisory.WorkbookSummary.HeaderCell;
import com.security.web.advisory.WorkbookSummary.SheetSummary;

/**
 * 공지 XLSX 형식 검사와 분석(SCR-02 "해시·형식·행수 검증, 헤더 후보", sub01 §4.1·§8.1, D-039).
 * <p>
 * 신뢰할 수 없는 업로드 파일을 다루므로 다음을 지킨다.
 * <ul>
 * <li>실제 내용으로 형식을 판단한다(확장자는 서비스가 따로 확인). OLE2 컨테이너는 암호 걸린 OOXML 또는 옛 XLS이므로 거부한다.</li>
 * <li>매크로 포함 통합 문서(xlsm 계열, VBA 파트)는 거부한다. 서식 파일(xltx)도 공지 양식이 아니므로 거부한다.</li>
 * <li>압축 폭탄 방어: POI ZipSecureFile 한도(압축 비율, 항목 크기, 항목 수)를 {@link PoiLimits}로 설정한다(JVM 전역).</li>
 * <li>수식은 계산하지 않고 파일에 저장된 결과만 읽는다(DataFormatter에 평가기를 주지 않음).</li>
 * <li>시트·행·열 수를 제한한다(D-035-5: 시트당 5,000행).</li>
 * </ul>
 * 파일은 읽기 전용으로 열고 변경 내용을 저장하지 않는다(revert).
 */
@Component
public class AdvisoryWorkbookInspector {

	static final int MAX_SHEETS = 20;
	static final int MAX_ROWS = 5_000;
	/** 서식만 있는 행까지 포함한 물리 행 수 상한. 값이 있는 행 수와 별도로 처리량을 막는다. */
	static final int MAX_PHYSICAL_ROWS = 20_000;
	static final int MAX_COLUMNS = 100;
	static final int HEADER_SCAN_ROWS = 30;
	static final int MAX_HEADER_CANDIDATES = 3;
	static final int MAX_HEADER_CELLS = 50;
	static final int MAX_HEADER_TEXT = 40;

	private static final Logger log = LoggerFactory.getLogger(AdvisoryWorkbookInspector.class);
	static final String EXTERNAL_LINK_CONTENT_TYPE =
			"application/vnd.openxmlformats-officedocument.spreadsheetml.externalLink+xml";
	static final String CONNECTIONS_CONTENT_TYPE =
			"application/vnd.openxmlformats-officedocument.spreadsheetml.connections+xml";

	/**
	 * @param file 서버가 받은 임시 파일
	 * @throws WorkbookRejectedException 형식·한도 조건을 만족하지 않을 때
	 */
	public WorkbookSummary inspect(Path file) throws WorkbookRejectedException {
		PoiLimits.apply();
		checkContainer(file);
		OPCPackage pkg;
		try {
			pkg = OPCPackage.open(file.toFile(), PackageAccess.READ);
		} catch (InvalidFormatException | NotOfficeXmlFileException | POIXMLException e) {
			throw new WorkbookRejectedException(Reason.NOT_XLSX, e);
		} catch (RuntimeException e) {
			log.info("Workbook package could not be opened: {}", e.getClass().getSimpleName());
			throw new WorkbookRejectedException(Reason.UNREADABLE, e);
		}
		try {
			checkWorkbookType(pkg);
			// 통합 문서는 닫지 않고 아래 finally의 revert로 패키지를 닫는다(읽기 전용, 저장하지 않음).
			@SuppressWarnings("resource")
			XSSFWorkbook workbook = new XSSFWorkbook(pkg);
			WorkbookSummary summary = summarize(workbook);
			return new WorkbookSummary(summary.sheets(), workbookWarnings(pkg));
		} catch (IOException | POIXMLException e) {
			// 압축 폭탄 한도 초과도 IOException으로 온다. 원인은 서버 로그에만 남긴다.
			log.info("Workbook could not be read: {}", e.getClass().getSimpleName());
			throw new WorkbookRejectedException(Reason.UNREADABLE, e);
		} catch (EncryptedDocumentException e) {
			throw new WorkbookRejectedException(Reason.ENCRYPTED, e);
		} catch (RuntimeException e) {
			log.info("Workbook could not be parsed: {}", e.getClass().getSimpleName());
			throw new WorkbookRejectedException(Reason.UNREADABLE, e);
		} finally {
			pkg.revert();
		}
	}

	/** 파일 서명으로 OOXML(ZIP)인지 확인한다. OLE2는 암호 걸린 OOXML(EncryptionInfo) 또는 옛 XLS다. */
	static void checkContainer(Path file) throws WorkbookRejectedException {
		FileMagic magic;
		try {
			magic = FileMagic.valueOf(file.toFile());
		} catch (IOException e) {
			throw new WorkbookRejectedException(Reason.UNREADABLE, e);
		}
		if (magic == FileMagic.OOXML) {
			return;
		}
		if (magic == FileMagic.OLE2) {
			try (POIFSFileSystem fs = new POIFSFileSystem(file.toFile(), true)) {
				if (fs.getRoot().hasEntry("EncryptionInfo")) {
					throw new WorkbookRejectedException(Reason.ENCRYPTED);
				}
			} catch (IOException | RuntimeException e) {
				throw new WorkbookRejectedException(Reason.NOT_XLSX, e);
			}
		}
		throw new WorkbookRejectedException(Reason.NOT_XLSX);
	}

	/** 일반 통합 문서(xlsx)만 허용한다. 매크로 통합 문서·VBA 파트·서식 파일은 거부한다. */
	static void checkWorkbookType(OPCPackage pkg) throws WorkbookRejectedException {
		if (!pkg.getPartsByContentType(XSSFRelation.VBA_MACROS.getContentType()).isEmpty()
				|| !pkg.getPartsByContentType(XSSFRelation.MACROS_WORKBOOK.getContentType()).isEmpty()
				|| !pkg.getPartsByContentType(XSSFRelation.MACRO_TEMPLATE_WORKBOOK.getContentType()).isEmpty()
				|| !pkg.getPartsByContentType(XSSFRelation.MACRO_ADDIN_WORKBOOK.getContentType()).isEmpty()) {
			throw new WorkbookRejectedException(Reason.MACRO_NOT_ALLOWED);
		}
		if (pkg.getPartsByContentType(XSSFRelation.WORKBOOK.getContentType()).isEmpty()) {
			throw new WorkbookRejectedException(Reason.NOT_XLSX);
		}
	}

	/**
	 * 통합 문서 경고. 외부 링크(다른 통합 문서 참조)·외부 데이터 연결 파트가 있으면 {@link WorkbookSummary#EXTERNAL_LINKS}.
	 * 거부하지 않는다: 수식을 계산하지 않고 연결을 열지 않으므로 외부에 접속하지 않으며, 값은 파일에 저장된 결과를 쓴다.
	 */
	static List<String> workbookWarnings(OPCPackage pkg) {
		try {
			if (!pkg.getPartsByContentType(EXTERNAL_LINK_CONTENT_TYPE).isEmpty()
					|| !pkg.getPartsByContentType(CONNECTIONS_CONTENT_TYPE).isEmpty()) {
				return List.of(WorkbookSummary.EXTERNAL_LINKS);
			}
		} catch (RuntimeException e) {
			log.info("Workbook parts could not be listed: {}", e.getClass().getSimpleName());
		}
		return List.of();
	}

	private static WorkbookSummary summarize(XSSFWorkbook workbook) throws WorkbookRejectedException {
		int sheetCount = workbook.getNumberOfSheets();
		if (sheetCount == 0) {
			throw new WorkbookRejectedException(Reason.EMPTY);
		}
		if (sheetCount > MAX_SHEETS) {
			throw new WorkbookRejectedException(Reason.TOO_MANY_SHEETS);
		}
		DataFormatter formatter = new DataFormatter(Locale.KOREA);
		formatter.setUseCachedValuesForFormulaCells(true);

		List<SheetSummary> sheets = new ArrayList<>(sheetCount);
		boolean anyContent = false;
		for (int index = 0; index < sheetCount; index++) {
			Sheet sheet = workbook.getSheetAt(index);
			SheetSummary summary = summarizeSheet(index, sheet,
					workbook.isSheetHidden(index) || workbook.isSheetVeryHidden(index), formatter);
			anyContent |= summary.rowCount() > 0;
			sheets.add(summary);
		}
		if (!anyContent) {
			throw new WorkbookRejectedException(Reason.EMPTY);
		}
		return new WorkbookSummary(sheets);
	}

	private static SheetSummary summarizeSheet(int index, Sheet sheet, boolean hidden, DataFormatter formatter)
			throws WorkbookRejectedException {
		if (sheet.getPhysicalNumberOfRows() > MAX_PHYSICAL_ROWS) {
			throw new WorkbookRejectedException(Reason.TOO_MANY_ROWS);
		}
		int rowCount = 0;
		int columnCount = 0;
		List<HeaderCandidate> candidates = new ArrayList<>();
		for (Row row : sheet) {
			List<HeaderCell> cells = new ArrayList<>();
			int matched = 0;
			boolean hasValue = false;
			for (Cell cell : row) {
				String text = cellText(cell, formatter);
				if (text.isEmpty()) {
					continue;
				}
				hasValue = true;
				int column = cell.getColumnIndex() + 1;
				if (column > MAX_COLUMNS) {
					throw new WorkbookRejectedException(Reason.TOO_MANY_COLUMNS);
				}
				columnCount = Math.max(columnCount, column);
				if (row.getRowNum() < HEADER_SCAN_ROWS && cells.size() < MAX_HEADER_CELLS) {
					AdvisoryField field = AdvisoryField.fromHeader(text);
					if (field != null) {
						matched++;
					}
					cells.add(new HeaderCell(column, truncate(HeaderText.display(text)),
							field == null ? null : field.key()));
				}
			}
			if (!hasValue) {
				continue;
			}
			rowCount++;
			if (rowCount > MAX_ROWS) {
				throw new WorkbookRejectedException(Reason.TOO_MANY_ROWS);
			}
			// 헤더 후보: 위쪽 30행 중 값이 2칸 이상인 행
			if (row.getRowNum() < HEADER_SCAN_ROWS && cells.size() >= 2) {
				candidates.add(new HeaderCandidate(row.getRowNum() + 1, matched, cells));
			}
		}
		return new SheetSummary(index, sheet.getSheetName(), hidden, rowCount, columnCount, rankCandidates(candidates));
	}

	/**
	 * 헤더 후보 순위: 표준 필드 별칭이 많이 맞는 행, 같으면 값이 있는 칸이 많은 행, 같으면 위쪽 행.
	 * 별칭이 하나도 맞지 않는 행만 있으면 값이 많은 순으로 보인다(사용자가 고른다).
	 */
	static List<HeaderCandidate> rankCandidates(List<HeaderCandidate> candidates) {
		return candidates.stream()
				.sorted(Comparator.comparingInt(HeaderCandidate::matchedFields).reversed()
						.thenComparing(Comparator.comparingInt((HeaderCandidate c) -> c.cells().size()).reversed())
						.thenComparingInt(HeaderCandidate::rowNumber))
				.limit(MAX_HEADER_CANDIDATES)
				.toList();
	}

	/** 화면 표시값(수식은 저장된 결과). 빈 셀·공백만 있는 셀은 빈 문자열. */
	static String cellText(Cell cell, DataFormatter formatter) {
		if (cell.getCellType() == CellType.BLANK || !hasCachedValue(cell)) {
			return "";
		}
		String text = formatter.formatCellValue(cell);
		return text == null ? "" : text.strip();
	}

	/**
	 * 수식 셀에 저장된 결과가 있는지. 저장된 결과가 없는 수식(다른 프로그램이 만든 파일 등)은 POI가 0으로 읽으므로
	 * 값 없음으로 본다(수식은 계산하지 않는다). 수식이 아니면 true.
	 */
	static boolean hasCachedValue(Cell cell) {
		if (cell.getCellType() != CellType.FORMULA) {
			return true;
		}
		if (cell instanceof XSSFCell xssf) {
			try {
				return xssf.getCTCell().isSetV();
			} catch (RuntimeException e) {
				return false;
			}
		}
		return true;
	}

	private static String truncate(String text) {
		return text.codePointCount(0, text.length()) <= MAX_HEADER_TEXT ? text
				: text.substring(0, text.offsetByCodePoints(0, MAX_HEADER_TEXT));
	}

}
