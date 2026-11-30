package com.security.persistence.audit;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import com.security.persistence.type.JsonbValue;

/**
 * 감사 로그 부가 정보(audit_logs.detail). 문자열 키-값만 담는 평면 JSON 객체다.
 * <p>
 * 민감정보 방어(T-14):
 * <ul>
 * <li>키 이름에 password, secret, token 등이 들어가면 거부한다. 비밀은 감사 로그에 넣지 않는다.</li>
 * <li>값의 제어문자는 공백으로 바꾸고 길이를 자른다(로그 주입, 자원 고갈 방지).</li>
 * <li>전체 크기가 상한을 넘으면 나머지 항목을 버리고 {@code truncated=true}를 남긴다. 감사 기록 자체는 실패시키지 않는다.</li>
 * </ul>
 * 원격 명령 출력, 파일 내용, 요청 본문 전체를 넣지 않는다. 식별자, 코드 값, 변경 전후 revision처럼 짧은 값만 넣는다.
 */
public final class AuditDetail {

	static final int MAX_ENTRIES = 20;
	static final int MAX_VALUE_CODE_POINTS = 200;
	/** DB 상한(pg_column_size(detail) <= 16384)보다 충분히 작게 둔다. */
	static final int MAX_JSON_BYTES = 8192;
	private static final String TRUNCATED_KEY = "truncated";
	/** 남은 항목을 버릴 때 붙이는 표시(,"truncated":"true")의 크기를 미리 확보한다. */
	private static final int TRUNCATED_MARKER_BYTES = 20;

	private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][A-Za-z0-9]{0,39}$");
	private static final Pattern SENSITIVE_KEY_PATTERN = Pattern.compile(
			"(?i).*(password|passwd|secret|token|credential|privatekey|apikey|cookie|session|authorization).*");

	private static final AuditDetail EMPTY = new AuditDetail(Map.of(), false);

	private final Map<String, String> values;
	private final boolean truncated;

	private AuditDetail(Map<String, String> values, boolean truncated) {
		this.values = values;
		this.truncated = truncated;
	}

	public static AuditDetail empty() {
		return EMPTY;
	}

	public static Builder builder() {
		return new Builder();
	}

	public Map<String, String> values() {
		return values;
	}

	public boolean isTruncated() {
		return truncated;
	}

	public boolean isEmpty() {
		return values.isEmpty() && !truncated;
	}

	/** jsonb 값으로 변환한다. 항목이 없으면 null(컬럼 NULL)이다. */
	public JsonbValue toJsonb() {
		if (isEmpty()) {
			return null;
		}
		StringBuilder json = new StringBuilder("{");
		values.forEach((key, value) -> appendEntry(json, key, value));
		if (truncated) {
			appendEntry(json, TRUNCATED_KEY, "true");
		}
		return new JsonbValue(json.append('}').toString());
	}

	private static void appendEntry(StringBuilder json, String key, String value) {
		if (json.length() > 1) {
			json.append(',');
		}
		json.append('"').append(key).append("\":\"");
		escapeInto(json, value);
		json.append('"');
	}

	/** 제어문자는 sanitize 단계에서 제거되므로 따옴표와 역슬래시만 escape하면 유효한 JSON 문자열이 된다. */
	private static void escapeInto(StringBuilder json, String value) {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '"' || c == '\\') {
				json.append('\\');
			}
			json.append(c);
		}
	}

	/** 제어문자(C0, DEL, C1, 줄/문단 구분자)를 공백으로 바꾸고 코드 포인트 기준으로 길이를 자른다. */
	static String sanitize(String raw, int maxCodePoints) {
		StringBuilder out = new StringBuilder(Math.min(raw.length(), maxCodePoints + 3));
		int count = 0;
		for (int i = 0; i < raw.length();) {
			int cp = raw.codePointAt(i);
			i += Character.charCount(cp);
			if (count == maxCodePoints) {
				out.append("...");
				break;
			}
			boolean control = cp < 0x20 || (cp >= 0x7F && cp <= 0x9F) || cp == 0x2028 || cp == 0x2029;
			out.appendCodePoint(control ? ' ' : cp);
			count++;
		}
		return out.toString();
	}

	private static int entryBytes(String key, String value) {
		// ,"key":"value" 에 escape 문자 여유를 더한 보수적 크기
		int escapes = 0;
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '"' || c == '\\') {
				escapes++;
			}
		}
		return 6 + key.length() + value.getBytes(StandardCharsets.UTF_8).length + escapes;
	}

	public static final class Builder {

		private final Map<String, String> values = new LinkedHashMap<>();
		private int bytes = 2;
		private boolean truncated;

		private Builder() {
		}

		/**
		 * 항목을 추가한다. 값이 null이면 추가하지 않는다.
		 *
		 * @throws IllegalArgumentException 키 형식이 맞지 않거나 민감정보로 보이는 키일 때(호출 코드 오류)
		 */
		public Builder put(String key, Object value) {
			if (key == null || !KEY_PATTERN.matcher(key).matches() || TRUNCATED_KEY.equals(key)) {
				throw new IllegalArgumentException("invalid audit detail key");
			}
			if (SENSITIVE_KEY_PATTERN.matcher(key).matches()) {
				throw new IllegalArgumentException("sensitive audit detail key is not allowed: " + key);
			}
			if (value == null || truncated) {
				return this;
			}
			String sanitized = sanitize(String.valueOf(value), MAX_VALUE_CODE_POINTS);
			String previous = values.get(key);
			int previousBytes = (previous == null) ? 0 : entryBytes(key, previous);
			int nextBytes = bytes - previousBytes + entryBytes(key, sanitized);
			boolean entryLimit = previous == null && values.size() >= MAX_ENTRIES;
			if (entryLimit || nextBytes > MAX_JSON_BYTES - TRUNCATED_MARKER_BYTES) {
				truncated = true;
				return this;
			}
			values.put(key, sanitized);
			bytes = nextBytes;
			return this;
		}

		public AuditDetail build() {
			if (values.isEmpty() && !truncated) {
				return EMPTY;
			}
			return new AuditDetail(Collections.unmodifiableMap(new LinkedHashMap<>(values)), truncated);
		}

	}

}
