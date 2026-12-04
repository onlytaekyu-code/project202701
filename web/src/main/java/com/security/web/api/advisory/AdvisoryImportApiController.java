package com.security.web.api.advisory;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.security.common.api.PageResponse;
import com.security.web.advisory.AdvisoryHistoryModels.DownloadFile;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryDetail;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryItem;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryQuery;
import com.security.web.advisory.AdvisoryHistoryModels.ReceiptDetail;
import com.security.web.advisory.AdvisoryHistoryModels.ReceiptItem;
import com.security.web.advisory.AdvisoryHistoryService;
import com.security.web.advisory.AdvisoryImportModels.UploadBatchView;
import com.security.web.advisory.AdvisoryImportModels.UploadCommand;
import com.security.web.advisory.AdvisoryImportModels.UploadDetail;
import com.security.web.advisory.AdvisoryImportModels.UploadResult;
import com.security.web.advisory.AdvisoryImportService;
import com.security.web.advisory.AdvisoryMappingModels.CommitCommand;
import com.security.web.advisory.AdvisoryMappingModels.CommitResult;
import com.security.web.advisory.AdvisoryMappingModels.HeaderView;
import com.security.web.advisory.AdvisoryMappingModels.MappingState;
import com.security.web.advisory.AdvisoryMappingModels.PreviewCommand;
import com.security.web.advisory.AdvisoryMappingModels.PreviewResult;
import com.security.web.advisory.AdvisoryMappingService;
import com.security.web.api.validation.RequestKey;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 공지 파일 업로드 API(sub01 SCR-02, DEV-01-01).
 * <ul>
 * <li>POST /api/v1/advisory-imports (multipart): 업로드·분석. 새 업로드 201, DUPLICATE 기록·같은 요청 키 재요청 200.
 * 같은 파일이 다른 기준월로만 있으면 409 CONFIRMATION_REQUIRED(확인 후 confirmOtherMonth=true로 다시 보낸다).</li>
 * <li>GET /api/v1/advisory-imports/recent: 최근 업로드(최대 50건)</li>
 * <li>GET /api/v1/advisory-imports/{id}: 업로드 기록과 분석 결과</li>
 * <li>GET /api/v1/advisory-imports/{id}/mapping: 매핑·미리보기·확정 상태(revision 포함)</li>
 * <li>GET /api/v1/advisory-imports/{id}/headers?sheetIndex=&amp;headerRow=: 헤더 열과 제안 매핑(SCR-03)</li>
 * <li>PUT /api/v1/advisory-imports/{id}/mapping: 매핑 저장·미리보기(expectedRevision). 수신 행은 저장하지 않는다</li>
 * <li>POST /api/v1/advisory-imports/{id}/commit: 확정 적재(미리보기 revision, 요청 키). 새로 적재 201, 같은 요청 키 재요청 200</li>
 * <li>GET /api/v1/advisory-imports?from=&amp;to=&amp;reportMonth=&amp;status=&amp;q=&amp;source=&amp;page=&amp;size=: 업로드 이력(SCR-06)</li>
 * <li>GET /api/v1/advisory-imports/{id}/summary: 이력 상세(건수, 중복 시도 묶음)</li>
 * <li>GET /api/v1/advisory-imports/{id}/receipts?filter=&amp;page=&amp;size=: 수신 행(처리 결과·제외 사유)</li>
 * <li>GET /api/v1/advisory-imports/{id}/file: 원본 내려받기(작업자 이상, 감사)</li>
 * </ul>
 * 권한은 서비스 메서드 보안이 검사한다(업로드 OPERATOR, 조회 VIEWER). 파일 크기 상한은 서버 업로드 설정(20MB)과
 * 서비스 검사로 이중 적용한다. 응답에 저장 위치·저장 키를 넣지 않는다.
 */
@RestController
@RequestMapping("/api/v1/advisory-imports")
public class AdvisoryImportApiController {

	private final AdvisoryImportService advisoryImportService;
	private final AdvisoryMappingService advisoryMappingService;
	private final AdvisoryHistoryService advisoryHistoryService;

	public AdvisoryImportApiController(AdvisoryImportService advisoryImportService,
			AdvisoryMappingService advisoryMappingService, AdvisoryHistoryService advisoryHistoryService) {
		this.advisoryImportService = advisoryImportService;
		this.advisoryMappingService = advisoryMappingService;
		this.advisoryHistoryService = advisoryHistoryService;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<UploadResult> upload(
			@RequestPart(name = "file", required = false) MultipartFile file,
			@RequestParam(name = "reportMonth", required = false) @Size(max = 20) String reportMonth,
			@RequestParam(name = "note", required = false) @Size(max = 2000) String note,
			@RequestParam(name = "requestKey") @RequestKey String requestKey,
			@RequestParam(name = "confirmOtherMonth", defaultValue = "false") boolean confirmOtherMonth,
			HttpServletRequest request) {
		UploadResult result = advisoryImportService.upload(
				new UploadCommand(reportMonth, note, requestKey, confirmOtherMonth), file, ActorContext.from(request));
		boolean created = !result.replayed() && "RECEIVED".equals(result.batch().status());
		return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

	@GetMapping("/recent")
	public List<UploadBatchView> recent(
			@RequestParam(name = "limit", defaultValue = "10") @Min(1) @Max(50) int limit) {
		return advisoryImportService.recent(limit);
	}

	@GetMapping("/{id}")
	public UploadDetail get(@PathVariable("id") UUID id) {
		return advisoryImportService.get(id);
	}

	@GetMapping("/{id}/mapping")
	public MappingState mappingState(@PathVariable("id") UUID id) {
		return advisoryMappingService.state(id);
	}

	@GetMapping("/{id}/headers")
	public HeaderView headers(@PathVariable("id") UUID id,
			@RequestParam(name = "sheetIndex") @Min(0) @Max(19) int sheetIndex,
			@RequestParam(name = "headerRow") @Min(1) @Max(30) int headerRow) {
		return advisoryMappingService.headers(id, sheetIndex, headerRow);
	}

	@PutMapping("/{id}/mapping")
	public PreviewResult preview(@PathVariable("id") UUID id, @Valid @RequestBody PreviewRequest body,
			HttpServletRequest request) {
		return advisoryMappingService.preview(id, new PreviewCommand(body.sheetIndex(), body.headerRow(),
				body.fieldMap(), body.saveTemplate(), body.expectedRevision()), ActorContext.from(request));
	}

	@PostMapping("/{id}/commit")
	public ResponseEntity<CommitResult> commit(@PathVariable("id") UUID id, @Valid @RequestBody CommitRequest body,
			HttpServletRequest request) {
		CommitResult result = advisoryMappingService.commit(id,
				new CommitCommand(body.expectedRevision(), body.requestKey()), ActorContext.from(request));
		return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
	}

	@GetMapping
	public PageResponse<HistoryItem> history(
			@RequestParam(name = "from", required = false) @Size(max = 20) String from,
			@RequestParam(name = "to", required = false) @Size(max = 20) String to,
			@RequestParam(name = "reportMonth", required = false) @Size(max = 20) String reportMonth,
			@RequestParam(name = "status", required = false) @Size(max = 20) String status,
			@RequestParam(name = "q", required = false) @Size(max = 200) String q,
			@RequestParam(name = "source", required = false) @Size(max = 200) String source,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size,
			@RequestParam(name = "sort", required = false) @Size(max = 40) String sort) {
		return advisoryHistoryService.search(
				new HistoryQuery(from, to, reportMonth, status, q, source, page, size, sort));
	}

	@GetMapping("/{id}/summary")
	public HistoryDetail summary(@PathVariable("id") UUID id) {
		return advisoryHistoryService.detail(id);
	}

	@GetMapping("/{id}/receipts")
	public PageResponse<ReceiptItem> receipts(@PathVariable("id") UUID id,
			@RequestParam(name = "filter", required = false) @Size(max = 20) String filter,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return advisoryHistoryService.receipts(id, filter, page, size);
	}

	@GetMapping("/{id}/receipts/{receiptId}")
	public ReceiptDetail receipt(@PathVariable("id") UUID id, @PathVariable("receiptId") UUID receiptId) {
		return advisoryHistoryService.receipt(id, receiptId);
	}

	/** 원본 내려받기. 파일명은 표시용 원본 파일명(UTF-8 인코딩), 캐시하지 않는다. */
	@GetMapping("/{id}/file")
	public ResponseEntity<Resource> file(@PathVariable("id") UUID id, HttpServletRequest request) {
		DownloadFile file = advisoryHistoryService.download(id, ActorContext.from(request));
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.contentLength(file.size())
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename(file.filename(), StandardCharsets.UTF_8)
						.build()
						.toString())
				.body(new FileSystemResource(file.path()));
	}

	/**
	 * 미리보기 요청. fieldMap은 표준 필드 이름(예: title) -> 열 번호(1부터). 검증은 서비스가 한다.
	 */
	public record PreviewRequest(
			@NotNull @Min(0) @Max(19) Integer sheetIndex,
			@NotNull @Min(1) @Max(30) Integer headerRow,
			@NotNull @Size(max = 20) Map<String, Integer> fieldMap,
			boolean saveTemplate,
			@NotNull @PositiveOrZero Long expectedRevision) {
	}

	/** 확정 적재 요청. */
	public record CommitRequest(
			@NotNull @PositiveOrZero Long expectedRevision,
			@RequestKey String requestKey) {
	}

}
