package com.security.persistence.setting;

import java.time.OffsetDateTime;

/**
 * app_settings 한 행(수정용). 값은 JSON 원문이며 해석·검증은 사용하는 쪽에서 한다.
 */
public class AppSettingRow {

	private String settingKey;
	private String valueJson;
	private long revision;
	private OffsetDateTime updatedAt;

	public String getSettingKey() {
		return settingKey;
	}

	public void setSettingKey(String settingKey) {
		this.settingKey = settingKey;
	}

	public String getValueJson() {
		return valueJson;
	}

	public void setValueJson(String valueJson) {
		this.valueJson = valueJson;
	}

	public long getRevision() {
		return revision;
	}

	public void setRevision(long revision) {
		this.revision = revision;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}

}
