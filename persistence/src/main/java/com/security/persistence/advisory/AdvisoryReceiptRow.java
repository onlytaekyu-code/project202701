package com.security.persistence.advisory;

import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * 수신 행 목록 조회 결과(SCR-06 상세). 내용은 앞부분만 읽는다(목록 표시용).
 */
public class AdvisoryReceiptRow {

	private UUID id;

	private String sheetName;
	private int rowNo;
	private String status;
	private String exclusionReason;
	private JsonbValue warnings;
	private String source;
	private String title;
	private String content;
	private String registeredRaw;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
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

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getExclusionReason() {
		return exclusionReason;
	}

	public void setExclusionReason(String exclusionReason) {
		this.exclusionReason = exclusionReason;
	}

	public JsonbValue getWarnings() {
		return warnings;
	}

	public void setWarnings(JsonbValue warnings) {
		this.warnings = warnings;
	}

	public String getSource() {
		return source;
	}

	public void setSource(String source) {
		this.source = source;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}

	public String getContent() {
		return content;
	}

	public void setContent(String content) {
		this.content = content;
	}

	public String getRegisteredRaw() {
		return registeredRaw;
	}

	public void setRegisteredRaw(String registeredRaw) {
		this.registeredRaw = registeredRaw;
	}

}
