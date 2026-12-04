package com.security.persistence.advisory;

import java.time.LocalDate;
import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * 추출 검토 상세의 수신 행 원문과 업로드 정보(SCR-04 원문 탭).
 */
public class ReviewReceiptRow {

	private UUID id;
	private UUID batchId;
	private String batchKind;
	private String batchStatus;
	private String reportMonth;
	private String originalFilename;
	private String sheetName;
	private int rowNo;
	private String status;
	private JsonbValue warnings;
	private String tenantName;
	private String registeredRaw;
	private LocalDate registeredOn;
	private String source;
	private String title;
	private String content;
	private String requiredAction;
	private String remark;
	private String actionDetail;
	private String actionDueRaw;
	private LocalDate actionDueOn;
	private String completedRaw;
	private LocalDate completedOn;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public UUID getBatchId() {
		return batchId;
	}

	public void setBatchId(UUID batchId) {
		this.batchId = batchId;
	}

	public String getBatchKind() {
		return batchKind;
	}

	public void setBatchKind(String batchKind) {
		this.batchKind = batchKind;
	}

	public String getBatchStatus() {
		return batchStatus;
	}

	public void setBatchStatus(String batchStatus) {
		this.batchStatus = batchStatus;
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

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public JsonbValue getWarnings() {
		return warnings;
	}

	public void setWarnings(JsonbValue warnings) {
		this.warnings = warnings;
	}

	public String getTenantName() {
		return tenantName;
	}

	public void setTenantName(String tenantName) {
		this.tenantName = tenantName;
	}

	public String getRegisteredRaw() {
		return registeredRaw;
	}

	public void setRegisteredRaw(String registeredRaw) {
		this.registeredRaw = registeredRaw;
	}

	public LocalDate getRegisteredOn() {
		return registeredOn;
	}

	public void setRegisteredOn(LocalDate registeredOn) {
		this.registeredOn = registeredOn;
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

	public String getRequiredAction() {
		return requiredAction;
	}

	public void setRequiredAction(String requiredAction) {
		this.requiredAction = requiredAction;
	}

	public String getRemark() {
		return remark;
	}

	public void setRemark(String remark) {
		this.remark = remark;
	}

	public String getActionDetail() {
		return actionDetail;
	}

	public void setActionDetail(String actionDetail) {
		this.actionDetail = actionDetail;
	}

	public String getActionDueRaw() {
		return actionDueRaw;
	}

	public void setActionDueRaw(String actionDueRaw) {
		this.actionDueRaw = actionDueRaw;
	}

	public LocalDate getActionDueOn() {
		return actionDueOn;
	}

	public void setActionDueOn(LocalDate actionDueOn) {
		this.actionDueOn = actionDueOn;
	}

	public String getCompletedRaw() {
		return completedRaw;
	}

	public void setCompletedRaw(String completedRaw) {
		this.completedRaw = completedRaw;
	}

	public LocalDate getCompletedOn() {
		return completedOn;
	}

	public void setCompletedOn(LocalDate completedOn) {
		this.completedOn = completedOn;
	}

}
