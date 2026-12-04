package com.security.persistence.advisory;

import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * upload_batch 등록 값. id는 등록 후 DB가 채운다(gen_uuid_v7, D-054). 값 검증은 서비스가 하고 DB 제약이 최종 확인한다.
 */
public class UploadBatchWrite {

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
	private UUID actorId;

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

	public UUID getActorId() {
		return actorId;
	}

	public void setActorId(UUID actorId) {
		this.actorId = actorId;
	}

	public String getFailureReason() {
		return failureReason;
	}

	public void setFailureReason(String failureReason) {
		this.failureReason = failureReason;
	}

}
