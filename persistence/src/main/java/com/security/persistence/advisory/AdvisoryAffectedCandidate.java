package com.security.persistence.advisory;

import com.security.persistence.type.JsonbValue;

/**
 * advisory_affected_candidate 행(등록·조회 공용). 조건 후보는 JSON 배열.
 */
public class AdvisoryAffectedCandidate {

	private int seq;
	private String cveId;
	private String vendorRaw;
	private String productRaw;
	private String affectedRaw;
	private String fixedRaw;
	private String fixedVersion;
	private String form;
	private int lineNo;
	private String evidence;
	private JsonbValue conditions;

	public int getSeq() {
		return seq;
	}

	public void setSeq(int seq) {
		this.seq = seq;
	}

	public String getCveId() {
		return cveId;
	}

	public void setCveId(String cveId) {
		this.cveId = cveId;
	}

	public String getVendorRaw() {
		return vendorRaw;
	}

	public void setVendorRaw(String vendorRaw) {
		this.vendorRaw = vendorRaw;
	}

	public String getProductRaw() {
		return productRaw;
	}

	public void setProductRaw(String productRaw) {
		this.productRaw = productRaw;
	}

	public String getAffectedRaw() {
		return affectedRaw;
	}

	public void setAffectedRaw(String affectedRaw) {
		this.affectedRaw = affectedRaw;
	}

	public String getFixedRaw() {
		return fixedRaw;
	}

	public void setFixedRaw(String fixedRaw) {
		this.fixedRaw = fixedRaw;
	}

	public String getFixedVersion() {
		return fixedVersion;
	}

	public void setFixedVersion(String fixedVersion) {
		this.fixedVersion = fixedVersion;
	}

	public String getForm() {
		return form;
	}

	public void setForm(String form) {
		this.form = form;
	}

	public int getLineNo() {
		return lineNo;
	}

	public void setLineNo(int lineNo) {
		this.lineNo = lineNo;
	}

	public String getEvidence() {
		return evidence;
	}

	public void setEvidence(String evidence) {
		this.evidence = evidence;
	}

	public JsonbValue getConditions() {
		return conditions;
	}

	public void setConditions(JsonbValue conditions) {
		this.conditions = conditions;
	}

}
