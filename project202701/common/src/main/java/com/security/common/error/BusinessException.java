package com.security.common.error;

import java.util.List;
import java.util.Objects;

/**
 * 업무 규칙 위반을 계약된 오류 코드로 전달하는 예외.
 * <p>
 * 서비스는 revision 불일치, 권한 없음, 상태 전이 불가, 대상 없음 등 예상 가능한 실패를 이 예외로 던지고,
 * 웹 계층이 {@link ErrorResponse}로 변환한다. 사용자 응답에는 {@link ErrorCode#defaultMessage()}만 나간다.
 * <p>
 * {@code logDetail}은 서버 로그에만 남는다. 비밀번호, 토큰, 원격 출력 원문을 넣지 않는다.
 */
public class BusinessException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final ErrorCode errorCode;
	private final List<FieldErrorItem> fieldErrors;

	public BusinessException(ErrorCode errorCode) {
		this(errorCode, null, List.of());
	}

	public BusinessException(ErrorCode errorCode, String logDetail) {
		this(errorCode, logDetail, List.of());
	}

	public BusinessException(ErrorCode errorCode, String logDetail, List<FieldErrorItem> fieldErrors) {
		super(logDetail == null ? errorCode.name() : errorCode.name() + ": " + logDetail);
		this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
		this.fieldErrors = (fieldErrors == null) ? List.of() : List.copyOf(fieldErrors);
	}

	public ErrorCode getErrorCode() {
		return errorCode;
	}

	public List<FieldErrorItem> getFieldErrors() {
		return fieldErrors;
	}

}
