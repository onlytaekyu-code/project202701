package com.security.web.advisory;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.security.web.advisory.AdvisoryImportModels.UploadBatchView;
import com.security.web.advisory.AdvisoryMappingModels.PreviewCounts;

/**
 * 공지 업로드 이력 API 출력(SCR-06, DEV-01-03). 저장 위치·저장 키는 내보내지 않는다.
 */
public final class AdvisoryHistoryModels {

	private AdvisoryHistoryModels() {
	}

	/**
	 * 이력 검색 조건(요청 원문). 검증은 서비스가 한다.
	 *
	 * @param from        등록일 시작(yyyy-MM-dd, 포함)
	 * @param to          등록일 끝(yyyy-MM-dd, 포함)
	 * @param reportMonth 기준월(YYYY-MM)
	 * @param status      상태
	 * @param q           파일명 검색어
	 * @param source      출처 검색어(적재한 수신 행의 출처)
	 * @param page        페이지(0부터)
	 * @param size        페이지 크기(20/50/100)
	 * @param sort        정렬("createdAt|reportMonth|filename|committedAt,asc|desc", 기본 createdAt,desc)
	 */
	public record HistoryQuery(String from, String to, String reportMonth, String status, String q, String source,
			Integer page, Integer size, String sort) {
	}

	/**
	 * 이력 목록 행.
	 *
	 * @param batch       업로드 기록
	 * @param counts      미리보기·적재 건수(미리보기 전이면 null)
	 * @param committedAt 적재 시각(적재 전이면 null)
	 */
	public record HistoryItem(UploadBatchView batch, PreviewCounts counts, OffsetDateTime committedAt) {
	}

	/**
	 * 업로드 상세.
	 *
	 * @param batch           업로드 기록
	 * @param counts          미리보기·적재 건수
	 * @param sheetName       적재(미리보기) 시트 이름
	 * @param headerRow       헤더 행
	 * @param mappingVersion  적재 때 사용·저장한 양식 버전
	 * @param committedAt     적재 시각
	 * @param duplicateOf     이 기록이 중복이면 원래 업로드
	 * @param duplicates      이 업로드를 원래 업로드로 가리키는 중복 시도(최대 100건)
	 * @param fileAvailable   원본 파일이 있는 업로드인지(중복·실패 기록은 파일 없음)
	 */
	public record HistoryDetail(UploadBatchView batch, PreviewCounts counts, String sheetName, Integer headerRow,
			Integer mappingVersion, OffsetDateTime committedAt, UploadBatchView duplicateOf,
			List<UploadBatchView> duplicates, boolean fileAvailable) {
	}

	/**
	 * 수신 행 목록 행(내용은 앞부분만).
	 *
	 * @param id              수신 행 ID(상세 조회용)
	 * @param sheetName       시트 이름
	 * @param rowNumber       엑셀 행 번호
	 * @param status          RECEIVED, CANDIDATE, EXCLUDED
	 * @param exclusionReason 제외 사유
	 * @param warnings        경고 코드
	 * @param source          출처(최대 60자)
	 * @param title           제목(최대 120자)
	 * @param content         내용(최대 120자)
	 * @param registered      등록일 원문(최대 40자)
	 */
	public record ReceiptItem(UUID id, String sheetName, int rowNumber, String status, String exclusionReason,
			List<String> warnings, String source, String title, String content, String registered) {
	}

	/**
	 * 수신 행 상세: 표준 필드 전체와 원본 셀 전체(매핑하지 않은 열 포함, SCR-06 "원본 행과 비교").
	 *
	 * @param id              수신 행 ID
	 * @param sheetName       시트 이름
	 * @param rowNumber       엑셀 행 번호
	 * @param status          RECEIVED, CANDIDATE, EXCLUDED
	 * @param exclusionReason 제외 사유
	 * @param warnings        경고 코드
	 * @param fields          표준 필드 값(필드 순서, 값 없는 필드 포함)
	 * @param cells           원본 셀(열 순서)
	 */
	public record ReceiptDetail(UUID id, String sheetName, int rowNumber, String status, String exclusionReason,
			List<String> warnings, List<ReceiptField> fields, List<ReceiptCell> cells) {
	}

	/**
	 * 수신 행의 표준 필드 값.
	 *
	 * @param field  표준 필드 이름
	 * @param label  표시 이름
	 * @param value  저장된 원문(없으면 null)
	 * @param parsed 날짜 필드의 해석 결과(yyyy-MM-dd, 해석 못 했거나 날짜 필드가 아니면 null)
	 */
	public record ReceiptField(String field, String label, String value, String parsed) {
	}

	/**
	 * 원본 셀 하나.
	 *
	 * @param column       열 번호
	 * @param letter       열 문자
	 * @param field        적재 때 이 열을 매핑한 표준 필드 표시 이름(매핑하지 않았으면 null)
	 * @param value        표시값
	 * @param type         셀 유형
	 * @param raw          원래 값(표시값과 다를 때만)
	 * @param formula      수식 셀 여부
	 * @param formulaText  수식 원문
	 * @param noCachedValue 수식에 저장된 결과가 없었는지
	 * @param merged       병합 범위 값
	 * @param hiddenColumn 숨김 열의 값(2026-12-04 이후 적재분부터 표시)
	 */
	public record ReceiptCell(int column, String letter, String field, String value, String type, String raw,
			boolean formula, String formulaText, boolean noCachedValue, boolean merged, boolean hiddenColumn) {
	}

	/**
	 * 원본 내려받기 대상.
	 *
	 * @param path     저장 파일(서버 내부 경로, 응답에 넣지 않음)
	 * @param filename 내려받기 파일명
	 * @param size     크기(바이트)
	 */
	public record DownloadFile(Path path, String filename, long size) {
	}

}
