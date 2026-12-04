package com.security.web.advisory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 공지 표준 필드와 원본 헤더 별칭(sub01 §4.1 공지 적재 및 정규화 규격).
 * <p>
 * DEV-01-01은 헤더 후보 행을 고르는 데 쓰고, DEV-01-02의 필드 매핑 자동 제안에도 쓴다.
 * 기준월(report_month)은 사용자가 입력하므로 열 매핑 대상이 아니다.
 * 별칭 비교는 {@link HeaderText#matchKey(String)}(NFKC, 공백 제거, 소문자)로 한다.
 */
public enum AdvisoryField {

	TENANT_NAME("tenant_name", "기관명", false, "tenant_id", "기관명"),
	REGISTERED_AT("registered_at", "등록일", false, "reg_time", "등록일"),
	SOURCE("source", "출처", true, "reference", "출처"),
	TITLE("title", "제목", true, "subject", "제목"),
	CONTENT("content", "내용", true, "content", "내용"),
	REQUIRED_ACTION("required_action", "조치 필요사항", false, "조치 필요사항"),
	REMARK("remark", "비고", false, "desc", "비고"),
	ACTION_DETAIL("action_detail", "조치 내용", false, "그룹ASP 조치내용"),
	ACTION_DUE_DATE("action_due_date", "조치 예정일", false, "조치예정일"),
	COMPLETED_AT("completed_at", "조치일", false, "조치일");

	private static final Map<String, AdvisoryField> BY_ALIAS = new HashMap<>();

	static {
		for (AdvisoryField field : values()) {
			for (String alias : field.aliases) {
				BY_ALIAS.put(HeaderText.matchKey(alias), field);
			}
			BY_ALIAS.put(HeaderText.matchKey(field.key), field);
		}
	}

	private final String key;
	private final String label;
	private final boolean coreField;
	private final List<String> aliases;

	AdvisoryField(String key, String label, boolean coreField, String... aliases) {
		this.key = key;
		this.label = label;
		this.coreField = coreField;
		this.aliases = List.of(aliases);
	}

	/** sub01 표준 필드 이름(예: source). */
	public String key() {
		return key;
	}

	public String label() {
		return label;
	}

	/** 출처·제목·내용: 매핑 필수 필드(sub01 SCR-03 "source/title/content"). */
	public boolean coreField() {
		return coreField;
	}

	public List<String> aliases() {
		return aliases;
	}

	/** 표준 필드 이름(key)의 필드. 없으면 null. */
	public static AdvisoryField byKey(String key) {
		for (AdvisoryField field : values()) {
			if (field.key.equals(key)) {
				return field;
			}
		}
		return null;
	}

	/** 원본 헤더 문자열에 맞는 표준 필드. 없으면 null. */
	public static AdvisoryField fromHeader(String header) {
		String key = HeaderText.matchKey(header);
		return key.isEmpty() ? null : BY_ALIAS.get(key);
	}

}
