package com.security.persistence.advisory;

import java.util.UUID;

/**
 * 같은 출처·제목의 다른 수신 행(같은 공지 후보, D-047-2). 담당자가 재수신으로 연결할 수 있다(D-052-2).
 */
public class SameAdvisoryRow {

	private UUID receiptId;
	private String reportMonth;
	private String originalFilename;
	private String sheetName;
	private int rowNo;
	private String revisionStatus;
	/** 수신 행으로 등록한 공지(추출 전이면 null) */
	private UUID advisoryId;
	/** 이 행이 재수신으로 연결된 공지(D-052-2) */
	private UUID linkedAdvisoryId;

	public UUID getReceiptId() {
		return receiptId;
	}

	public void setReceiptId(UUID receiptId) {
		this.receiptId = receiptId;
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

	public String getRevisionStatus() {
		return revisionStatus;
	}

	public void setRevisionStatus(String revisionStatus) {
		this.revisionStatus = revisionStatus;
	}

	public UUID getAdvisoryId() {
		return advisoryId;
	}

	public void setAdvisoryId(UUID advisoryId) {
		this.advisoryId = advisoryId;
	}

	public UUID getLinkedAdvisoryId() {
		return linkedAdvisoryId;
	}

	public void setLinkedAdvisoryId(UUID linkedAdvisoryId) {
		this.linkedAdvisoryId = linkedAdvisoryId;
	}

}
