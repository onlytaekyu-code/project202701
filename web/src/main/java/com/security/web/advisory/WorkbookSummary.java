package com.security.web.advisory;

import java.util.List;

/**
 * 공지 XLSX 분석 결과(SCR-02 "시트 후보·헤더 후보"). 헤더 셀 값만 담고 본문 행은 담지 않는다.
 *
 * @param sheets   시트 순서대로
 * @param warnings 통합 문서 경고 코드(예: {@value #EXTERNAL_LINKS}). 이전에 저장한 분석 결과에는 없어 빈 목록으로 읽는다
 */
public record WorkbookSummary(List<SheetSummary> sheets, List<String> warnings) {

	/** 다른 통합 문서 참조(외부 링크)나 외부 데이터 연결이 있음. 수식을 계산하지 않으므로 접속하지 않는다(D-066). */
	public static final String EXTERNAL_LINKS = "EXTERNAL_LINKS";

	public WorkbookSummary {
		sheets = List.copyOf(sheets);
		warnings = warnings == null ? List.of() : List.copyOf(warnings);
	}

	public WorkbookSummary(List<SheetSummary> sheets) {
		this(sheets, List.of());
	}

	/**
	 * @param index            시트 순서(0부터)
	 * @param name             시트 이름
	 * @param hidden           숨김 시트 여부
	 * @param rowCount         값이 있는 행 수
	 * @param columnCount      값이 있는 마지막 열 번호(1부터)
	 * @param headerCandidates 헤더 후보 행(점수 높은 순, 최대 3개)
	 */
	public record SheetSummary(int index, String name, boolean hidden, int rowCount, int columnCount,
			List<HeaderCandidate> headerCandidates) {

		public SheetSummary {
			headerCandidates = List.copyOf(headerCandidates);
		}
	}

	/**
	 * @param rowNumber     행 번호(1부터, 엑셀 표시와 같음)
	 * @param matchedFields 표준 필드 별칭과 맞는 셀 수
	 * @param cells         값이 있는 셀(열 순서)
	 */
	public record HeaderCandidate(int rowNumber, int matchedFields, List<HeaderCell> cells) {

		public HeaderCandidate {
			cells = List.copyOf(cells);
		}
	}

	/**
	 * @param column 열 번호(1부터)
	 * @param text   정규화한 헤더 표시값(최대 {@value AdvisoryWorkbookInspector#MAX_HEADER_TEXT}자)
	 * @param field  별칭이 맞는 표준 필드 이름(예: source). 없으면 null
	 */
	public record HeaderCell(int column, String text, String field) {
	}

}
