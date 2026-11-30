package com.security.web.api.validation;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import com.security.common.api.ApiContract;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 변경 요청의 멱등성 키(requestKey) 검증. 필수이며 {@link ApiContract#REQUEST_KEY_REGEX} 형식이어야 한다(T-34).
 * <p>
 * 오류 코드는 {@code RequestKey} 하나로 보고한다. 메시지에 입력값을 넣지 않는다(D-013).
 * 같은 키의 재요청 판단(이전 결과 반환 또는 409)은 각 서비스가 DB 유일 제약과 함께 처리한다.
 */
@Documented
@Constraint(validatedBy = {})
@Target({ FIELD, METHOD, PARAMETER, ANNOTATION_TYPE })
@Retention(RUNTIME)
@NotNull
@Pattern(regexp = ApiContract.REQUEST_KEY_REGEX)
@ReportAsSingleViolation
public @interface RequestKey {

	String message() default "요청 키 형식이 올바르지 않습니다.";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
