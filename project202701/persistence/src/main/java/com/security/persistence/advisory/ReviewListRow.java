package com.security.persistence.advisory;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 추출 검토 목록 행(SCR-04 왼쪽): 수신 행과 공지 판 요약. 제목·출처는 앞부분만 읽는다.
 */
public class ReviewListRow {

	private UUID receiptId;
	private UUID batchId;
	private String reportMonth;
	private String sheetName;
	private int rowNo;
	private String receiptStatus;
	private String title;
	private String source;
	private UUID revisionId;
	private String revisionStatus;
	private Integer cveCount;
	private Integer candidateCount;
	private Boolean attachmentOnly;
	private OffsetDateTime extractedAt;
	/** 공지의 가장 최근 판 번호(정정판이면 2 이상). 추출 전이면 null */
	private Integer revNo;
	/** 재수신으로 다른 공지에 연결됨(D-052-2) */
	private Boolean linked;

	public UUID getReceiptId() {
		return receiptId;
	}

	public void setReceiptId(UUID receiptId) {
		this.receiptId = receiptId;
	}

	public UUID getBatchId() {
		return batchId;
	}

	public void setBatchId(UUID batchId) {
		this.batchId = batchId;
	}

	public String getReportMonth() {
		return reportMonth;
	}

	public void setReportMonth(String reportMonth) {
		this.reportMonth = reportMonth;
	}

	public String getSheetName() {
		return sheetName;
	}

	public void setSheetName(String sheetName) {
		this.sheetName = sheetName;
	}

	public int getRowNo() {
		return rowNo;
	}

	public void setRowNo(int rowNo) {
		this.rowNo = rowNo;
	}

	public String getReceiptStatus() {
		return receiptStatus;
	}

	public void setReceiptStatus(String receiptStatus) {
		this.receiptStatus = receiptStatus;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getSource() {
		return source;
	}

	public void setSource(String source) {
		this.source = source;
	}

	public UUID getRevisionId() {
		return revisionId;
	}

	public void setRevisionId(UUID revisionId) {
		this.revisionId = revisionId;
	}

	public String getRevisionStatus() {
		return revisionStatus;
	}

	public void setRevisionStatus(String revisionStatus) {
		this.revisionStatus = revisionStatus;
	}

	public Integer getCveCount() {
		return cveCount;
	}

	public void setCveCount(Integer cveCount) {
		this.cveCount = cveCount;
	}

	public Integer getCandidateCount() {
		return candidateCount;
	}

	public void setCandidateCount(Integer candidateCount) {
		this.candidateCount = candidateCount;
	}

	public Boolean getAttachmentOnly() {
		return attachmentOnly;
	}

	public void setAttachmentOnly(Boolean attachmentOnly) {
		this.attachmentOnly = attachmentOnly;
	}

	public OffsetDateTime getExtractedAt() {
		return extractedAt;
	}

	public void setExtractedAt(OffsetDateTime extractedAt) {
		this.extractedAt = extractedAt;
	}

	public Integer getRevNo() {
		return revNo;
	}

	public void setRevNo(Integer revNo) {
		this.revNo = revNo;
	}

	public Boolean getLinked() {
		return linked;
	}

	public void setLinked(Boolean linked) {
		this.linked = linked;
	}

}
