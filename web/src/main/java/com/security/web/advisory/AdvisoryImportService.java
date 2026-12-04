package com.security.web.advisory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.advisory.UploadBatchWrite;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryFileStore.StoredFile;
import com.security.web.advisory.AdvisoryFileStore.TempFile;
import com.security.web.advisory.AdvisoryImportModels.UploadBatchView;
import com.security.web.advisory.AdvisoryImportModels.UploadCommand;
import com.security.web.advisory.AdvisoryImportModels.UploadDetail;
import com.security.web.advisory.AdvisoryImportModels.UploadResult;
import com.security.web.advisory.WorkbookSummary.SheetSummary;
import com.security.web.security.ActorContext;
import com.security.web.setting.StorageSettingsService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공지 XLSX 업로드·분석(sub01 DEV-01-01, SCR-02, D-039).
 * <p>
 * 처리 순서(sub01 §6.2 "원본 파일 저장 성공 후 DB 수신 등록"):
 * <ol>
 * <li>입력 검사(기준월, 파일명·확장자, 비고). 같은 요청 키의 재요청이면 이전 결과를 돌려준다(D-027).</li>
 * <li>저장 위치 확인(시스템 설정). 없거나 쓸 수 없으면 503 STORAGE_UNAVAILABLE.</li>
 * <li>임시 파일로 받으며 크기·SHA-256 계산(20MB 상한).</li>
 * <li>같은 파일의 기존 업로드로 중복 판단(D-039-3). 같은 기준월이면 DUPLICATE 기록, 다른 기준월만 있으면 확인 요청(409).</li>
 * <li>새 업로드면 형식 검사·분석 후 최종 위치로 옮기고 upload_batch(RECEIVED)를 남긴다. 트랜잭션이 롤백되면 옮긴 파일을 지운다.</li>
 * <li>형식 검사에서 거부되면 파일을 저장하지 않고 upload_batch(FAILED, 거부 사유)를 별도 트랜잭션으로 남긴 뒤 400으로 답한다
 * (SCR-06 "파일 처리 오류를 추적", D-065). 같은 요청 키로 다시 보내면 같은 400을 돌려준다.</li>
 * </ol>
 * 같은 요청 키·같은 파일 판단은 트랜잭션 advisory lock으로 직렬화하고, DB 부분 유일 색인이 최종으로 막는다.
 * 공지 내용은 로그·감사에 남기지 않는다.
 */
@Service
public class AdvisoryImportService {

	static final String KIND = "ADVISORY";
	static final int RECENT_LIMIT_MAX = 50;
	/** sheet_summary JSON 상한(DB 제약 256KB보다 작게). 넘으면 헤더 후보를 줄인다. */
	static final int MAX_SUMMARY_CHARS = 200_000;

	private static final Logger log = LoggerFactory.getLogger(AdvisoryImportService.class);
	private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Seoul");
	private static final String LOCK_REQUEST = "upload-request:";
	private static final String LOCK_FILE = "upload-file:" + KIND + ":";

	private final UploadBatchMapper uploadBatchMapper;
	private final AdvisoryFileStore fileStore;
	private final AdvisoryWorkbookInspector inspector;
	private final StorageSettingsService storageSettingsService;
	private final AuditService auditService;
	private final UploadFailureRecorder failureRecorder;
	private final JsonMapper jsonMapper;

	public AdvisoryImportService(UploadBatchMapper uploadBatchMapper, AdvisoryFileStore fileStore,
			AdvisoryWorkbookInspector inspector, StorageSettingsService storageSettingsService,
			AuditService auditService, UploadFailureRecorder failureRecorder, JsonMapper jsonMapper) {
		this.uploadBatchMapper = uploadBatchMapper;
		this.fileStore = fileStore;
		this.inspector = inspector;
		this.storageSettingsService = storageSettingsService;
		this.auditService = auditService;
		this.failureRecorder = failureRecorder;
		this.jsonMapper = jsonMapper;
	}

	// ------------------------------------------------------------------ 업로드

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public UploadResult upload(UploadCommand command, MultipartFile file, ActorContext actor) {
		String reportMonth = command.reportMonth() == null ? null : command.reportMonth().strip();
		String note = UploadRules.note(command.note());
		String filename = file == null ? null : UploadRules.displayFilename(file.getOriginalFilename());
		List<FieldErrorItem> errors = new ArrayList<>();
		if (!UploadRules.isValidReportMonth(reportMonth, YearMonth.now(DISPLAY_ZONE))) {
			errors.add(new FieldErrorItem("reportMonth", "INVALID_MONTH",
					"기준월을 YYYY-MM 형식으로 입력해 주세요(2000-01부터 다음 달까지)."));
		}
		if (note == UploadRules.INVALID) {
			errors.add(new FieldErrorItem("note", "INVALID", "비고는 500자 이내로 입력해 주세요."));
		}
		if (file == null || file.isEmpty()) {
			errors.add(new FieldErrorItem("file", "REQUIRED", "파일을 선택해 주세요."));
		} else if (filename == null) {
			errors.add(fileError(WorkbookRejectedException.Reason.NOT_XLSX));
		} else if (file.getSize() > AdvisoryFileStore.MAX_BYTES) {
			errors.add(fileError(WorkbookRejectedException.Reason.TOO_LARGE));
		}
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "upload input rejected", errors);
		}

		uploadBatchMapper.lockTransaction(LOCK_REQUEST + command.requestKey());
		UploadBatchRow previous = uploadBatchMapper.selectByRequestKey(command.requestKey());
		if (previous != null) {
			if (!actor.userId().equals(previous.getCreatedBy())) {
				throw reject(actor, command.requestKey(), ErrorCode.DUPLICATE_REQUEST, "upload request key used by another user");
			}
			if ("FAILED".equals(previous.getStatus())) {
				throw failed(failureReasonOf(previous));
			}
			return toResult(previous, true);
		}

		Path root = storageSettingsService.requireRoot();
		TempFile temp = receive(root, file);
		boolean promoted = false;
		try {
			if (temp.size() == 0) {
				throw validation(WorkbookRejectedException.Reason.EMPTY_FILE);
			}
			uploadBatchMapper.lockTransaction(LOCK_FILE + temp.sha256());
			List<UploadRules.Existing> existing = uploadBatchMapper.selectActiveBySha256(KIND, temp.sha256()).stream()
					.map(row -> new UploadRules.Existing(row.getId(), row.getReportMonth()))
					.toList();
			UploadRules.Decision decision = UploadRules.decide(existing, reportMonth, command.confirmOtherMonth());
			switch (decision.kind()) {
				case DUPLICATE -> {
					return recordDuplicate(command, reportMonth, note, filename, temp, decision.duplicateOf(), actor);
				}
				case CONFIRM_OTHER_MONTH -> throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED,
						"same file exists for other report months",
						List.of(new FieldErrorItem("reportMonth", "SAME_FILE_OTHER_MONTH",
								"같은 파일이 다른 기준월(" + String.join(", ", decision.otherMonths())
										+ ")로 이미 업로드되어 있습니다. 이 기준월로도 올리려면 확인해 주세요.")));
				default -> {
					// 아래에서 새 업로드로 처리한다.
				}
			}

			WorkbookSummary summary;
			try {
				summary = inspector.inspect(temp.path());
			} catch (WorkbookRejectedException e) {
				throw recordFailure(command, reportMonth, note, filename, temp, e.reason(), actor);
			}
			StoredFile stored;
			try {
				stored = fileStore.promote(temp, root, reportMonth);
			} catch (IOException e) {
				log.error("Uploaded file could not be moved into storage", e);
				throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "promote failed");
			}
			promoted = true;
			deleteOnRollback(stored.path());

			UploadBatchWrite batch = newBatch(command, reportMonth, note, filename, temp, actor);
			batch.setStorageRoot(stored.root().toString());
			batch.setStorageKey(stored.key());
			batch.setStatus("RECEIVED");
			batch.setSheetSummary(encodeSummary(summary));
			expectOne(uploadBatchMapper.insert(batch), "insert upload batch");
			audit(actor, batch, null, summary.sheets().size());
			return toResult(load(batch.getId()), false);
		} finally {
			if (!promoted) {
				fileStore.deleteQuietly(temp.path());
			}
		}
	}

	private UploadResult recordDuplicate(UploadCommand command, String reportMonth, String note, String filename,
			TempFile temp, UUID duplicateOf, ActorContext actor) {
		UploadBatchWrite batch = newBatch(command, reportMonth, note, filename, temp, actor);
		batch.setStatus("DUPLICATE");
		batch.setDuplicateOf(duplicateOf);
		expectOne(uploadBatchMapper.insert(batch), "insert duplicate upload");
		audit(actor, batch, duplicateOf, 0);
		return toResult(load(batch.getId()), false);
	}

	// ------------------------------------------------------------------ 조회

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public UploadDetail get(UUID id) {
		UploadBatchRow row = load(id);
		UploadResult result = toResult(row, false);
		return new UploadDetail(result.batch(), result.duplicateOf(), result.sheets(), result.warnings());
	}

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public List<UploadBatchView> recent(int limit) {
		int size = Math.max(1, Math.min(limit, RECENT_LIMIT_MAX));
		return uploadBatchMapper.selectRecent(KIND, size).stream().map(AdvisoryImportService::toView).toList();
	}

	// ------------------------------------------------------------------ 내부

	private TempFile receive(Path root, MultipartFile file) {
		try (InputStream in = file.getInputStream()) {
			return fileStore.receive(root, in);
		} catch (AdvisoryFileStore.TooLargeException e) {
			throw validation(WorkbookRejectedException.Reason.TOO_LARGE);
		} catch (IOException e) {
			log.error("Uploaded file could not be written to storage", e);
			throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "receive failed");
		}
	}

	/**
	 * 형식 검사에서 거부된 업로드를 FAILED로 남기고 돌려줄 400을 만든다. 기록에 실패해도 업로드 거부 응답은 그대로 준다
	 * (기록 실패가 사용자 응답을 바꾸지 않게 하고, 원인은 로그로 남긴다).
	 */
	private BusinessException recordFailure(UploadCommand command, String reportMonth, String note, String filename,
			TempFile temp, WorkbookRejectedException.Reason reason, ActorContext actor) {
		UploadBatchWrite batch = newBatch(command, reportMonth, note, filename, temp, actor);
		batch.setStatus("FAILED");
		batch.setFailureReason(reason.name());
		try {
			failureRecorder.record(batch, actor);
		} catch (RuntimeException e) {
			log.error("Rejected upload could not be recorded as FAILED", e);
			return validation(reason);
		}
		return failed(reason);
	}

	private static WorkbookRejectedException.Reason failureReasonOf(UploadBatchRow row) {
		try {
			return WorkbookRejectedException.Reason.valueOf(row.getFailureReason());
		} catch (IllegalArgumentException | NullPointerException e) {
			return WorkbookRejectedException.Reason.UNREADABLE;
		}
	}

	private static UploadBatchWrite newBatch(UploadCommand command, String reportMonth, String note, String filename,
			TempFile temp, ActorContext actor) {
		UploadBatchWrite batch = new UploadBatchWrite();
		batch.setKind(KIND);
		batch.setReportMonth(reportMonth);
		batch.setOriginalFilename(filename);
		batch.setFileSize(temp.size());
		batch.setFileSha256(temp.sha256());
		batch.setNote(note);
		batch.setRequestKey(command.requestKey());
		batch.setActorId(actor.userId());
		return batch;
	}

	private void audit(ActorContext actor, UploadBatchWrite batch, UUID duplicateOf, int sheetCount) {
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.IMPORT_UPLOAD, AuditObjectType.UPLOAD_BATCH,
				AuditOutcome.SUCCESS))
				.objectId(batch.getId())
				.requestKey(batch.getRequestKey())
				.detail(AuditDetail.builder()
						.put("kind", KIND)
						.put("reportMonth", batch.getReportMonth())
						.put("status", batch.getStatus())
						.put("fileSize", batch.getFileSize())
						.put("sheetCount", sheetCount)
						.put("duplicateOf", duplicateOf)
						.build())
				.build());
	}

	/** 롤백되면 이미 옮긴 파일을 지운다(DB 기록 없는 파일이 남지 않게). */
	private void deleteOnRollback(Path path) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status != STATUS_COMMITTED) {
					fileStore.deleteQuietly(path);
				}
			}
		});
	}

	/** 분석 결과 JSON. 상한을 넘으면 헤더 후보를 시트당 1개, 그래도 넘으면 0개로 줄인다. */
	private JsonbValue encodeSummary(WorkbookSummary summary) {
		String json = jsonMapper.writeValueAsString(summary);
		if (json.length() > MAX_SUMMARY_CHARS) {
			json = jsonMapper.writeValueAsString(limitCandidates(summary, 1));
		}
		if (json.length() > MAX_SUMMARY_CHARS) {
			json = jsonMapper.writeValueAsString(limitCandidates(summary, 0));
		}
		return new JsonbValue(json);
	}

	private static WorkbookSummary limitCandidates(WorkbookSummary summary, int max) {
		List<SheetSummary> sheets = summary.sheets().stream()
				.map(sheet -> new SheetSummary(sheet.index(), sheet.name(), sheet.hidden(), sheet.rowCount(),
						sheet.columnCount(), sheet.headerCandidates().stream().limit(max).toList()))
				.toList();
		return new WorkbookSummary(sheets, summary.warnings());
	}

	private WorkbookSummary decodeSummary(JsonbValue value) {
		if (value == null) {
			return new WorkbookSummary(List.of());
		}
		try {
			return jsonMapper.readValue(value.json(), WorkbookSummary.class);
		} catch (JacksonException e) {
			log.warn("Stored sheet summary could not be read");
			return new WorkbookSummary(List.of());
		}
	}

	private UploadResult toResult(UploadBatchRow row, boolean replayed) {
		UploadBatchView duplicateOf = null;
		if (row.getDuplicateOf() != null) {
			UploadBatchRow original = uploadBatchMapper.selectById(row.getDuplicateOf());
			duplicateOf = original == null ? null : toView(original);
		}
		WorkbookSummary summary = decodeSummary(row.getSheetSummary());
		return new UploadResult(toView(row), duplicateOf, summary.sheets(), replayed, summary.warnings());
	}

	private UploadBatchRow load(UUID id) {
		UploadBatchRow row = uploadBatchMapper.selectById(id);
		if (row == null || !KIND.equals(row.getKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "upload batch");
		}
		return row;
	}

	static UploadBatchView toView(UploadBatchRow row) {
		return new UploadBatchView(row.getId(), row.getReportMonth(), row.getOriginalFilename(), row.getFileSize(),
				row.getFileSha256(), row.getStatus(), row.getDuplicateOf(), row.getNote(), row.getCreatedAt(),
				row.getCreatedByLogin(), row.getFailureReason());
	}

	private static FieldErrorItem fileError(WorkbookRejectedException.Reason reason) {
		return new FieldErrorItem("file", reason.name(), reason.message());
	}

	private static BusinessException validation(WorkbookRejectedException.Reason reason) {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, "upload file rejected: " + reason,
				List.of(fileError(reason)));
	}

	/** FAILED로 기록한 거부. 메시지에 이력에 남겼음을 덧붙인다. */
	private static BusinessException failed(WorkbookRejectedException.Reason reason) {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, "upload file rejected and recorded: " + reason,
				List.of(new FieldErrorItem("file", reason.name(), reason.message() + " 업로드 이력에 실패로 기록했습니다.")));
	}

	private BusinessException reject(ActorContext actor, String requestKey, ErrorCode code, String logDetail) {
		try {
			auditService.recordIndependently(actor.audit(AuditEntry.builder(AuditAction.IMPORT_UPLOAD,
					AuditObjectType.UPLOAD_BATCH, AuditOutcome.FAILURE))
					.requestKey(requestKey)
					.detail(AuditDetail.builder().put("code", code.name()).build())
					.build());
		} catch (RuntimeException e) {
			log.error("Rejected upload could not be recorded", e);
		}
		return new BusinessException(code, logDetail);
	}

	private static void expectOne(int affected, String operation) {
		if (affected != 1) {
			throw new IllegalStateException(operation + " affected " + affected + " rows");
		}
	}

}
