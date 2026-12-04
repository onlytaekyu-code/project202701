package com.security.persistence.type;

import java.util.Objects;

/**
 * jsonb 컬럼 값(JSON 문서 원문).
 * <p>
 * 직렬화는 호출 측이 담당하고, 형식 검증과 크기 상한은 DB(jsonb 입력 검사, pg_column_size CHECK)가 최종 확인한다.
 * 일반 String과 구분하여 {@link com.security.persistence.typehandler.JsonbTypeHandler}가 jsonb로 바인딩되게 한다.
 *
 * @param json JSON 문서 원문
 */
public record JsonbValue(String json) {

	public JsonbValue {
		Objects.requireNonNull(json, "json");
	}

	@Override
	public String toString() {
		// 로그에 내용이 그대로 찍히지 않게 길이만 표시한다.
		return "JsonbValue[length=" + json.length() + "]";
	}

}
