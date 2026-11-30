package com.security.common.error;

import java.util.List;
import java.util.Objects;

/**
 * API 공통 오류 응답(기획안 v0.4 §12.1: code, message, fieldErrors, traceId).
 * <p>
 * 스택 트레이스, 예외 클래스, SQL, 내부 경로, 입력값을 포함하지 않는다.
 *
 * @param code        {@link ErrorCode} 이름
 * @param message     사용자 표시 문구
 * @param fieldErrors 필드 검증 오류. 없으면 빈 목록
 * @param traceId     서버 로그와 감사 로그(correlation_id)를 찾는 요청 식별자
 */
public record ErrorResponse(String code, String message, List<FieldErrorItem> fieldErrors, String traceId) {

	public ErrorResponse {
		Objects.requireNonNull(code, "code");
		Objects.requireNonNull(message, "message");
		fieldErrors = (fieldErrors == null) ? List.of() : List.copyOf(fieldErrors);
	}

	public static ErrorResponse of(ErrorCode errorCode, String traceId) {
		return new ErrorResponse(errorCode.name(), errorCode.defaultMessage(), List.of(), traceId);
	}

	public static ErrorResponse of(ErrorCode errorCode, List<FieldErrorItem> fieldErrors, String traceId) {
		return new ErrorResponse(errorCode.name(), errorCode.defaultMessage(), fieldErrors, traceId);
	}

}
