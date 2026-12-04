package com.security.persistence.audit;

import java.net.InetAddress;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.security.common.api.ApiContract;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.persistence.type.JsonbValue;

/**
 * audit_logs 1행. {@link #builder(AuditAction, AuditObjectType, AuditOutcome)}로 만든다.
 * <p>
 * 생성 시 DB 제약에 맞게 정규화한다. 형식이 맞지 않는 보조 값(요청 키, trace ID, 접속 IP)은 버리고(NULL)
 * 자유 텍스트(행위자 표시, 객체 ID)는 제어문자를 제거하고 길이를 자른다. 감사 기록이 입력값 때문에 실패하지 않게 한다.
 * 기록 시각과 ID는 DB가 정한다(V008 컬럼 권한).
 *
 * @param actorUserId   로그인 사용자 ID. 수집기·시스템 행위는 null
 * @param actorLabel    행위 주체 표시(로그인 ID, {@code COLLECTOR:<worker>}, {@code SYSTEM} 등)
 * @param action        행위
 * @param objectType    대상 유형
 * @param objectId      대상 ID(문자열). 없으면 null
 * @param outcome       결과
 * @param sourceIp      접속 IP 리터럴. DB에서 inet 형식이 아니면 NULL로 저장한다
 * @param correlationId 요청 traceId
 * @param requestKey    멱등성 요청 키
 * @param detail        부가 정보(민감정보 제거, {@link AuditDetail})
 */
public record AuditEntry(
		UUID actorUserId,
		String actorLabel,
		AuditAction action,
		AuditObjectType objectType,
		String objectId,
		AuditOutcome outcome,
		String sourceIp,
		String correlationId,
		String requestKey,
		JsonbValue detail) {

	static final int MAX_ACTOR_LABEL = 100;
	static final int MAX_OBJECT_ID = 128;
	private static final int MAX_IP_LITERAL = 64;
	private static final Pattern CORRELATION_ID_PATTERN = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

	public AuditEntry {
		Objects.requireNonNull(action, "action");
		Objects.requireNonNull(objectType, "objectType");
		Objects.requireNonNull(outcome, "outcome");
		actorLabel = normalizeText(actorLabel, MAX_ACTOR_LABEL);
		if (actorLabel == null) {
			throw new IllegalArgumentException("actorLabel is required");
		}
		objectId = normalizeText(objectId, MAX_OBJECT_ID);
		sourceIp = normalizeIp(sourceIp);
		correlationId = (correlationId != null && CORRELATION_ID_PATTERN.matcher(correlationId).matches())
				? correlationId : null;
		requestKey = ApiContract.isValidRequestKey(requestKey) ? requestKey : null;
	}

	public static Builder builder(AuditAction action, AuditObjectType objectType, AuditOutcome outcome) {
		return new Builder(action, objectType, outcome);
	}

	/**
	 * IP 리터럴만 받아 표준 표기로 바꾼다. 호스트 이름은 받지 않는다(DNS 조회 없음, JDK 22+ InetAddress.ofLiteral).
	 * IPv6 zone(%eth0)은 PostgreSQL inet이 받지 않으므로 제거한다. 형식이 맞지 않으면 null이다.
	 */
	private static String normalizeIp(String raw) {
		if (raw == null || raw.isEmpty() || raw.length() > MAX_IP_LITERAL) {
			return null;
		}
		try {
			String host = InetAddress.ofLiteral(raw).getHostAddress();
			int zone = host.indexOf('%');
			return (zone >= 0) ? host.substring(0, zone) : host;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static String normalizeText(String raw, int maxCodePoints) {
		if (raw == null) {
			return null;
		}
		// sanitize는 자를 때 "..."을 붙이므로 3자를 남겨 DB 길이 상한을 넘지 않게 한다.
		String value = AuditDetail.sanitize(raw, maxCodePoints - 3).strip();
		return value.isEmpty() ? null : value;
	}

	public static final class Builder {

		private final AuditAction action;
		private final AuditObjectType objectType;
		private final AuditOutcome outcome;
		private UUID actorUserId;
		private String actorLabel;
		private String objectId;
		private String sourceIp;
		private String correlationId;
		private String requestKey;
		private AuditDetail detail = AuditDetail.empty();

		private Builder(AuditAction action, AuditObjectType objectType, AuditOutcome outcome) {
			this.action = action;
			this.objectType = objectType;
			this.outcome = outcome;
		}

		/** 로그인 사용자 행위. */
		public Builder actorUser(UUID userId, String loginId) {
			this.actorUserId = userId;
			this.actorLabel = loginId;
			return this;
		}

		/** 사용자 계정이 아닌 주체(수집기, 시스템, 로그인 실패 시 입력된 ID 등). */
		public Builder actorLabel(String label) {
			this.actorUserId = null;
			this.actorLabel = label;
			return this;
		}

		public Builder objectId(Object id) {
			this.objectId = (id == null) ? null : String.valueOf(id);
			return this;
		}

		public Builder sourceIp(String ip) {
			this.sourceIp = ip;
			return this;
		}

		public Builder correlationId(String traceId) {
			this.correlationId = traceId;
			return this;
		}

		public Builder requestKey(String key) {
			this.requestKey = key;
			return this;
		}

		public Builder detail(AuditDetail value) {
			this.detail = (value == null) ? AuditDetail.empty() : value;
			return this;
		}

		public AuditEntry build() {
			return new AuditEntry(actorUserId, actorLabel, action, objectType, objectId, outcome,
					sourceIp, correlationId, requestKey, detail.toJsonb());
		}

	}

}
