package com.security.persistence.advisory;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * advisory_revision 조회 결과(V005).
 */
public class AdvisoryRevisionRow {

	private UUID id;
	private UUID advisoryId;
	private int revNo;
	private UUID receiptId;
	private String status;
	private String rulesVersion;
	private OffsetDateTime extractedAt;
	private String extractedByLogin;
	private int cveCount;
	private int candidateCount;
	private boolean affectedSection;
	private boolean attachmentOnly;
	private boolean truncated;
	private int rowVersion;
	private boolean linked;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public UUID getAdvisoryId() {
		return advisoryId;
	}

	public void setAdvisoryId(UUID advisoryId) {
		this.advisoryId = advisoryId;
	}

	public int getRevNo() {
		return revNo;
	}

	public void setRevNo(int revNo) {
		this.revNo = revNo;
	}

	public UUID getReceiptId() {
		return receiptId;
	}

	public void setReceiptId(UUID receiptId) {
		this.receiptId = receiptId;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getRulesVersion() {
		return rulesVersion;
	}

	public void setRulesVersion(String rulesVersion) {
		this.rulesVersion = rulesVersion;
	}

	public OffsetDateTime getExtractedAt() {
		return extractedAt;
	}

	public void setExtractedAt(OffsetDateTime extractedAt) {
		this.extractedAt = extractedAt;
	}

	public String getExtractedByLogin() {
		return extractedByLogin;
	}

	public void setExtractedByLogin(String extractedByLogin) {
		this.extractedByLogin = extractedByLogin;
	}

	public int getCveCount() {
		return cveCount;
	}

	public void setCveCount(int cveCount) {
		this.cveCount = cveCount;
	}

	public int getCandidateCount() {
		return candidateCount;
	}

	public void setCandidateCount(int candidateCount) {
		this.candidateCount = candidateCount;
	}

	public boolean isAffectedSection() {
		return affectedSection;
	}

	public void setAffectedSection(boolean affectedSection) {
		this.affectedSection = affectedSection;
	}

	public boolean isAttachmentOnly() {
		return attachmentOnly;
	}

	public void setAttachmentOnly(boolean attachmentOnly) {
		this.attachmentOnly = attachmentOnly;
	}

	public boolean isTruncated() {
		return truncated;
	}

	public void setTruncated(boolean truncated) {
		this.truncated = truncated;
	}

	public int getRowVersion() {
		return rowVersion;
	}

	public void setRowVersion(int rowVersion) {
		this.rowVersion = rowVersion;
	}

	/** 다른 공지의 재수신으로 연결된 행인지(V007 linked_advisory_id). */
	public boolean isLinked() {
		return linked;
	}

	public void setLinked(boolean linked) {
		this.linked = linked;
	}

}
