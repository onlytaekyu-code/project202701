package com.security.web.advisory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import org.apache.poi.ss.util.CellReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.AdvisoryReceiptMapper;
import com.security.persistence.advisory.AdvisoryReceiptWrite;
import com.security.persistence.advisory.ImportMappingMapper;
import com.security.persistence.advisory.ImportMappingRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.advisory.AdvisoryMappingModels.CommitCommand;
import com.security.web.advisory.AdvisoryMappingModels.CommitResult;
import com.security.web.advisory.AdvisoryMappingModels.HeaderColumn;
import com.security.web.advisory.AdvisoryMappingModels.HeaderView;
import com.security.web.advisory.AdvisoryMappingModels.MappingState;
import com.security.web.advisory.AdvisoryMappingModels.PreviewCommand;
import com.security.web.advisory.AdvisoryMappingModels.PreviewCounts;
import com.security.web.advisory.AdvisoryMappingModels.PreviewResult;
import com.security.web.advisory.AdvisoryMappingModels.PreviewRow;
import com.security.web.advisory.AdvisoryMappingModels.TemplateView;
import com.security.web.advisory.ReceiptClassifier.ClassifiedRow;
import com.security.web.security.ActorContext;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공지 필드 매핑·미리보기·확정 적재(sub01 DEV-01-02, SCR-03, D-042).
 * <ul>
 * <li>업로드 1건 = 공지 시트 1개(사용자 확인). 시트·헤더 행·표준 필드별 열을 고른다.</li>
 * <li>미리보기는 수신 행을 저장하지 않는다(sub01 §6.2 "미리보기는 운영 DB 변경 금지"). 매핑과 건수 요약만 업로드 기록에 두고
 * revision을 올린다.</li>
 * <li>확정은 미리보기 revision을 확인하고(TC-17: 그 사이 다른 담당자가 미리보기를 바꾸면 409), 저장 파일을 다시 읽어 같은 규칙으로
 * 수신 행 전체를 한 트랜잭션에 저장한다. 같은 요청 키의 재요청은 이전 결과를 돌려준다(D-027).</li>
 * <li>저장 파일은 매번 SHA-256을 확인한다(업로드 후 파일이 바뀌었으면 처리하지 않음).</li>
 * <li>양식 저장을 고르면 헤더 지문별 매핑을 새 버전으로 저장한다. 같은 매핑이면 기존 버전을 쓴다.</li>
 * </ul>
 * 공지 내용은 로그·감사에 남기지 않는다.
 */
@Service
public class AdvisoryMappingService {

	static final String KIND = AdvisoryImportService.KIND;
	static final int INSERT_CHUNK = 200;
	/** 수신 행 하나의 원본 셀 JSON 상한(DB 제약 1MB보다 작게). */
	static final int MAX_RAW_CELLS_CHARS = 900_000;
	static final int PREVIEW_SOURCE = 60;
	static final int PREVIEW_TEXT = 120;
	static final int PREVIEW_DATE = 40;

	private static final Logger log = LoggerFactory.getLogger(AdvisoryMappingService.class);
	private static final List<String> MAPPABLE = List.of("RECEIVED", "MAPPED", "PREVIEWED");

	private final UploadBatchMapper uploadBatchMapper;
	private final ImportMappingMapper importMappingMapper;
	private final AdvisoryReceiptMapper advisoryReceiptMapper;
	private final AdvisoryFileStore fileStore;
	private final AdvisoryRowReader rowReader;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public AdvisoryMappingService(UploadBatchMapper uploadBatchMapper, ImportMappingMapper importMappingMapper,
			AdvisoryReceiptMapper advisoryReceiptMapper, AdvisoryFileStore fileStore, AdvisoryRowReader rowReader,
			AuditService auditService, JsonMapper jsonMapper) {
		this.uploadBatchMapper = uploadBatchMapper;
		this.importMappingMapper = importMappingMapper;
		this.advisoryReceiptMapper = advisoryReceiptMapper;
		this.fileStore = fileStore;
		this.rowReader = rowReader;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	// ------------------------------------------------------------------ 조회

	/** 업로드 기록의 매핑·미리보기·확정 상태(화면 복원용). */
	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public MappingState state(UUID id) {
		UploadBatchRow row = load(id);
		return new MappingState(row.getRevision(), row.getSheetIndex(), row.getHeaderRow(),
				decodeFieldMap(row.getFieldMap()), row.isSaveTemplate(), decodeCounts(row.getPreviewSummary()),
				row.getCommittedAt());
	}

	/** 시트·헤더 행의 헤더 열과 제안 매핑. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional(readOnly = true)
	public HeaderView headers(UUID id, int sheetIndex, int headerRow) {
		UploadBatchRow row = load(id);
		if (!MAPPABLE.contains(row.getStatus())) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "batch not mappable: " + row.getStatus());
		}
		checkHeaderRow(headerRow);
		SheetData data = readSheet(row, sheetIndex, headerRow);
		if (data.headerCells().isEmpty()) {
			throw headerRowEmpty();
		}
		String fingerprint = FieldMapping.headerFingerprint(data.headerCells());
		ImportMappingRow template = importMappingMapper.selectActive(KIND, fingerprint);
		int lastColumn = data.columnCount();
		List<HeaderColumn> columns = new ArrayList<>(lastColumn);
		FieldMapping.AliasSuggestion alias = FieldMapping.suggestByAlias(data.headerCells());
		for (int column = 1; column <= lastColumn; column++) {
			String text = "";
			String field = null;
			for (SheetData.Cell cell : data.headerCells()) {
				if (cell.column() == column) {
					text = HeaderText.display(cell.text());
					AdvisoryField match = AdvisoryField.fromHeader(cell.text());
					if (match != null) {
						field = match.key();
					}
				}
			}
			columns.add(new HeaderColumn(column, CellReference.convertNumToColString(column - 1), text, field,
					data.hiddenColumns().contains(column)));
		}
		Map<String, Integer> suggested;
		if (fingerprint.equals(row.getHeaderFingerprint()) && Objects.equals(row.getSheetIndex(), sheetIndex)
				&& Objects.equals(row.getHeaderRow(), headerRow) && row.getFieldMap() != null) {
			suggested = decodeFieldMap(row.getFieldMap());
		} else if (template != null) {
			suggested = decodeFieldMap(template.getFieldMap());
		} else {
			suggested = alias.suggested();
		}
		return new HeaderView(sheetIndex, data.sheetName(), headerRow, columns, fingerprint,
				template == null ? null : new TemplateView(template.getId(), template.getVersion()), suggested,
				data.rows().size(), alias.warnings());
	}

	// ------------------------------------------------------------------ 미리보기

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public PreviewResult preview(UUID id, PreviewCommand command, ActorContext actor) {
		UploadBatchRow batch = lock(id);
		if (!MAPPABLE.contains(batch.getStatus())) {
			throw reject(actor, AuditAction.IMPORT_PREVIEW, id, null, ErrorCode.STATE_CONFLICT,
					"batch not mappable: " + batch.getStatus());
		}
		if (command.expectedRevision() != batch.getRevision()) {
			throw reject(actor, AuditAction.IMPORT_PREVIEW, id, null, ErrorCode.REVISION_CONFLICT,
					"upload batch revision mismatch");
		}
		checkHeaderRow(command.headerRow());
		SheetData data = readSheet(batch, command.sheetIndex(), command.headerRow());
		List<FieldErrorItem> errors = new ArrayList<>();
		if (data.headerCells().isEmpty()) {
			throw headerRowEmpty();
		}
		FieldMapping mapping = FieldMapping.validate(command.sheetIndex(), command.headerRow(), command.fieldMap(),
				data.columnCount(), errors);
		if (data.rows().isEmpty()) {
			errors.add(new FieldErrorItem("headerRow", "NO_DATA_ROWS", "헤더 행 아래에 값이 있는 행이 없습니다."));
		}
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "mapping rejected", errors);
		}
		List<ClassifiedRow> classified = classifyAll(data, mapping);
		PreviewCounts counts = count(classified, data.emptyRows(), mapping);
		String fingerprint = FieldMapping.headerFingerprint(data.headerCells());
		int updated = uploadBatchMapper.updatePreview(id, command.expectedRevision(), command.sheetIndex(),
				command.headerRow(), toJson(mapping.toKeyMap()), fingerprint, command.saveTemplate(), toJson(counts),
				actor.userId());
		if (updated != 1) {
			throw reject(actor, AuditAction.IMPORT_PREVIEW, id, null, ErrorCode.REVISION_CONFLICT, "preview update lost");
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.IMPORT_PREVIEW, AuditObjectType.UPLOAD_BATCH,
				AuditOutcome.SUCCESS))
				.objectId(id)
				.detail(AuditDetail.builder()
						.put("sheetIndex", command.sheetIndex())
						.put("headerRow", command.headerRow())
						.put("mappedFields", mapping.columns().size())
						.put("received", counts.received())
						.put("candidate", counts.candidate())
						.put("excluded", counts.excluded())
						.put("saveTemplate", command.saveTemplate())
						.build())
				.build());
		List<PreviewRow> rows = classified.stream().map(AdvisoryMappingService::toPreviewRow).toList();
		return new PreviewResult(id, batch.getRevision() + 1, data.sheetName(), counts, rows);
	}

	// ------------------------------------------------------------------ 확정 적재

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public CommitResult commit(UUID id, CommitCommand command, ActorContext actor) {
		UploadBatchRow batch = lock(id);
		if ("COMMITTED".equals(batch.getStatus())) {
			if (command.requestKey().equals(batch.getCommitRequestKey()) && actor.userId().equals(batch.getCommittedBy())) {
				return committedResult(batch, true);
			}
			throw reject(actor, AuditAction.IMPORT_COMMIT, id, command.requestKey(), ErrorCode.STATE_CONFLICT,
					"batch already committed");
		}
		if (!"PREVIEWED".equals(batch.getStatus())) {
			throw reject(actor, AuditAction.IMPORT_COMMIT, id, command.requestKey(), ErrorCode.STATE_CONFLICT,
					"batch not previewed: " + batch.getStatus());
		}
		if (command.expectedRevision() != batch.getRevision()) {
			throw reject(actor, AuditAction.IMPORT_COMMIT, id, command.requestKey(), ErrorCode.REVISION_CONFLICT,
					"preview revision mismatch");
		}
		SheetData data = readSheet(batch, batch.getSheetIndex(), batch.getHeaderRow());
		String fingerprint = FieldMapping.headerFingerprint(data.headerCells());
		List<FieldErrorItem> errors = new ArrayList<>();
		FieldMapping mapping = FieldMapping.validate(batch.getSheetIndex(), batch.getHeaderRow(),
				decodeFieldMap(batch.getFieldMap()), data.columnCount(), errors);
		if (mapping == null || !fingerprint.equals(batch.getHeaderFingerprint())) {
			log.error("Stored mapping no longer matches the stored file: batch={}", id);
			throw reject(actor, AuditAction.IMPORT_COMMIT, id, command.requestKey(), ErrorCode.STATE_CONFLICT,
					"stored mapping mismatch");
		}
		List<ClassifiedRow> classified = classifyAll(data, mapping);
		PreviewCounts counts = count(classified, data.emptyRows(), mapping);

		List<AdvisoryReceiptWrite> receipts = classified.stream()
				.map(row -> toReceipt(row, data))
				.toList();
		int inserted = 0;
		for (int from = 0; from < receipts.size(); from += INSERT_CHUNK) {
			List<AdvisoryReceiptWrite> chunk = receipts.subList(from, Math.min(from + INSERT_CHUNK, receipts.size()));
			inserted += advisoryReceiptMapper.insertAll(id, actor.userId(), chunk);
		}
		if (inserted != receipts.size()) {
			throw new IllegalStateException("receipt insert count mismatch: " + inserted + "/" + receipts.size());
		}
		Template template = resolveTemplate(batch, mapping, fingerprint, data, actor);
		if (uploadBatchMapper.updateCommitted(id, command.expectedRevision(), template == null ? null : template.id(),
				command.requestKey(), toJson(counts), actor.userId()) != 1) {
			throw reject(actor, AuditAction.IMPORT_COMMIT, id, command.requestKey(), ErrorCode.REVISION_CONFLICT,
					"commit update lost");
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.IMPORT_COMMIT, AuditObjectType.UPLOAD_BATCH,
				AuditOutcome.SUCCESS))
				.objectId(id)
				.requestKey(command.requestKey())
				.detail(AuditDetail.builder()
						.put("receiptRows", inserted)
						.put("received", counts.received())
						.put("candidate", counts.candidate())
						.put("excluded", counts.excluded())
						.put("emptyRows", counts.emptyRows())
						.put("mappingVersion", template == null ? null : template.version())
						.put("templateSaved", template != null && template.created())
						.build())
				.build());
		return committedResult(lock(id), false);
	}

	// ------------------------------------------------------------------ 내부: 파일·분류

	private SheetData readSheet(UploadBatchRow batch, int sheetIndex, int headerRow) {
		int sheetCount = sheetCount(batch);
		if (sheetIndex < 0 || sheetIndex >= sheetCount) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "sheet index out of range",
					List.of(new FieldErrorItem("sheetIndex", "OUT_OF_RANGE", "시트를 다시 선택해 주세요.")));
		}
		Path path;
		try {
			path = fileStore.resolve(Path.of(batch.getStorageRoot()), batch.getStorageKey());
		} catch (RuntimeException e) {
			log.error("Stored file key is invalid: batch={}", batch.getId());
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "invalid storage key");
		}
		if (!Files.isRegularFile(path)) {
			log.error("Stored upload file is missing: batch={}", batch.getId());
			throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "stored file missing");
		}
		try {
			if (!batch.getFileSha256().equals(fileStore.sha256(path))) {
				log.error("Stored upload file changed after upload: batch={}", batch.getId());
				throw new BusinessException(ErrorCode.STATE_CONFLICT, "stored file hash mismatch");
			}
		} catch (IOException e) {
			log.error("Stored upload file could not be read: batch={}", batch.getId(), e);
			throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "stored file unreadable");
		}
		try {
			return rowReader.read(path, sheetIndex, headerRow);
		} catch (WorkbookRejectedException e) {
			log.error("Stored upload file could not be parsed: batch={}, reason={}", batch.getId(), e.reason());
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "stored file unreadable: " + e.reason());
		}
	}

	private int sheetCount(UploadBatchRow batch) {
		if (batch.getSheetSummary() == null) {
			return 0;
		}
		try {
			return jsonMapper.readValue(batch.getSheetSummary().json(), WorkbookSummary.class).sheets().size();
		} catch (JacksonException e) {
			return 0;
		}
	}

	private List<ClassifiedRow> classifyAll(SheetData data, FieldMapping mapping) {
		List<ClassifiedRow> classified = new ArrayList<>(data.rows().size());
		for (SheetData.Row row : data.rows()) {
			ClassifiedRow result = ReceiptClassifier.classify(row, mapping, data.headerCells(), data.hiddenColumns());
			if (jsonMapper.writeValueAsString(result.rawCells()).length() > MAX_RAW_CELLS_CHARS) {
				throw new BusinessException(ErrorCode.VALIDATION_FAILED, "row too large: " + row.rowNumber(),
						List.of(new FieldErrorItem("headerRow", "ROW_TOO_LARGE",
								row.rowNumber() + "행의 내용이 너무 커서 적재할 수 없습니다.")));
			}
			classified.add(result);
		}
		return classified;
	}

	static PreviewCounts count(List<ClassifiedRow> rows, int emptyRows, FieldMapping mapping) {
		int received = 0;
		int candidate = 0;
		int repeatedHeader = 0;
		int noTitleContent = 0;
		int withWarnings = 0;
		Map<String, Integer> warningCounts = new TreeMap<>();
		for (ClassifiedRow row : rows) {
			switch (row.status()) {
				case ReceiptClassifier.RECEIVED -> received++;
				case ReceiptClassifier.CANDIDATE -> candidate++;
				default -> {
					if (ReceiptClassifier.REPEATED_HEADER.equals(row.exclusionReason())) {
						repeatedHeader++;
					} else {
						noTitleContent++;
					}
				}
			}
			if (!ReceiptClassifier.EXCLUDED.equals(row.status()) && !row.warnings().isEmpty()) {
				withWarnings++;
			}
			for (String warning : row.warnings()) {
				warningCounts.merge(warning, 1, Integer::sum);
			}
		}
		return new PreviewCounts(rows.size(), received, candidate, repeatedHeader + noTitleContent, repeatedHeader,
				noTitleContent, emptyRows, withWarnings, warningCounts, mapping.column(AdvisoryField.SOURCE) != null);
	}

	private AdvisoryReceiptWrite toReceipt(ClassifiedRow row, SheetData data) {
		AdvisoryReceiptWrite receipt = new AdvisoryReceiptWrite();
		receipt.setSheetIndex(data.sheetIndex());
		receipt.setSheetName(data.sheetName());
		receipt.setRowNo(row.rowNumber());
		receipt.setStatus(row.status());
		receipt.setExclusionReason(row.exclusionReason());
		receipt.setWarnings(toJson(row.warnings()));
		receipt.setTenantName(row.value(AdvisoryField.TENANT_NAME));
		receipt.setRegisteredRaw(row.value(AdvisoryField.REGISTERED_AT));
		receipt.setRegisteredOn(row.date(AdvisoryField.REGISTERED_AT));
		receipt.setSource(row.value(AdvisoryField.SOURCE));
		receipt.setTitle(row.value(AdvisoryField.TITLE));
		receipt.setContent(row.value(AdvisoryField.CONTENT));
		receipt.setRequiredAction(row.value(AdvisoryField.REQUIRED_ACTION));
		receipt.setRemark(row.value(AdvisoryField.REMARK));
		receipt.setActionDetail(row.value(AdvisoryField.ACTION_DETAIL));
		receipt.setActionDueRaw(row.value(AdvisoryField.ACTION_DUE_DATE));
		receipt.setActionDueOn(row.date(AdvisoryField.ACTION_DUE_DATE));
		receipt.setCompletedRaw(row.value(AdvisoryField.COMPLETED_AT));
		receipt.setCompletedOn(row.date(AdvisoryField.COMPLETED_AT));
		receipt.setRawCells(toJson(row.rawCells()));
		return receipt;
	}

	private static PreviewRow toPreviewRow(ClassifiedRow row) {
		return new PreviewRow(row.rowNumber(), row.status(), row.exclusionReason(), row.warnings(),
				truncate(row.value(AdvisoryField.SOURCE), PREVIEW_SOURCE),
				truncate(row.value(AdvisoryField.TITLE), PREVIEW_TEXT),
				truncate(row.value(AdvisoryField.CONTENT), PREVIEW_TEXT),
				truncate(row.value(AdvisoryField.REGISTERED_AT), PREVIEW_DATE));
	}

	static String truncate(String value, int max) {
		if (value == null) {
			return null;
		}
		String oneLine = value.replaceAll("\\s+", " ").strip();
		return oneLine.codePointCount(0, oneLine.length()) <= max ? oneLine
				: oneLine.substring(0, oneLine.offsetByCodePoints(0, max)) + "…";
	}

	// ------------------------------------------------------------------ 내부: 양식

	/** 사용·저장한 양식. created는 이번 확정에서 새 버전을 만들었는지. */
	private record Template(UUID id, int version, boolean created) {
	}

	/**
	 * 양식 저장을 골랐으면 같은 매핑의 사용 중 양식을 쓰고, 다르면 새 버전으로 저장한다(이전 버전은 사용 안 함, 보존).
	 * 고르지 않았으면 사용 중 양식과 같은 매핑일 때만 그 양식을 기록한다.
	 */
	private Template resolveTemplate(UploadBatchRow batch, FieldMapping mapping, String fingerprint, SheetData data,
			ActorContext actor) {
		uploadBatchMapper.lockTransaction("import-mapping:" + KIND + ":" + fingerprint);
		ImportMappingRow active = importMappingMapper.selectActive(KIND, fingerprint);
		Map<String, Integer> fieldMap = mapping.toKeyMap();
		boolean same = active != null && fieldMap.equals(decodeFieldMap(active.getFieldMap()));
		if (same) {
			return new Template(active.getId(), active.getVersion(), false);
		}
		if (!batch.isSaveTemplate()) {
			return null;
		}
		if (active != null) {
			importMappingMapper.deactivate(active.getId(), actor.userId());
		}
		int version = importMappingMapper.selectMaxVersion(KIND, fingerprint) + 1;
		List<String> headerTexts = new ArrayList<>();
		for (SheetData.Cell cell : data.headerCells()) {
			headerTexts.add(HeaderText.display(cell.text()));
		}
		UUID templateId = importMappingMapper.insert(KIND, fingerprint, version, toJson(headerTexts), toJson(fieldMap),
				actor.userId());
		return new Template(templateId, version, true);
	}

	private CommitResult committedResult(UploadBatchRow batch, boolean replayed) {
		Integer mappingVersion = null;
		if (batch.getImportMappingId() != null) {
			ImportMappingRow template = importMappingMapper.selectById(batch.getImportMappingId());
			mappingVersion = template == null ? null : template.getVersion();
		}
		return new CommitResult(batch.getId(), batch.getStatus(), decodeCounts(batch.getPreviewSummary()),
				advisoryReceiptMapper.countByBatch(batch.getId()), mappingVersion, batch.getCommittedAt(), replayed);
	}

	// ------------------------------------------------------------------ 내부: 공통

	private UploadBatchRow load(UUID id) {
		UploadBatchRow row = uploadBatchMapper.selectById(id);
		if (row == null || !KIND.equals(row.getKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "upload batch");
		}
		return row;
	}

	private UploadBatchRow lock(UUID id) {
		UploadBatchRow row = uploadBatchMapper.selectByIdForUpdate(id);
		if (row == null || !KIND.equals(row.getKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "upload batch");
		}
		return row;
	}

	private static void checkHeaderRow(int headerRow) {
		if (headerRow < 1 || headerRow > FieldMapping.MAX_HEADER_ROW) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "header row out of range",
					List.of(new FieldErrorItem("headerRow", "OUT_OF_RANGE", "헤더 행은 1~30 사이로 지정해 주세요.")));
		}
	}

	private static BusinessException headerRowEmpty() {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, "header row empty",
				List.of(new FieldErrorItem("headerRow", "HEADER_ROW_EMPTY", "선택한 헤더 행에 값이 없습니다.")));
	}

	private JsonbValue toJson(Object value) {
		return new JsonbValue(jsonMapper.writeValueAsString(value));
	}

	/** 저장된 매핑 JSON(필드 이름 -> 열 번호). 해석할 수 없으면 빈 맵. */
	private Map<String, Integer> decodeFieldMap(JsonbValue value) {
		Map<String, Integer> result = new LinkedHashMap<>();
		if (value == null) {
			return result;
		}
		try {
			Object parsed = jsonMapper.readValue(value.json(), Object.class);
			if (parsed instanceof Map<?, ?> map) {
				for (Map.Entry<?, ?> entry : map.entrySet()) {
					if (entry.getKey() instanceof String key && entry.getValue() instanceof Number number) {
						result.put(key, number.intValue());
					}
				}
			}
		} catch (JacksonException e) {
			log.warn("Stored field map could not be read");
		}
		return result;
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

	private BusinessException reject(ActorContext actor, AuditAction action, UUID batchId, String requestKey,
			ErrorCode code, String logDetail) {
		try {
			auditService.recordIndependently(actor.audit(AuditEntry.builder(action, AuditObjectType.UPLOAD_BATCH,
					AuditOutcome.FAILURE))
					.objectId(batchId)
					.requestKey(requestKey)
					.detail(AuditDetail.builder().put("code", code.name()).build())
					.build());
		} catch (RuntimeException e) {
			log.error("Rejected {} could not be recorded", action, e);
		}
		return new BusinessException(code, logDetail);
	}

}
