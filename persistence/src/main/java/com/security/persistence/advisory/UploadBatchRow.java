package com.security.persistence.advisory;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * upload_batch 조회 결과. createdByLogin은 등록자 로그인 ID(users 조인)다.
 * 매핑·미리보기·확정 컬럼은 V004(sub01 DEV-01-02)에서 추가했다.
 */
public class UploadBatchRow {

	private UUID id;
	private String kind;
	private String reportMonth;
	private String originalFilename;
	private long fileSize;
	private String fileSha256;
	private String storageRoot;
	private String storageKey;
	private String status;
	private UUID duplicateOf;
	private String note;
	/** FAILED일 때 파일 거부 사유 코드(V014). */
	private String failureReason;
	private JsonbValue sheetSummary;
	private String requestKey;
	private long revision;
	private OffsetDateTime createdAt;
	private UUID createdBy;
	private String createdByLogin;
	private OffsetDateTime updatedAt;
	private Integer sheetIndex;
	private Integer headerRow;
	private JsonbValue fieldMap;
	private String headerFingerprint;
	private boolean saveTemplate;
	private JsonbValue previewSummary;
	private UUID importMappingId;
	private String commitRequestKey;
	private OffsetDateTime committedAt;
	private UUID committedBy;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public String getKind() {
		return kind;
	}

	public void setKind(String kind) {
		this.kind = kind;
	}

	public String getReportMonth() {
		return reportMonth;
	}

	public void setReportMonth(String reportMonth) {
		this.reportMonth = reportMonth;
	}

	public String getOriginalFilename() {
		return originalFilename;
	}

	public void setOriginalFilename(String originalFilename) {
		this.originalFilename = originalFilename;
	}

	public long getFileSize() {
		return fileSize;
	}

	public void setFileSize(long fileSize) {
		this.fileSize = fileSize;
	}

	public String getFileSha256() {
		return fileSha256;
	}

	public void setFileSha256(String fileSha256) {
		this.fileSha256 = fileSha256;
	}

	public String getStorageRoot() {
		return storageRoot;
	}

	public void setStorageRoot(String storageRoot) {
		this.storageRoot = storageRoot;
	}

	public String getStorageKey() {
		return storageKey;
	}

	public void setStorageKey(String storageKey) {
		this.storageKey = storageKey;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public UUID getDuplicateOf() {
		return duplicateOf;
	}

	public void setDuplicateOf(UUID duplicateOf) {
		this.duplicateOf = duplicateOf;
	}

	public String getNote() {
		return note;
	}

	public void setNote(String note) {
		this.note = note;
	}

	public JsonbValue getSheetSummary() {
		return sheetSummary;
	}

	public void setSheetSummary(JsonbValue sheetSummary) {
		this.sheetSummary = sheetSummary;
	}

	public String getRequestKey() {
		return requestKey;
	}

	public void setRequestKey(String requestKey) {
		this.requestKey = requestKey;
	}

	public long getRevision() {
		return revision;
	}

	public void setRevision(long revision) {
		this.revision = revision;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public UUID getCreatedBy() {
		return createdBy;
	}

	public void setCreatedBy(UUID createdBy) {
		this.createdBy = createdBy;
	}

	public String getCreatedByLogin() {
		return createdByLogin;
	}

	public void setCreatedByLogin(String createdByLogin) {
		this.createdByLogin = createdByLogin;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}

	public Integer getSheetIndex() {
		return sheetIndex;
	}

	public void setSheetIndex(Integer sheetIndex) {
		this.sheetIndex = sheetIndex;
	}

	public Integer getHeaderRow() {
		return headerRow;
	}

	public void setHeaderRow(Integer headerRow) {
		this.headerRow = headerRow;
	}

	public JsonbValue getFieldMap() {
		return fieldMap;
	}

	public void setFieldMap(JsonbValue fieldMap) {
		this.fieldMap = fieldMap;
	}

	public String getHeaderFingerprint() {
		return headerFingerprint;
	}

	public void setHeaderFingerprint(String headerFingerprint) {
		this.headerFingerprint = headerFingerprint;
	}

	public boolean isSaveTemplate() {
		return saveTemplate;
	}

	public void setSaveTemplate(boolean saveTemplate) {
		this.saveTemplate = saveTemplate;
	}

	public JsonbValue getPreviewSummary() {
		return previewSummary;
	}

	public void setPreviewSummary(JsonbValue previewSummary) {
		this.previewSummary = previewSummary;
	}

	public UUID getImportMappingId() {
		return importMappingId;
	}

	public void setImportMappingId(UUID importMappingId) {
		this.importMappingId = importMappingId;
	}

	public String getCommitRequestKey() {
		return commitRequestKey;
	}

	public void setCommitRequestKey(String commitRequestKey) {
		this.commitRequestKey = commitRequestKey;
	}

	public OffsetDateTime getCommittedAt() {
		return committedAt;
	}

	public void setCommittedAt(OffsetDateTime committedAt) {
		this.committedAt = committedAt;
	}

	public UUID getCommittedBy() {
		return committedBy;
	}

	public void setCommittedBy(UUID committedBy) {
		this.committedBy = committedBy;
	}

	public String getFailureReason() {
		return failureReason;
	}

	public void setFailureReason(String failureReason) {
		this.failureReason = failureReason;
	}

}
