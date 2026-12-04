package com.security.web.api.validation;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 수정 요청의 expectedRevision 검증. 필수이며 0 이상이어야 한다(설계서 v1.4 §4.3).
 * <p>
 * 형식 검증만 한다. 현재 revision과 다르면 서비스가 {@code REVISION_CONFLICT}(409)로 응답한다.
 */
@Documented
@Constraint(validatedBy = {})
@Target({ FIELD, METHOD, PARAMETER, ANNOTATION_TYPE })
@Retention(RUNTIME)
@NotNull
@PositiveOrZero
@ReportAsSingleViolation
public @interface ExpectedRevision {

	String message() default "revision 값이 필요합니다.";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
