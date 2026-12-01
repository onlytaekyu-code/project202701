package com.security.persistence.setting;

/**
 * app_settings 한 행의 키와 값(JSON 원문). 값의 해석·검증은 사용하는 쪽에서 한다.
 */
public class AppSettingValue {

	private String settingKey;
	private String valueJson;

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

}
