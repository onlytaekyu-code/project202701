package com.security.persistence.asset;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 자산 노출 근거(exposure_evidence, append-only, UI-03-F14). 조회 결과와 등록 값으로 함께 쓴다.
 * <p>
 * 웹에서 기록하는 근거는 관리자 주장(ADMIN_CLAIM)이다. 설치 단위 근거(installation_id)는 설치 화면(DEV-06)에서 다룬다.
 */
public class ExposureRow {

	private UUID id;
	private UUID assetId;
	private String exposureType;
	private String claim;
	private String source;
	private String confidence;
	private String evidenceNote;
	private OffsetDateTime checkedAt;
	private UUID recordedBy;
	private String recordedByLoginId;
	private OffsetDateTime createdAt;
	private String requestKey;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public UUID getAssetId() {
		return assetId;
	}

	public void setAssetId(UUID assetId) {
		this.assetId = assetId;
	}

	public String getExposureType() {
		return exposureType;
	}

	public void setExposureType(String exposureType) {
		this.exposureType = exposureType;
	}

	public String getClaim() {
		return claim;
	}

	public void setClaim(String claim) {
		this.claim = claim;
	}

	public String getSource() {
		return source;
	}

	public void setSource(String source) {
		this.source = source;
	}

	public String getConfidence() {
		return confidence;
	}

	public void setConfidence(String confidence) {
		this.confidence = confidence;
	}

	public String getEvidenceNote() {
		return evidenceNote;
	}

	public void setEvidenceNote(String evidenceNote) {
		this.evidenceNote = evidenceNote;
	}

	public OffsetDateTime getCheckedAt() {
		return checkedAt;
	}

	public void setCheckedAt(OffsetDateTime checkedAt) {
		this.checkedAt = checkedAt;
	}

	public UUID getRecordedBy() {
		return recordedBy;
	}

	public void setRecordedBy(UUID recordedBy) {
		this.recordedBy = recordedBy;
	}

	public String getRecordedByLoginId() {
		return recordedByLoginId;
	}

	public void setRecordedByLoginId(String recordedByLoginId) {
		this.recordedByLoginId = recordedByLoginId;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public String getRequestKey() {
		return requestKey;
	}

	public void setRequestKey(String requestKey) {
		this.requestKey = requestKey;
	}

}
