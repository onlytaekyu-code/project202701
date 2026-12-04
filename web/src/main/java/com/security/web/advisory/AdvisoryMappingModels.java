package com.security.web.advisory;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 공지 필드 매핑·미리보기·확정 적재 API 입력·출력(SCR-03, DEV-01-02).
 * 미리보기 행은 화면 확인용으로 값을 줄여 보낸다(전체 원문은 확정 후 수신 행에 보존).
 */
public final class AdvisoryMappingModels {

	private AdvisoryMappingModels() {
	}

	/**
	 * 헤더 행 조회 결과.
	 *
	 * @param sheetIndex  시트 순서
	 * @param sheetName   시트 이름
	 * @param headerRow   헤더 행 번호
	 * @param columns     1열부터 시트의 마지막 값 있는 열까지(헤더 값이 없으면 text 빈 문자열)
	 * @param fingerprint 헤더 지문
	 * @param template    같은 헤더 지문의 저장 양식(없으면 null)
	 * @param suggested   제안 매핑(저장 양식이 있으면 양식, 없으면 별칭 일치). 표준 필드 이름 -> 열 번호
	 * @param dataRows    헤더 아래 값 있는 행 수
	 * @param warnings    헤더 검토 경고(같은 이름의 헤더가 여러 열, 한 표준 필드에 맞는 열이 여럿)
	 */
	public record HeaderView(int sheetIndex, String sheetName, int headerRow, List<HeaderColumn> columns,
			String fingerprint, TemplateView template, Map<String, Integer> suggested, int dataRows,
			List<HeaderWarning> warnings) {
	}

	/**
	 * 헤더 검토 경고(SCR-03 "중복 열 검토"). 확정을 막지 않고 사용자가 열을 직접 고르게 한다.
	 *
	 * @param code    DUPLICATE_HEADER(같은 헤더 이름이 여러 열), AMBIGUOUS_FIELD(한 표준 필드의 별칭에 맞는 열이 여럿)
	 * @param field   AMBIGUOUS_FIELD일 때 표준 필드 이름, 아니면 null
	 * @param columns 해당 열 문자(A, B, ...)
	 * @param message 화면 표시 문구
	 */
	public record HeaderWarning(String code, String field, List<String> columns, String message) {
	}

	/**
	 * @param column 열 번호(1부터)
	 * @param letter 엑셀 열 이름(A, B, ...)
	 * @param text   헤더 표시값(정규화)
	 * @param field  별칭이 맞는 표준 필드 이름(없으면 null)
	 * @param hidden 숨김 열(값은 적재하되 매핑하면 행마다 HIDDEN_COLUMN 경고, D-066)
	 */
	public record HeaderColumn(int column, String letter, String text, String field, boolean hidden) {
	}

	/** 저장한 양식. */
	public record TemplateView(UUID id, int version) {
	}

	/** 업로드 기록의 매핑·미리보기·확정 상태. */
	public record MappingState(long revision, Integer sheetIndex, Integer headerRow, Map<String, Integer> fieldMap,
			boolean saveTemplate, PreviewCounts counts, OffsetDateTime committedAt) {
	}

	/**
	 * 미리보기 요청(PUT .../mapping).
	 *
	 * @param sheetIndex       시트 순서(0부터)
	 * @param headerRow        헤더 행 번호(1~30)
	 * @param fieldMap         표준 필드 이름 -> 열 번호
	 * @param saveTemplate     확정할 때 이 매핑을 양식으로 저장할지
	 * @param expectedRevision 화면이 읽은 업로드 기록 revision
	 */
	public record PreviewCommand(int sheetIndex, int headerRow, Map<String, Integer> fieldMap, boolean saveTemplate,
			long expectedRevision) {
	}

	/**
	 * 미리보기 건수.
	 *
	 * @param dataRows       헤더 아래 값 있는 행
	 * @param received       정상(제목·내용 있음)
	 * @param candidate      후보(제목·내용 중 하나 없음)
	 * @param excluded       제외(반복 헤더 + 제목·내용 없음)
	 * @param repeatedHeader 제외 중 반복 헤더
	 * @param noTitleContent 제외 중 제목·내용 없음
	 * @param emptyRows      완전히 빈 행(수신 행 없음)
	 * @param withWarnings   경고가 있는 수신 행(정상·후보)
	 * @param warningCounts  경고 코드별 건수
	 * @param sourceMapped   출처 열을 매핑했는지
	 */
	public record PreviewCounts(int dataRows, int received, int candidate, int excluded, int repeatedHeader,
			int noTitleContent, int emptyRows, int withWarnings, Map<String, Integer> warningCounts,
			boolean sourceMapped) {
	}

	/**
	 * 미리보기 행(값은 화면 확인용으로 줄임).
	 *
	 * @param rowNumber       엑셀 행 번호
	 * @param status          RECEIVED, CANDIDATE, EXCLUDED
	 * @param exclusionReason 제외 사유
	 * @param warnings        경고 코드
	 * @param source          출처(최대 60자)
	 * @param title           제목(최대 120자)
	 * @param content         내용(최대 120자)
	 * @param registered      등록일 원문(최대 40자)
	 */
	public record PreviewRow(int rowNumber, String status, String exclusionReason, List<String> warnings,
			String source, String title, String content, String registered) {
	}

	/**
	 * 미리보기 결과.
	 *
	 * @param revision 저장 후 업로드 기록 revision(확정 때 expectedRevision으로 보낸다)
	 */
	public record PreviewResult(UUID batchId, long revision, String sheetName, PreviewCounts counts,
			List<PreviewRow> rows) {
	}

	/**
	 * 확정 적재 요청(POST .../commit).
	 *
	 * @param expectedRevision 미리보기 후 revision(TC-17: 다른 담당자가 그 사이 미리보기를 바꾸면 409)
	 * @param requestKey       요청 키(D-027)
	 */
	public record CommitCommand(long expectedRevision, String requestKey) {
	}

	/**
	 * 확정 적재 결과.
	 *
	 * @param receiptRows     저장한 수신 행(정상+후보+제외)
	 * @param mappingVersion  사용·저장한 양식 버전(없으면 null)
	 * @param replayed        같은 요청 키의 재요청이라 이전 결과를 돌려준 경우 true
	 */
	public record CommitResult(UUID batchId, String status, PreviewCounts counts, int receiptRows,
			Integer mappingVersion, OffsetDateTime committedAt, boolean replayed) {
	}

}
