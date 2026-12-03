package com.security.web.product;

import java.util.regex.Pattern;

/**
 * 숫자 점 형식 버전의 형식 검사와 비교(sub01 §4.2 "일반 숫자 점 버전은 토큰 숫자 비교").
 * <p>
 * 승인 규칙의 입력 검사(하한이 상한보다 크지 않은지, 계열 안의 값인지)에만 쓴다. 점검 판정용 비교기는 DEV-05에서 만든다.
 * 입력 검사에서는 생략한 자리를 0으로 본다(2.39 = 2.39.0). 제품의 생략 자리 처리(D-047-9)는 판정 때 적용한다.
 */
public final class NumericVersions {

	/** 자리 1~10개, 자리마다 숫자 1~9자리. 선행 0은 허용한다(제조사 표기 그대로). */
	private static final Pattern NUMERIC = Pattern.compile("^[0-9]{1,9}([.][0-9]{1,9}){0,9}$");

	private NumericVersions() {
	}

	public static boolean isNumeric(String value) {
		return value != null && NUMERIC.matcher(value).matches();
	}

	/**
	 * 생략 자리를 0으로 보고 비교한다.
	 *
	 * @throws IllegalArgumentException 숫자 점 형식이 아닐 때
	 */
	public static int compare(String left, String right) {
		long[] a = parse(left);
		long[] b = parse(right);
		int length = Math.max(a.length, b.length);
		for (int i = 0; i < length; i++) {
			long x = i < a.length ? a[i] : 0;
			long y = i < b.length ? b[i] : 0;
			if (x != y) {
				return Long.compare(x, y);
			}
		}
		return 0;
	}

	/** version이 branch 계열(branch의 자리로 시작)인지. 예: 7.2.15는 7.2 계열, 7.20은 아니다. */
	public static boolean inBranch(String version, String branch) {
		long[] v = parse(version);
		long[] b = parse(branch);
		if (v.length < b.length) {
			return false;
		}
		for (int i = 0; i < b.length; i++) {
			if (v[i] != b[i]) {
				return false;
			}
		}
		return true;
	}

	private static long[] parse(String value) {
		if (!isNumeric(value)) {
			throw new IllegalArgumentException("not a numeric dotted version");
		}
		String[] parts = value.split("[.]");
		long[] numbers = new long[parts.length];
		for (int i = 0; i < parts.length; i++) {
			numbers[i] = Long.parseLong(parts[i]);
		}
		return numbers;
	}

}
