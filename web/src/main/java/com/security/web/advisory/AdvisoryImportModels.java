package com.security.web.advisory;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.security.web.advisory.WorkbookSummary.SheetSummary;

/**
 * 공지 업로드 API 입력·출력(SCR-02). 저장 위치·저장 키는 응답에 넣지 않는다.
 */
public final class AdvisoryImportModels {

	private AdvisoryImportModels() {
	}

	/**
	 * 업로드 요청(파일 외 값).
	 *
	 * @param reportMonth       기준월 YYYY-MM
	 * @param note              비고(선택)
	 * @param requestKey        요청 키(D-027)
	 * @param confirmOtherMonth 같은 파일이 다른 기준월로 있다는 경고를 확인했는지
	 */
	public record UploadCommand(String reportMonth, String note, String requestKey, boolean confirmOtherMonth) {
	}

	/** 업로드 기록 1건. */
	public record UploadBatchView(
			UUID id,
			String reportMonth,
			String originalFilename,
			long fileSize,
			String fileSha256,
			String status,
			UUID duplicateOf,
			String note,
			OffsetDateTime createdAt,
			String createdBy,
			String failureReason) {
	}

	/**
	 * 업로드 결과.
	 *
	 * @param batch       이번 업로드 기록(새 업로드 또는 DUPLICATE)
	 * @param duplicateOf DUPLICATE일 때 원래 업로드. 아니면 null
	 * @param sheets      분석 결과(새 업로드일 때). DUPLICATE면 빈 목록
	 * @param replayed    같은 요청 키의 재요청이라 이전 결과를 돌려준 경우 true
	 * @param warnings    통합 문서 경고 코드(예: EXTERNAL_LINKS). 없으면 빈 목록
	 */
	public record UploadResult(UploadBatchView batch, UploadBatchView duplicateOf, List<SheetSummary> sheets,
			boolean replayed, List<String> warnings) {
	}

	/** 업로드 상세(분석 결과·통합 문서 경고 포함). */
	public record UploadDetail(UploadBatchView batch, UploadBatchView duplicateOf, List<SheetSummary> sheets,
			List<String> warnings) {
	}

}
