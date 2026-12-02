package com.security.web.advisory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.AdvisoryReceiptMapper;
import com.security.persistence.advisory.AdvisoryReceiptRow;
import com.security.persistence.advisory.ImportMappingMapper;
import com.security.persistence.advisory.ImportMappingRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryHistoryModels.DownloadFile;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryDetail;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryItem;
import com.security.web.advisory.AdvisoryHistoryModels.HistoryQuery;
import com.security.web.advisory.AdvisoryHistoryModels.ReceiptItem;
import com.security.web.advisory.AdvisoryImportModels.UploadBatchView;
import com.security.web.advisory.AdvisoryMappingModels.PreviewCounts;
import com.security.web.security.ActorContext;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공지 업로드 이력(sub01 DEV-01-03, SCR-06, D-044).
 * <ul>
 * <li>목록·상세·수신 행은 조회자 이상. 실패·제외 행과 사유, 같은 파일의 중복 시도를 볼 수 있다(TC-03, TC-05).</li>
 * <li>원본 내려받기는 작업자 이상. 저장 키로만 파일을 찾고(경로 입력 없음) SHA-256을 확인한 뒤 보내며, 매번 감사를 남긴다.</li>
 * </ul>
 */
@Service
public class AdvisoryHistoryService {

	static final String KIND = AdvisoryImportService.KIND;
	static final int MAX_DUPLICATES = 100;

	private static final Logger log = LoggerFactory.getLogger(AdvisoryHistoryService.class);

	private final UploadBatchMapper uploadBatchMapper;
	private final AdvisoryReceiptMapper advisoryReceiptMapper;
	private final ImportMappingMapper importMappingMapper;
	private final AdvisoryFileStore fileStore;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public AdvisoryHistoryService(UploadBatchMapper uploadBatchMapper, AdvisoryReceiptMapper advisoryReceiptMapper,
			ImportMappingMapper importMappingMapper, AdvisoryFileStore fileStore, AuditService auditService,
			JsonMapper jsonMapper) {
		this.uploadBatchMapper = uploadBatchMapper;
		this.advisoryReceiptMapper = advisoryReceiptMapper;
		this.importMappingMapper = importMappingMapper;
		this.fileStore = fileStore;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public PageResponse<HistoryItem> search(HistoryQuery query) {
		HistoryRules.Parsed parsed = HistoryRules.parse(KIND, query);
		if (!parsed.errors().isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "history query rejected", parsed.errors());
		}
		long total = uploadBatchMapper.countHistory(parsed.criteria());
		List<HistoryItem> items = uploadBatchMapper.selectHistory(parsed.criteria()).stream()
				.map(row -> new HistoryItem(AdvisoryImportService.toView(row), decodeCounts(row.getPreviewSummary()),
						row.getCommittedAt()))
				.toList();
		return new PageResponse<>(items, total, parsed.page(), parsed.size(), uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public HistoryDetail detail(UUID id) {
		UploadBatchRow row = load(id);
		UploadBatchView duplicateOf = null;
		if (row.getDuplicateOf() != null) {
			UploadBatchRow original = uploadBatchMapper.selectById(row.getDuplicateOf());
			duplicateOf = original == null ? null : AdvisoryImportService.toView(original);
		}
		List<UploadBatchView> duplicates = uploadBatchMapper.selectDuplicatesOf(id, MAX_DUPLICATES).stream()
				.map(AdvisoryImportService::toView)
				.toList();
		Integer mappingVersion = null;
		if (row.getImportMappingId() != null) {
			ImportMappingRow template = importMappingMapper.selectById(row.getImportMappingId());
			mappingVersion = template == null ? null : template.getVersion();
		}
		return new HistoryDetail(AdvisoryImportService.toView(row), decodeCounts(row.getPreviewSummary()),
				sheetName(row), row.getHeaderRow(), mappingVersion, row.getCommittedAt(), duplicateOf, duplicates,
				row.getStorageKey() != null);
	}

	/**
	 * 수신 행 목록.
	 *
	 * @param filter RECEIVED, CANDIDATE, EXCLUDED, WARNING(경고 있는 행) 또는 null(전체)
	 */
	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public PageResponse<ReceiptItem> receipts(UUID id, String filter, Integer page, Integer size) {
		load(id);
		List<FieldErrorItem> errors = new ArrayList<>();
		String value = HistoryRules.receiptFilter(filter, errors);
		int pageNumber = HistoryRules.page(page, errors);
		int pageSize = HistoryRules.size(size, errors);
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "receipt query rejected", errors);
		}
		boolean warningOnly = "WARNING".equals(value);
		String status = warningOnly ? null : value;
		long total = advisoryReceiptMapper.countReceipts(id, status, warningOnly);
		List<ReceiptItem> items = advisoryReceiptMapper
				.selectReceipts(id, status, warningOnly, pageSize, (long) pageNumber * pageSize).stream()
				.map(this::toItem)
				.toList();
		return new PageResponse<>(items, total, pageNumber, pageSize, uploadBatchMapper.selectNow());
	}

	/** 원본 내려받기 준비: 파일 확인과 감사. 파일 전송은 컨트롤러가 한다. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public DownloadFile download(UUID id, ActorContext actor) {
		UploadBatchRow row = load(id);
		if (row.getStorageKey() == null || row.getStorageRoot() == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "no stored file for batch");
		}
		Path path;
		try {
			path = fileStore.resolve(Path.of(row.getStorageRoot()), row.getStorageKey());
		} catch (RuntimeException e) {
			log.error("Stored file key is invalid: batch={}", id);
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "invalid storage key");
		}
		long size;
		try {
			if (!Files.isRegularFile(path)) {
				log.error("Stored upload file is missing: batch={}", id);
				throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "stored file missing");
			}
			if (!row.getFileSha256().equals(fileStore.sha256(path))) {
				log.error("Stored upload file changed after upload: batch={}", id);
				throw new BusinessException(ErrorCode.STATE_CONFLICT, "stored file hash mismatch");
			}
			size = Files.size(path);
		} catch (IOException e) {
			log.error("Stored upload file could not be read: batch={}", id, e);
			throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "stored file unreadable");
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.IMPORT_FILE_DOWNLOAD,
				AuditObjectType.UPLOAD_BATCH, AuditOutcome.SUCCESS))
				.objectId(id)
				.detail(AuditDetail.builder()
						.put("reportMonth", row.getReportMonth())
						.put("fileSize", size)
						.build())
				.build());
		return new DownloadFile(path, HistoryRules.downloadFilename(row.getOriginalFilename(), row.getReportMonth()),
				size);
	}

	// ------------------------------------------------------------------ 내부

	private UploadBatchRow load(UUID id) {
		UploadBatchRow row = uploadBatchMapper.selectById(id);
		if (row == null || !KIND.equals(row.getKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "upload batch");
		}
		return row;
	}

	private ReceiptItem toItem(AdvisoryReceiptRow row) {
		return new ReceiptItem(row.getSheetName(), row.getRowNo(), row.getStatus(), row.getExclusionReason(),
				decodeWarnings(row.getWarnings()),
				AdvisoryMappingService.truncate(row.getSource(), AdvisoryMappingService.PREVIEW_SOURCE),
				AdvisoryMappingService.truncate(row.getTitle(), AdvisoryMappingService.PREVIEW_TEXT),
				AdvisoryMappingService.truncate(row.getContent(), AdvisoryMappingService.PREVIEW_TEXT),
				AdvisoryMappingService.truncate(row.getRegisteredRaw(), AdvisoryMappingService.PREVIEW_DATE));
	}

	private String sheetName(UploadBatchRow row) {
		if (row.getSheetIndex() == null || row.getSheetSummary() == null) {
			return null;
		}
		try {
			return jsonMapper.readValue(row.getSheetSummary().json(), WorkbookSummary.class).sheets().stream()
					.filter(sheet -> sheet.index() == row.getSheetIndex())
					.map(WorkbookSummary.SheetSummary::name)
					.findFirst()
					.orElse(null);
		} catch (JacksonException e) {
			return null;
		}
	}

	private PreviewCounts decodeCounts(JsonbValue value) {
		if (value == null) {
			return null;
		}
		try {
			return jsonMapper.readValue(value.json(), PreviewCounts.class);
		} catch (JacksonException e) {
			log.warn("Stored preview summary could not be read");
			return null;
		}
	}

	private List<String> decodeWarnings(JsonbValue value) {
		if (value == null) {
			return List.of();
		}
		try {
			Object parsed = jsonMapper.readValue(value.json(), Object.class);
			if (parsed instanceof List<?> list) {
				return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
			}
		} catch (JacksonException e) {
			log.warn("Stored receipt warnings could not be read");
		}
		return List.of();
	}

}
