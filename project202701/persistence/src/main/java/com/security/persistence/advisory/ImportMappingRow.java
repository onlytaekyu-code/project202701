package com.security.persistence.advisory;

import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * import_mapping 한 행(저장한 양식).
 */
public class ImportMappingRow {

	private UUID id;
	private String kind;
	private String headerFingerprint;
	private int version;
	private JsonbValue headerTexts;
	private JsonbValue fieldMap;
	private boolean active;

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

	public String getHeaderFingerprint() {
		return headerFingerprint;
	}

	public void setHeaderFingerprint(String headerFingerprint) {
		this.headerFingerprint = headerFingerprint;
	}

	public int getVersion() {
		return version;
	}

	public void setVersion(int version) {
		this.version = version;
	}

	public JsonbValue getHeaderTexts() {
		return headerTexts;
	}

	public void setHeaderTexts(JsonbValue headerTexts) {
		this.headerTexts = headerTexts;
	}

	public JsonbValue getFieldMap() {
		return fieldMap;
	}

	public void setFieldMap(JsonbValue fieldMap) {
		this.fieldMap = fieldMap;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

}
