package com.security.common.error;

/**
 * API 오류 코드와 HTTP 상태(기획안 v0.4 §12.1, 설계서 v1.4 §4.3).
 * <p>
 * 사용자 응답의 message는 이 enum의 고정 문구만 사용한다. 예외 원문, SQL 오류, 입력값을 응답에 넣지 않는다.
 * 409는 원인별로 코드를 나누어 화면이 최신 재조회(REVISION_CONFLICT)와 상태 확인(STATE_CONFLICT)을 구분하게 한다.
 */
public enum ErrorCode {

	/** 400: 필드 검증 실패. fieldErrors에 필드별 사유를 담는다. */
	VALIDATION_FAILED(400, "입력값을 확인해 주세요."),
	/** 400: 본문 형식 오류, 허용되지 않은 필드, 타입 불일치 등 요청 자체를 해석할 수 없음. */
	MALFORMED_REQUEST(400, "요청 형식이 올바르지 않습니다."),
	/** 401: 로그인 필요. */
	UNAUTHENTICATED(401, "로그인이 필요합니다."),
	/** 403: 역할 또는 대상 객체 권한 없음. */
	FORBIDDEN(403, "이 작업을 수행할 권한이 없습니다."),
	/** 404: 대상 없음. 권한 없는 객체의 존재 여부를 드러내지 않아야 할 때도 사용한다. */
	NOT_FOUND(404, "대상을 찾을 수 없습니다."),
	/** 405: 허용되지 않은 HTTP 메서드. */
	METHOD_NOT_ALLOWED(405, "허용되지 않은 요청 방식입니다."),
	/** 406: 요청한 응답 형식(Accept)을 제공할 수 없음. */
	NOT_ACCEPTABLE(406, "요청한 응답 형식을 제공할 수 없습니다."),
	/** 409: expectedRevision 불일치. 화면은 최신 내용을 다시 조회한다. */
	REVISION_CONFLICT(409, "다른 사용자가 먼저 변경했습니다. 최신 내용을 다시 조회해 주세요."),
	/** 409: 현재 상태에서 허용되지 않는 전이(종료된 작업, 확정된 규칙 버전 등). */
	STATE_CONFLICT(409, "현재 상태에서는 처리할 수 없습니다. 최신 상태를 확인해 주세요."),
	/** 409: 같은 requestKey가 다른 내용의 요청에 이미 사용됨. */
	DUPLICATE_REQUEST(409, "이미 사용된 요청 키입니다. 화면을 새로 고친 뒤 다시 시도해 주세요."),
	/** 409: 업무 중복 기준(예: 자산의 환경·구역·주소·포트)에 걸리는 대상이 이미 있음. 임의 병합하지 않는다. */
	DUPLICATE_RESOURCE(409, "같은 기준의 대상이 이미 등록되어 있습니다. 기존 항목을 확인해 주세요."),
	/**
	 * 409: 사용자 확인이 필요한 상황(예: 같은 파일이 다른 기준월로 이미 업로드됨, D-039-3). fieldErrors의 code로 사유를 알리고,
	 * 화면은 확인을 받은 뒤 확인 값을 붙여 다시 요청한다.
	 */
	CONFIRMATION_REQUIRED(409, "확인이 필요한 내용이 있습니다. 내용을 확인한 뒤 다시 진행해 주세요."),
	/** 413: 요청 또는 업로드 크기 초과. */
	PAYLOAD_TOO_LARGE(413, "요청 크기가 허용 범위를 넘었습니다."),
	/** 415: 지원하지 않는 Content-Type. */
	UNSUPPORTED_MEDIA_TYPE(415, "지원하지 않는 요청 형식입니다."),
	/** 429: 요청 횟수 제한. */
	RATE_LIMITED(429, "요청이 많습니다. 잠시 후 다시 시도해 주세요."),
	/** 503: 파일 저장 위치가 설정되지 않았거나 사용할 수 없음(D-039-2). 관리자가 시스템 설정에서 고친다. */
	STORAGE_UNAVAILABLE(503, "파일 저장 위치가 설정되지 않았거나 사용할 수 없습니다. 관리자에게 문의해 주세요."),
	/** 500: 예상하지 못한 오류. 원인은 traceId로 서버 로그에서 확인한다. */
	INTERNAL_ERROR(500, "요청을 처리하지 못했습니다. 문제가 계속되면 trace ID와 함께 문의해 주세요.");

	private final int httpStatus;
	private final String defaultMessage;

	ErrorCode(int httpStatus, String defaultMessage) {
		this.httpStatus = httpStatus;
		this.defaultMessage = defaultMessage;
	}

	public int httpStatus() {
		return httpStatus;
	}

	public String defaultMessage() {
		return defaultMessage;
	}

	/**
	 * 컨트롤러 밖(서블릿 오류 페이지 등)에서 HTTP 상태만 알 때 대응하는 코드를 고른다.
	 * 정의되지 않은 4xx는 MALFORMED_REQUEST, 그 밖은 INTERNAL_ERROR로 일반화한다.
	 */
	public static ErrorCode fromHttpStatus(int status) {
		return switch (status) {
			case 400 -> MALFORMED_REQUEST;
			case 401 -> UNAUTHENTICATED;
			case 403 -> FORBIDDEN;
			case 404 -> NOT_FOUND;
			case 405 -> METHOD_NOT_ALLOWED;
			case 406 -> NOT_ACCEPTABLE;
			case 409 -> STATE_CONFLICT;
			case 413 -> PAYLOAD_TOO_LARGE;
			case 415 -> UNSUPPORTED_MEDIA_TYPE;
			case 429 -> RATE_LIMITED;
			default -> (status >= 400 && status < 500) ? MALFORMED_REQUEST : INTERNAL_ERROR;
		};
	}

}
