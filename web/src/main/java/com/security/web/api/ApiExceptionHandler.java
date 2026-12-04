package com.security.web.api;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.ErrorResponse;
import com.security.common.error.FieldErrorItem;
import com.security.web.support.TraceIds;

import jakarta.servlet.http.HttpServletRequest;

/**
 * JSON API(com.security.web.api 패키지 컨트롤러)의 예외를 공통 오류 응답으로 바꾼다(기획안 v0.4 §12.1).
 * <p>
 * 응답 원칙:
 * <ul>
 * <li>본문은 {@link ErrorResponse}(code, message, fieldErrors, traceId)만 보낸다.</li>
 * <li>예외 메시지, SQL, 제약 이름, 입력값, 스택 트레이스를 응답에 넣지 않는다. 원인은 traceId로 서버 로그에서 찾는다.</li>
 * <li>Content-Type을 application/json으로 고정해 Accept 헤더와 관계없이 오류 본문을 보낸다.</li>
 * </ul>
 * 컨트롤러에 도달하기 전에 생긴 오류(경로 없음 등)는 {@link com.security.web.error.AppErrorController}가 같은 형식으로 응답한다.
 * 업무 결과의 감사 기록(DENIED, FAILURE)은 이 클래스가 아니라 각 서비스가 남긴다.
 */
@RestControllerAdvice(basePackageClasses = ApiExceptionHandler.class)
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/** 응답에 담는 필드 오류 상한(큰 요청의 응답 크기 제한). */
	static final int MAX_FIELD_ERRORS = 50;

	/** 보호 트리거(P27_*)가 쓰는 SQLSTATE(object_not_in_prerequisite_state). 상태가 바뀌어 처리할 수 없는 경우다. */
	private static final String SQLSTATE_TRIGGER_REJECTED = "55000";

	private static final String TYPE_MISMATCH = "TYPE_MISMATCH";
	private static final String REQUIRED = "REQUIRED";

	@ExceptionHandler(BusinessException.class)
	ResponseEntity<ErrorResponse> handleBusiness(BusinessException ex, HttpServletRequest request) {
		ErrorCode code = ex.getErrorCode();
		if (code == ErrorCode.STORAGE_UNAVAILABLE) {
			// 설정 상태(저장 위치 없음·사용 불가)라 스택은 남기지 않는다. 파일 입출력 원인은 발생한 곳에서 이미 기록한다.
			log.warn("Business failure: {}", ex.getMessage());
		} else if (code.httpStatus() >= 500) {
			log.error("Business failure: {}", ex.getMessage(), ex);
		} else {
			log.info("Business rejection: {}", ex.getMessage());
		}
		return respond(code, ex.getFieldErrors(), request);
	}

	/**
	 * 메서드 보안(@PreAuthorize) 거부는 여기서 응답하지 않고 다시 던진다. 아래 {@code Exception} 처리기가 500으로 바꾸지 않게 하고,
	 * Spring Security(ExceptionTranslationFilter → SecurityErrorHandler)가 403 JSON 응답과 권한 거부 감사(ACCESS, DENIED)를 맡는다.
	 */
	@ExceptionHandler(AccessDeniedException.class)
	void rethrowAccessDenied(AccessDeniedException ex) {
		throw ex;
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
		List<FieldErrorItem> items = new ArrayList<>();
		for (FieldError error : ex.getBindingResult().getFieldErrors()) {
			items.add(toItem(error.getField(), error.getCode(), error.getDefaultMessage()));
		}
		for (ObjectError error : ex.getBindingResult().getGlobalErrors()) {
			items.add(toItem("", error.getCode(), error.getDefaultMessage()));
		}
		return respond(ErrorCode.VALIDATION_FAILED, items, request);
	}

	/** 요청 파라미터, 경로 변수, 헤더 검증(@Validated 없이 메서드 파라미터 제약) 실패. */
	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ErrorResponse> handleParameterValidation(HandlerMethodValidationException ex,
			HttpServletRequest request) {
		List<FieldErrorItem> items = new ArrayList<>();
		for (ParameterValidationResult result : ex.getParameterValidationResults()) {
			if (result instanceof ParameterErrors errors) {
				for (FieldError error : errors.getFieldErrors()) {
					items.add(toItem(error.getField(), error.getCode(), error.getDefaultMessage()));
				}
				continue;
			}
			String name = parameterName(result.getMethodParameter());
			for (MessageSourceResolvable error : result.getResolvableErrors()) {
				items.add(toItem(name, lastCode(error), error.getDefaultMessage()));
			}
		}
		return respond(ErrorCode.VALIDATION_FAILED, items, request);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
		String name = parameterName(ex.getParameter());
		return respond(ErrorCode.VALIDATION_FAILED, List.of(toItem(name, TYPE_MISMATCH, "형식이 올바르지 않습니다.")), request);
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex,
			HttpServletRequest request) {
		return respond(ErrorCode.VALIDATION_FAILED,
				List.of(toItem(ex.getParameterName(), REQUIRED, "필수 값입니다.")), request);
	}

	@ExceptionHandler(MissingRequestHeaderException.class)
	ResponseEntity<ErrorResponse> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
		return respond(ErrorCode.VALIDATION_FAILED, List.of(toItem(ex.getHeaderName(), REQUIRED, "필수 값입니다.")), request);
	}

	/** 본문 JSON 형식 오류, 허용되지 않은 필드(fail-on-unknown-properties), 타입 불일치. 파서 메시지는 응답하지 않는다. */
	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
		log.info("Unreadable request body: {}", ex.getClass().getSimpleName());
		return respond(ErrorCode.MALFORMED_REQUEST, List.of(), request);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
			HttpServletRequest request) {
		return respond(ErrorCode.METHOD_NOT_ALLOWED, List.of(), request);
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
			HttpServletRequest request) {
		return respond(ErrorCode.UNSUPPORTED_MEDIA_TYPE, List.of(), request);
	}

	@ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
	ResponseEntity<ErrorResponse> handleNotAcceptable(HttpMediaTypeNotAcceptableException ex, HttpServletRequest request) {
		return respond(ErrorCode.NOT_ACCEPTABLE, List.of(), request);
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<ErrorResponse> handleUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request) {
		return respond(ErrorCode.PAYLOAD_TOO_LARGE, List.of(), request);
	}

	/**
	 * 유일 제약 위반. 서비스가 사전 확인한 뒤에도 동시 요청으로 생길 수 있다.
	 * 요청 키 중복, 자산별 활성 작업 중복 등 원인별 응답이 필요하면 서비스에서 {@link BusinessException}으로 바꾼다.
	 */
	@ExceptionHandler(DuplicateKeyException.class)
	ResponseEntity<ErrorResponse> handleDuplicateKey(DuplicateKeyException ex, HttpServletRequest request) {
		log.warn("Unique constraint conflict: sqlState={}", rootSqlState(ex));
		return respond(ErrorCode.STATE_CONFLICT, List.of(), request);
	}

	/**
	 * CHECK, FK, NOT NULL 위반. 서버 입력 검증이 먼저 막아야 하므로 경고 로그로 남겨 검증 누락을 찾는다.
	 * PostgreSQL 무결성 오류 메시지에는 행 값("Failing row contains", "Key (...)=(...)")이 들어가므로
	 * 예외 객체를 로그에 넘기지 않고 SQLSTATE만 남긴다(유일 제약 위반도 같다).
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
		log.warn("Data integrity violation passed request validation: sqlState={}", rootSqlState(ex));
		return respond(ErrorCode.VALIDATION_FAILED, List.of(), request);
	}

	/** 잠금 대기 초과, 교착, 직렬화 실패. 최신 상태를 다시 조회한 뒤 재시도하게 한다. */
	@ExceptionHandler(ConcurrencyFailureException.class)
	ResponseEntity<ErrorResponse> handleConcurrency(ConcurrencyFailureException ex, HttpServletRequest request) {
		log.warn("Concurrency failure: sqlState={}", rootSqlState(ex));
		return respond(ErrorCode.STATE_CONFLICT, List.of(), request);
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
		if (SQLSTATE_TRIGGER_REJECTED.equals(rootSqlState(ex))) {
			// 보호 트리거 거부(종료된 작업, 확정된 규칙 버전, 해제된 보정 등): 상태가 바뀐 것이므로 409
			log.warn("Protected state change rejected by database trigger");
			return respond(ErrorCode.STATE_CONFLICT, List.of(), request);
		}
		if (ex instanceof org.springframework.web.ErrorResponse springError) {
			// ResponseStatusException 등 상태 코드가 정해진 Spring 예외는 그 상태를 유지하고 본문만 공통 형식으로 바꾼다.
			int status = springError.getStatusCode().value();
			if (status < 500) {
				log.info("Request rejected with status {}: {}", status, ex.getClass().getSimpleName());
			} else {
				log.error("Request failed with status {}", status, ex);
			}
			return respond(status, ErrorCode.fromHttpStatus(status), List.of(), request);
		}
		log.error("Unhandled exception", ex);
		return respond(ErrorCode.INTERNAL_ERROR, List.of(), request);
	}

	private static ResponseEntity<ErrorResponse> respond(ErrorCode code, List<FieldErrorItem> fieldErrors,
			HttpServletRequest request) {
		return respond(code.httpStatus(), code, fieldErrors, request);
	}

	private static ResponseEntity<ErrorResponse> respond(int status, ErrorCode code, List<FieldErrorItem> fieldErrors,
			HttpServletRequest request) {
		List<FieldErrorItem> sorted = fieldErrors.stream()
				.sorted(Comparator.comparing(FieldErrorItem::field).thenComparing(FieldErrorItem::code))
				.limit(MAX_FIELD_ERRORS)
				.toList();
		ErrorResponse body = ErrorResponse.of(code, sorted, TraceIds.fromRequest(request));
		return ResponseEntity.status(status)
				.contentType(MediaType.APPLICATION_JSON)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.PRAGMA, "no-cache")
				.body(body);
	}

	private static FieldErrorItem toItem(String field, String code, String message) {
		String safeCode = (code == null || code.isBlank()) ? "INVALID" : code;
		String safeMessage = (message == null || message.isBlank()) ? "값을 확인해 주세요." : message;
		return new FieldErrorItem(field == null ? "" : field, safeCode, safeMessage);
	}

	/** 메시지 코드 목록 중 가장 일반적인 코드(제약 이름, 예: NotBlank)를 쓴다. */
	private static String lastCode(MessageSourceResolvable error) {
		String[] codes = error.getCodes();
		return (codes == null || codes.length == 0) ? null : codes[codes.length - 1];
	}

	/** 요청에 쓰인 이름(@RequestParam, @PathVariable, @RequestHeader의 name)을 우선한다. */
	private static String parameterName(MethodParameter parameter) {
		if (parameter == null) {
			return "";
		}
		RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
		if (requestParam != null && !requestParam.name().isEmpty()) {
			return requestParam.name();
		}
		PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
		if (pathVariable != null && !pathVariable.name().isEmpty()) {
			return pathVariable.name();
		}
		RequestHeader requestHeader = parameter.getParameterAnnotation(RequestHeader.class);
		if (requestHeader != null && !requestHeader.name().isEmpty()) {
			return requestHeader.name();
		}
		String name = parameter.getParameterName();
		return (name == null) ? "" : name;
	}

	/** 원인 체인에서 SQLSTATE를 찾는다. 로그에는 SQL 원문 대신 SQLSTATE만 남긴다. */
	static String rootSqlState(Throwable ex) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof SQLException sql && sql.getSQLState() != null) {
				return sql.getSQLState();
			}
			if (t.getCause() == t) {
				break;
			}
		}
		return null;
	}

}
