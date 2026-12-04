package com.security.web.inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import com.security.common.code.vuln.CodeGroup;
import com.security.common.error.FieldErrorItem;
import com.security.web.product.ProductNames;

/**
 * 공통코드 입력 규칙(sub01 SCR-17 공통코드 탭 "분류 코드·라벨·순서", D-063-12). DB 없는 순수 함수이며 단위 테스트로 확인한다.
 * 코드 값은 영문 대문자로 시작하는 대문자·숫자·밑줄 2~32자이며 등록 후 바꾸지 않는다. 라벨 50자, 순서 1~9999.
 */
public final class CodeRules {

	static final int MAX_LABEL = 50;
	static final int MIN_SORT = 1;
	static final int MAX_SORT = 9999;
	private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,31}$");

	private CodeRules() {
	}

	/** URL 경로의 그룹(product-category, asset-type) 또는 enum 이름. 모르는 값은 null. */
	public static CodeGroup group(String raw) {
		if (raw == null) {
			return null;
		}
		return OrganizationRules.parse(CodeGroup.class, raw.strip().replace('-', '_').toUpperCase(Locale.ROOT));
	}

	public static String label(String raw) {
		return ProductNames.display(raw);
	}

	public static List<FieldErrorItem> errors(String code, boolean checkCode, String label, Integer sortOrder) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (checkCode && (code == null || !CODE.matcher(code).matches())) {
			errors.add(new FieldErrorItem("code", "FORMAT", "코드는 영문 대문자로 시작하는 대문자·숫자·밑줄 2~32자입니다."));
		}
		if (label == null) {
			errors.add(new FieldErrorItem("label", "REQUIRED", "라벨을 입력해 주세요."));
		} else if (label.length() > MAX_LABEL) {
			errors.add(new FieldErrorItem("label", "TOO_LONG", "50자 이내로 입력해 주세요."));
		}
		if (sortOrder == null || sortOrder < MIN_SORT || sortOrder > MAX_SORT) {
			errors.add(new FieldErrorItem("sortOrder", "RANGE", "순서는 1~9999입니다."));
		}
		return errors;
	}

}
