package com.security.web.advisory;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;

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
	 */
	public record HistoryQuery(String from, String to, String reportMonth, String status, String q, String source,
			Integer page, Integer size) {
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
	 * @param fileAvailable   원본 파일이 있는 업로드인지(중복 기록은 파일 없음)
	 */
	public record HistoryDetail(UploadBatchView batch, PreviewCounts counts, String sheetName, Integer headerRow,
			Integer mappingVersion, OffsetDateTime committedAt, UploadBatchView duplicateOf,
			List<UploadBatchView> duplicates, boolean fileAvailable) {
	}

	/**
	 * 수신 행 목록 행(내용은 앞부분만).
	 *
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
	public record ReceiptItem(String sheetName, int rowNumber, String status, String exclusionReason,
			List<String> warnings, String source, String title, String content, String registered) {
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
