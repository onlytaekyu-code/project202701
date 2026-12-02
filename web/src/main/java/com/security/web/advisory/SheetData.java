package com.security.web.advisory;

import java.time.LocalDate;
import java.util.List;

/**
 * 시트에서 읽은 값(SCR-03 매핑·미리보기·적재 입력). 셀은 물리 좌표(열 번호 1부터)로 둔다(빈 셀로 열이 밀리지 않음, sub01 §4.1).
 *
 * @param sheetIndex  시트 순서(0부터)
 * @param sheetName   시트 이름
 * @param headerRow   헤더 행 번호(1부터)
 * @param headerCells 헤더 행의 값 있는 셀
 * @param rows        헤더 아래 값 있는 행(행 번호 순)
 * @param emptyRows   헤더 아래 마지막 값 있는 행까지의 완전히 빈 행 수(제외 사유: 빈 행)
 * @param columnCount 시트에서 값이 있는 마지막 열 번호
 */
public record SheetData(int sheetIndex, String sheetName, int headerRow, List<Cell> headerCells, List<Row> rows,
		int emptyRows, int columnCount) {

	public SheetData {
		headerCells = List.copyOf(headerCells);
		rows = List.copyOf(rows);
	}

	/**
	 * 셀 하나.
	 *
	 * @param column  열 번호(1부터)
	 * @param text    화면 표시값(수식은 파일에 저장된 결과). 앞뒤 공백 포함 원문
	 * @param type    STRING, NUMERIC, DATE, BOOLEAN, ERROR
	 * @param date    날짜 서식 숫자 셀이면 날짜, 아니면 null
	 * @param formula 수식 셀 여부(계산하지 않음)
	 * @param merged  병합 범위의 왼쪽 위가 아닌 셀에 병합 값을 채웠는지
	 */
	public record Cell(int column, String text, String type, LocalDate date, boolean formula, boolean merged) {
	}

	/**
	 * 행 하나.
	 *
	 * @param rowNumber 엑셀 행 번호(1부터)
	 * @param cells     값 있는 셀(열 순서)
	 */
	public record Row(int rowNumber, List<Cell> cells) {

		public Row {
			cells = List.copyOf(cells);
		}

		/** 열 번호의 셀. 없으면 null. */
		public Cell cell(int column) {
			for (Cell cell : cells) {
				if (cell.column() == column) {
					return cell;
				}
			}
			return null;
		}
	}

}
