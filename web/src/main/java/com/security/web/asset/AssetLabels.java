package com.security.web.asset;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 자산 화면의 코드 표시 이름(UI-02, UI-03). JSP 선택 목록과 화면 스크립트의 표시 이름이 이 한 곳을 쓴다.
 * <p>
 * 코드는 DB 저장 값(enum 이름, D-012)이다. 표시 이름만 바꿀 수 있고 코드는 바꾸지 않는다.
 * 스크립트는 JSP가 내보낸 숨은 목록(data-group, data-code)에서 표시 이름을 읽는다(인라인 스크립트 금지, CSP).
 */
public final class AssetLabels {

	private static final Map<String, List<CodeOption>> GROUPS = buildGroups();

	private AssetLabels() {
	}

	/** 그룹 이름 → 코드 목록(표시 순서). */
	public static Map<String, List<CodeOption>> groups() {
		return GROUPS;
	}

	public static List<CodeOption> group(String name) {
		List<CodeOption> options = GROUPS.get(name);
		if (options == null) {
			throw new IllegalArgumentException("unknown code group: " + name);
		}
		return options;
	}

	private static Map<String, List<CodeOption>> buildGroups() {
		Map<String, List<CodeOption>> groups = new LinkedHashMap<>();
		groups.put("osFamily", List.of(
				new CodeOption("LINUX", "Linux"),
				new CodeOption("UNIX", "Unix"),
				new CodeOption("WINDOWS", "Windows")));
		groups.put("env", List.of(
				new CodeOption("DEV", "개발"),
				new CodeOption("TEST", "시험"),
				new CodeOption("PROD", "운영")));
		groups.put("criticality", List.of(
				new CodeOption("HIGH", "높음"),
				new CodeOption("MEDIUM", "보통"),
				new CodeOption("LOW", "낮음")));
		groups.put("protocol", List.of(
				new CodeOption("SSH", "SSH"),
				new CodeOption("WINRM_HTTPS", "WinRM HTTPS")));
		groups.put("collectionStatus", List.of(
				new CodeOption("NEVER", "미수집"),
				new CodeOption("SUCCESS", "성공"),
				new CodeOption("PARTIAL_SUCCESS", "부분 성공"),
				new CodeOption("FAILED", "실패"),
				new CodeOption("TIMEOUT", "시간 초과"),
				new CodeOption("CANCELLED", "취소"),
				new CodeOption("ABANDONED", "중단")));
		groups.put("lastSuccess", List.of(
				new CodeOption("WITHIN_48H", "48시간 이내"),
				new CodeOption("WITHIN_7D", "7일 이내"),
				new CodeOption("OVER_7D", "7일 넘음"),
				new CodeOption("NEVER", "성공 이력 없음")));
		groups.put("active", List.of(
				new CodeOption("true", "활성"),
				new CodeOption("false", "비활성")));
		groups.put("exposureType", List.of(
				new CodeOption("INTERNAL_ACCESS", "내부 접근"),
				new CodeOption("INTERNET_EXPOSURE", "인터넷 노출")));
		groups.put("claim", List.of(
				new CodeOption("UNKNOWN", "확인 안 됨"),
				new CodeOption("NOT_EXPOSED", "노출 안 됨"),
				new CodeOption("EXPOSED", "노출됨")));
		groups.put("confidence", List.of(
				new CodeOption("CONFIRMED", "확인됨"),
				new CodeOption("INFERRED", "추정")));
		groups.put("source", List.of(
				new CodeOption("ADMIN_CLAIM", "관리자 기록"),
				new CodeOption("OBSERVED", "수집 관측")));
		return Collections.unmodifiableMap(groups);
	}

	/** 코드와 표시 이름. JSP EL에서 읽도록 getter를 둔다. */
	public static final class CodeOption {

		private final String code;
		private final String label;

		CodeOption(String code, String label) {
			this.code = code;
			this.label = label;
		}

		public String getCode() {
			return code;
		}

		public String getLabel() {
			return label;
		}

	}

}
