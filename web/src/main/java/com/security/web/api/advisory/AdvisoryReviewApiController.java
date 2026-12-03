package com.security.web.api.advisory;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.security.common.api.PageResponse;
import com.security.web.advisory.AdvisoryReviewModels.BatchExtractResult;
import com.security.web.advisory.AdvisoryReviewModels.ExtractCommand;
import com.security.web.advisory.AdvisoryReviewModels.ExtractResult;
import com.security.web.advisory.AdvisoryReviewModels.ReviewDetail;
import com.security.web.advisory.AdvisoryReviewModels.ReviewItem;
import com.security.web.advisory.AdvisoryReviewModels.ReviewQuery;
import com.security.web.advisory.AdvisoryReviewService;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 공지 추출 검토 API(sub01 SCR-04, DEV-02-01, D-047). 작업자 이상(서비스 메서드 보안).
 * <ul>
 * <li>GET /api/v1/advisory-reviews?reportMonth=&amp;source=&amp;status=&amp;q=&amp;batchId=&amp;page=&amp;size=: 추출 검토 목록</li>
 * <li>GET /api/v1/advisory-reviews/{receiptId}: 원문·공지 판·CVE·영향 제품 후보·같은 공지 후보</li>
 * <li>POST /api/v1/advisory-reviews/{receiptId}/extract: 후보 추출. 새로 등록 201, 이미 등록 200(다시 추출은 rerun과 row_version)</li>
 * <li>POST /api/v1/advisory-imports/{batchId}/extract: 업로드 단위 일괄 추출(아직 등록하지 않은 행만)</li>
 * </ul>
 * 설계서의 {@code POST /advisories/{id}/extract}는 공지 등록 전 수신 행 기준으로 부르므로 수신 행 ID를 쓴다(D-048).
 */
@RestController
@Validated
public class AdvisoryReviewApiController {

	private final AdvisoryReviewService advisoryReviewService;

	public AdvisoryReviewApiController(AdvisoryReviewService advisoryReviewService) {
		this.advisoryReviewService = advisoryReviewService;
	}

	@GetMapping("/api/v1/advisory-reviews")
	public PageResponse<ReviewItem> list(
			@RequestParam(name = "reportMonth", required = false) @Size(max = 20) String reportMonth,
			@RequestParam(name = "source", required = false) @Size(max = 200) String source,
			@RequestParam(name = "status", required = false) @Size(max = 30) String status,
			@RequestParam(name = "q", required = false) @Size(max = 200) String q,
			@RequestParam(name = "row", required = false) @Size(max = 20) String row,
			@RequestParam(name = "batchId", required = false) UUID batchId,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return advisoryReviewService.search(new ReviewQuery(reportMonth, source, status, q, row, batchId, page, size));
	}

	@GetMapping("/api/v1/advisory-reviews/{receiptId}")
	public ReviewDetail detail(@PathVariable("receiptId") UUID receiptId) {
		return advisoryReviewService.detail(receiptId);
	}

	/**
	 * @param rerun              이미 추출한 초안을 다시 추출할지
	 * @param expectedRowVersion 다시 추출할 때 화면이 읽은 판의 row_version
	 */
	public record ExtractRequest(boolean rerun, @PositiveOrZero Integer expectedRowVersion) {
	}

	@PostMapping("/api/v1/advisory-reviews/{receiptId}/extract")
	public ResponseEntity<ExtractResult> extract(@PathVariable("receiptId") UUID receiptId,
			@Valid @RequestBody ExtractRequest body, HttpServletRequest request) {
		ExtractResult result = advisoryReviewService.extract(receiptId,
				new ExtractCommand(body.rerun(), body.expectedRowVersion()), ActorContext.from(request));
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

	@PostMapping("/api/v1/advisory-imports/{batchId}/extract")
	public BatchExtractResult extractBatch(@PathVariable("batchId") UUID batchId, HttpServletRequest request) {
		return advisoryReviewService.extractBatch(batchId, ActorContext.from(request));
	}

}
