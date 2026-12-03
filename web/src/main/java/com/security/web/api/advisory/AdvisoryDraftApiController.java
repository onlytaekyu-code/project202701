package com.security.web.api.advisory;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.security.common.api.PageResponse;
import com.security.web.advisory.AdvisoryDraftService;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.advisory.DraftViews.ApproveCommand;
import com.security.web.advisory.DraftViews.ApproveResult;
import com.security.web.advisory.DraftViews.CorrectionCommand;
import com.security.web.advisory.DraftViews.CorrectionResult;
import com.security.web.advisory.DraftViews.DecisionCommand;
import com.security.web.advisory.DraftViews.DraftView;
import com.security.web.advisory.DraftViews.LinkCommand;
import com.security.web.advisory.DraftViews.ReviewRequestView;
import com.security.web.product.ProductRules.ProductInput;
import com.security.web.advisory.DraftViews.SaveCommand;
import com.security.web.product.ProductService.RequestCreated;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 공지 편집·검토 요청·승인·재수신 연결·정정판 API(sub01 SCR-04·05, DEV-02-02·03, D-052).
 * 권한은 서비스 메서드 보안이 확인한다: 조회 VIEWER, 편집·검토 요청·추가자료 필요·연결·정정판·제품 등록 요청 OPERATOR,
 * 승인·반려 ADMIN. 상태 변경은 모두 expectedRowVersion으로 동시 수정을 막는다(불일치 409).
 */
@RestController
@Validated
public class AdvisoryDraftApiController {

	private final AdvisoryDraftService draftService;

	public AdvisoryDraftApiController(AdvisoryDraftService draftService) {
		this.draftService = draftService;
	}

	@GetMapping("/api/v1/advisory-revisions/{id}/draft")
	public DraftView view(@PathVariable("id") UUID id) {
		return draftService.view(id);
	}

	/** 관리자 요청 목록: 검토 요청(승인 대기) 판. 승인·반려는 .../approve·reject. */
	@GetMapping("/api/v1/admin/review-requests")
	public PageResponse<ReviewRequestView> reviewRequests(@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return draftService.reviewRequests(page, size);
	}

	public record PendingCount(long count) {
	}

	@GetMapping("/api/v1/admin/review-requests/pending-count")
	public PendingCount reviewRequestCount() {
		return new PendingCount(draftService.reviewRequestCount());
	}

	public record VersionRequest(@PositiveOrZero Integer expectedRowVersion) {
	}

	/** 자동 후보로 편집본 만들기(이미 있으면 그대로). */
	@PostMapping("/api/v1/advisory-revisions/{id}/draft")
	public DraftView create(@PathVariable("id") UUID id, @Valid @RequestBody VersionRequest body,
			HttpServletRequest request) {
		return draftService.create(id, body.expectedRowVersion(), ActorContext.from(request));
	}

	public record SaveRequest(DraftContent content, @Size(max = 300) String sourceInput,
			@Size(max = 3000) String reviewNote, @PositiveOrZero Integer expectedRowVersion) {
	}

	@PutMapping("/api/v1/advisory-revisions/{id}/draft")
	public DraftView save(@PathVariable("id") UUID id, @Valid @RequestBody SaveRequest body,
			HttpServletRequest request) {
		return draftService.save(id, new SaveCommand(body.content(), body.sourceInput(), body.reviewNote(),
				body.expectedRowVersion()), ActorContext.from(request));
	}

	public record DecisionRequest(@PositiveOrZero Integer expectedRowVersion, @Size(max = 1500) String reason) {

		DecisionCommand toCommand() {
			return new DecisionCommand(expectedRowVersion, reason);
		}
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/submit")
	public DraftView submit(@PathVariable("id") UUID id, @Valid @RequestBody DecisionRequest body,
			HttpServletRequest request) {
		return draftService.submit(id, body.toCommand(), ActorContext.from(request));
	}

	public record ApproveRequest(@PositiveOrZero Integer expectedRowVersion, boolean confirmConflict,
			@Size(max = 1500) String note) {
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/approve")
	public ApproveResult approve(@PathVariable("id") UUID id, @Valid @RequestBody ApproveRequest body,
			HttpServletRequest request) {
		return draftService.approve(id, new ApproveCommand(body.expectedRowVersion(), body.confirmConflict(),
				body.note()), ActorContext.from(request));
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/reject")
	public DraftView reject(@PathVariable("id") UUID id, @Valid @RequestBody DecisionRequest body,
			HttpServletRequest request) {
		return draftService.reject(id, body.toCommand(), ActorContext.from(request));
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/defer")
	public DraftView defer(@PathVariable("id") UUID id, @Valid @RequestBody DecisionRequest body,
			HttpServletRequest request) {
		return draftService.defer(id, body.toCommand(), ActorContext.from(request));
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/reopen")
	public DraftView reopen(@PathVariable("id") UUID id, @Valid @RequestBody DecisionRequest body,
			HttpServletRequest request) {
		return draftService.reopen(id, body.toCommand(), ActorContext.from(request));
	}

	public record LinkRequest(@PositiveOrZero Integer expectedRowVersion, UUID targetReceiptId) {
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/link")
	public DraftView link(@PathVariable("id") UUID id, @Valid @RequestBody LinkRequest body,
			HttpServletRequest request) {
		return draftService.link(id, new LinkCommand(body.expectedRowVersion(), body.targetReceiptId()),
				ActorContext.from(request));
	}

	@PostMapping("/api/v1/advisory-revisions/{id}/unlink")
	public DraftView unlink(@PathVariable("id") UUID id, @Valid @RequestBody DecisionRequest body,
			HttpServletRequest request) {
		return draftService.unlink(id, body.toCommand(), ActorContext.from(request));
	}

	/** 표준 제품 등록 요청: 원문 이름(별칭·편집본 연결 기준)과 등록할 표준 제품 정보(D-057). */
	public record ProductRequestBody(@Size(max = 300) String vendorRaw, @Size(max = 300) String productRaw,
			@Size(max = 300) String vendorName, @Size(max = 300) String productName,
			@Size(max = 40) String categoryCode, @Size(max = 40) String versionScheme,
			@Size(max = 40) String omittedComponent, @Size(max = 600) String cpe, @Size(max = 600) String purl,
			@Size(max = 1500) String note) {

		ProductInput proposal() {
			return new ProductInput(vendorName, productName, categoryCode, versionScheme, omittedComponent, cpe, purl);
		}
	}

	/** 표준 제품 등록 요청. 새로 만들면 201, 같은 처리 전 요청이 있으면 200(멱등). */
	@PostMapping("/api/v1/advisory-revisions/{id}/product-requests")
	public ResponseEntity<RequestCreated> requestProduct(@PathVariable("id") UUID id,
			@Valid @RequestBody ProductRequestBody body, HttpServletRequest request) {
		RequestCreated created = draftService.requestProduct(id, body.vendorRaw(), body.productRaw(), body.proposal(),
				body.note(), ActorContext.from(request));
		return ResponseEntity.status(created.created() ? HttpStatus.CREATED : HttpStatus.OK).body(created);
	}

	@PostMapping("/api/v1/advisories/{advisoryId}/corrections")
	@ResponseStatus(HttpStatus.CREATED)
	public CorrectionResult correction(@PathVariable("advisoryId") UUID advisoryId,
			@Valid @RequestBody VersionRequest body, HttpServletRequest request) {
		return draftService.createCorrection(advisoryId, new CorrectionCommand(body.expectedRowVersion()),
				ActorContext.from(request));
	}

}
