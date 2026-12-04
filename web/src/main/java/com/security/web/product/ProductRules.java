package com.security.web.product;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.security.common.code.vuln.OmittedComponent;
import com.security.common.code.vuln.ProductVersionScheme;
import com.security.common.error.FieldErrorItem;

/**
 * 표준 제품·별칭 입력 규칙(sub01 SCR-17, D-047-9, D-050). DB 없는 순수 함수이며 단위 테스트로 확인한다.
 */
public final class ProductRules {

	static final int MAX_NAME = 200;
	static final int MAX_IDENTIFIER = 500;
	static final int MAX_REASON = 1000;

	/** CPE 2.3 문자열 형식만 본다(D-050-4). 공백·제어문자는 허용하지 않는다. */
	private static final Pattern CPE = Pattern.compile("^cpe:2[.]3:[aho*-]:[^\\s\\p{Cc}]{1,490}$");
	/** PURL 형식만 본다(pkg:type/...). */
	private static final Pattern PURL = Pattern.compile("^pkg:[a-z0-9.+-]+/[^\\s\\p{Cc}]{1,490}$");

	private ProductRules() {
	}

	/**
	 * 표준 제품 입력(정리 후).
	 *
	 * @param vendorName       제조사명
	 * @param productName      제품명
	 * @param categoryCode     제품 분류 코드
	 * @param versionScheme    버전 비교 방식
	 * @param omittedComponent 생략 자리 처리(숫자 점 형식일 때만)
	 * @param cpe              CPE 2.3(선택)
	 * @param purl             PURL(선택)
	 */
	public record ProductInput(String vendorName, String productName, String categoryCode, String versionScheme,
			String omittedComponent, String cpe, String purl) {
	}

	/** 표시용 공백 정리와 빈 값 null 처리. */
	public static ProductInput clean(ProductInput input) {
		return new ProductInput(ProductNames.display(input.vendorName()), ProductNames.display(input.productName()),
				strip(input.categoryCode()), strip(input.versionScheme()), strip(input.omittedComponent()),
				strip(input.cpe()), strip(input.purl()));
	}

	public static List<FieldErrorItem> errors(ProductInput input, Set<String> activeCategories) {
		List<FieldErrorItem> errors = new ArrayList<>();
		name(errors, "vendorName", input.vendorName(), "제조사명");
		name(errors, "productName", input.productName(), "제품명");
		if (input.categoryCode() == null || !activeCategories.contains(input.categoryCode())) {
			errors.add(new FieldErrorItem("categoryCode", "NOT_ALLOWED", "제품 분류를 고르세요."));
		}
		ProductVersionScheme scheme = parse(ProductVersionScheme.class, input.versionScheme());
		if (scheme == null) {
			errors.add(new FieldErrorItem("versionScheme", "NOT_ALLOWED", "버전 비교 방식을 고르세요."));
		} else if (scheme == ProductVersionScheme.NUMERIC_DOTTED) {
			if (parse(OmittedComponent.class, input.omittedComponent()) == null) {
				errors.add(new FieldErrorItem("omittedComponent", "REQUIRED", "숫자 점 형식은 생략 자리 처리를 고르세요."));
			}
		} else if (input.omittedComponent() != null) {
			errors.add(new FieldErrorItem("omittedComponent", "NOT_ALLOWED", "생략 자리 처리는 숫자 점 형식에만 지정합니다."));
		}
		if (input.cpe() != null && (input.cpe().length() > MAX_IDENTIFIER || !CPE.matcher(input.cpe()).matches())) {
			errors.add(new FieldErrorItem("cpe", "FORMAT", "CPE는 cpe:2.3:a:제조사:제품:… 형식입니다."));
		}
		if (input.purl() != null && (input.purl().length() > MAX_IDENTIFIER || !PURL.matcher(input.purl()).matches())) {
			errors.add(new FieldErrorItem("purl", "FORMAT", "PURL은 pkg:유형/이름 형식입니다."));
		}
		return errors;
	}

	/** CPE 2.3 형식인지(설치 제품 입력도 같은 규칙, D-063). null은 false. */
	public static boolean validCpe(String value) {
		return value != null && value.length() <= MAX_IDENTIFIER && CPE.matcher(value).matches();
	}

	/** PURL 형식인지. null은 false. */
	public static boolean validPurl(String value) {
		return value != null && value.length() <= MAX_IDENTIFIER && PURL.matcher(value).matches();
	}

	/** 제안 값이 하나도 없는지(V010 전 요청). */
	public static boolean isEmpty(ProductInput input) {
		return input == null || (input.vendorName() == null && input.productName() == null && input.categoryCode() == null
				&& input.versionScheme() == null && input.omittedComponent() == null && input.cpe() == null
				&& input.purl() == null);
	}

	/** 정규화한 제조사·제품명이 같은지(원문 이름을 별칭으로 넣을 필요가 있는지 판단). */
	public static boolean sameName(String vendorA, String productA, String vendorB, String productB) {
		return ProductNames.normalize(vendorA).equals(ProductNames.normalize(vendorB))
				&& ProductNames.normalize(productA).equals(ProductNames.normalize(productB));
	}

	/** 별칭 입력 검사. 제조사 별칭은 비워 둘 수 있다. */
	public static List<FieldErrorItem> aliasErrors(String vendorAlias, String productAlias) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (vendorAlias != null && vendorAlias.length() > MAX_NAME) {
			errors.add(new FieldErrorItem("vendorAlias", "TOO_LONG", "200자 이내로 입력해 주세요."));
		}
		name(errors, "productAlias", productAlias, "제품명 별칭");
		return errors;
	}

	/** 버전 규칙(비교 방식·생략 자리 처리)이 바뀌는지. 바뀌면 사유 필수·영향 규칙 표시(D-047-9). */
	public static boolean schemeChanged(String oldScheme, String oldOmitted, String newScheme, String newOmitted) {
		return !java.util.Objects.equals(oldScheme, newScheme) || !java.util.Objects.equals(oldOmitted, newOmitted);
	}

	/**
	 * 승인 규칙의 버전 값이 새 비교 방식에 맞는지. 숫자 점 형식이면 모든 값이 숫자 점 형식이어야 한다.
	 * 제조사 고유·비교 불가는 값 형식을 따지지 않는다(자동 비교하지 않음).
	 */
	public static boolean fits(String scheme, List<String> versionValues) {
		if (!ProductVersionScheme.NUMERIC_DOTTED.name().equals(scheme)) {
			return true;
		}
		for (String value : versionValues) {
			if (value != null && !NumericVersions.isNumeric(value)) {
				return false;
			}
		}
		return true;
	}

	private static void name(List<FieldErrorItem> errors, String field, String value, String label) {
		if (value == null || ProductNames.normalize(value).isEmpty()) {
			errors.add(new FieldErrorItem(field, "REQUIRED", label + "을(를) 입력해 주세요."));
		} else if (value.length() > MAX_NAME) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", "200자 이내로 입력해 주세요."));
		}
	}

	static <E extends Enum<E>> E parse(Class<E> type, String value) {
		if (value == null) {
			return null;
		}
		for (E constant : type.getEnumConstants()) {
			if (constant.name().equals(value)) {
				return constant;
			}
		}
		return null;
	}

	static String strip(String value) {
		if (value == null) {
			return null;
		}
		String stripped = value.strip();
		return stripped.isEmpty() ? null : stripped;
	}

}
