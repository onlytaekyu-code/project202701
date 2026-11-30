package com.security.common.error;

import java.util.Objects;

/**
 * 필드 검증 오류 1건.
 * <p>
 * 입력값(rejected value)은 담지 않는다. 비밀번호 등 민감한 입력이 응답과 로그로 되돌아가지 않게 한다.
 *
 * @param field   요청 필드 경로(예: {@code name}, {@code items[0].assetId})
 * @param code    검증 규칙 코드(예: {@code NotBlank}, {@code Size}, {@code TYPE_MISMATCH})
 * @param message 사용자 표시 문구(고정 문구만 사용)
 */
public record FieldErrorItem(String field, String code, String message) {

	public FieldErrorItem {
		Objects.requireNonNull(field, "field");
		Objects.requireNonNull(code, "code");
		Objects.requireNonNull(message, "message");
	}

}
