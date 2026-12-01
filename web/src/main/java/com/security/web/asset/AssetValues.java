package com.security.web.asset;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 자산 입력값 정규화·형식 검사(UI-03 F01, F02, F08, F09, 기획안 v0.4 §5.1).
 * <p>
 * 반환값이 null이면 형식이 맞지 않는 값이다(호출 측이 필드 오류로 응답). 값은 DB 제약(V002)보다 좁거나 같게 검사한다.
 * 주소는 DNS 조회를 하지 않는다. 형식만 확인하고 실제 접속 허용 여부는 수집기 정책이 따로 정한다.
 */
final class AssetValues {

	static final int NAME_MAX = 100;
	static final int OWNER_MAX = 100;
	static final int DESCRIPTION_MAX = 1000;
	static final int REASON_MAX = 500;
	static final int ADDRESS_MAX = 253;

	/** 형식 오류 표시용 값(항상 같은 참조). DB에 저장하지 않는다. {@link #isInvalid(String)}로 확인한다. */
	static final String INVALID = "\u0000invalid";

	/** 0~255, 앞자리 0 없음(예: 010은 거부). 8진수 해석 차이로 다른 주소가 되는 것을 막는다. */
	private static final String OCTET = "(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])";
	private static final Pattern IPV4 = Pattern.compile("^" + OCTET + "(\\." + OCTET + "){3}$");
	private static final Pattern HOST_LABEL = Pattern.compile("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$");
	private static final Pattern ALL_DIGITS_AND_DOTS = Pattern.compile("^[0-9.]+$");
	/** asset_endpoints.network_zone 제약과 같다. */
	private static final Pattern ZONE = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{0,31}$");

	private AssetValues() {
	}

	static boolean isInvalid(String value) {
		return value == INVALID;
	}

	/**
	 * IP/FQDN을 정규화한다: 앞뒤 공백 제거, 소문자, IPv6 대괄호·끝의 점 제거, IPv6 표준 표기.
	 * IPv6 zone(%eth0), 포트(host:22), 경로·스킴·공백은 거부한다.
	 */
	static String normalizeAddress(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip().toLowerCase(Locale.ROOT);
		if (value.startsWith("[") && value.endsWith("]")) {
			value = value.substring(1, value.length() - 1);
		}
		if (value.isEmpty() || value.length() > ADDRESS_MAX) {
			return null;
		}
		if (value.indexOf(':') >= 0) {
			return normalizeIpv6(value);
		}
		if (IPV4.matcher(value).matches()) {
			return value;
		}
		if (value.endsWith(".")) {
			value = value.substring(0, value.length() - 1);
		}
		// 숫자와 점만 있는 값은 IPv4 형식 오류로 본다(예: 10.1.1, 300.1.1.1). 호스트 이름으로 받지 않는다.
		if (value.isEmpty() || ALL_DIGITS_AND_DOTS.matcher(value).matches()) {
			return null;
		}
		for (String label : value.split("\\.", -1)) {
			if (!HOST_LABEL.matcher(label).matches()) {
				return null;
			}
		}
		return value;
	}

	private static String normalizeIpv6(String value) {
		if (value.indexOf('%') >= 0 || !value.matches("^[0-9a-f:.]+$")) {
			return null;
		}
		try {
			// JDK 22+: 리터럴만 해석하며 DNS 조회를 하지 않는다.
			InetAddress address = InetAddress.ofLiteral(value);
			if (!(address instanceof Inet6Address)) {
				return null;
			}
			return compressIpv6(address.getHostAddress().toLowerCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/**
	 * RFC 5952 표기: JDK가 돌려주는 8개 그룹(앞자리 0 없음, 예: 2001:db8:0:0:0:0:0:10)에서
	 * 가장 긴 연속 0 그룹(2개 이상, 같은 길이면 앞쪽)을 "::"로 줄인다(예: 2001:db8::10).
	 * 사용자가 흔히 쓰는 표기와 같게 저장해 화면 표시·검색이 입력과 맞게 한다. 같은 주소는 항상 같은 문자열이 된다.
	 */
	static String compressIpv6(String full) {
		String[] groups = full.split(":", -1);
		if (groups.length != 8) {
			return full;
		}
		int bestStart = -1;
		int bestLength = 0;
		for (int i = 0; i < groups.length;) {
			if (!"0".equals(groups[i])) {
				i++;
				continue;
			}
			int start = i;
			while (i < groups.length && "0".equals(groups[i])) {
				i++;
			}
			if (i - start > bestLength) {
				bestStart = start;
				bestLength = i - start;
			}
		}
		if (bestLength < 2) {
			return full;
		}
		String head = String.join(":", Arrays.copyOfRange(groups, 0, bestStart));
		String tail = String.join(":", Arrays.copyOfRange(groups, bestStart + bestLength, groups.length));
		return head + "::" + tail;
	}

	/** 구역 코드: 대문자로 바꾸고 형식을 확인한다. 빈 값은 구역 없음(null). 형식 오류는 {@link #INVALID}. */
	static String normalizeZone(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String value = raw.strip().toUpperCase(Locale.ROOT);
		return ZONE.matcher(value).matches() ? value : INVALID;
	}

	/**
	 * 한 줄 텍스트(자산명, 담당자): 앞뒤 공백 제거, 제어문자 금지, 길이 제한. 빈 값은 null(선택 항목은 값 없음).
	 * 형식 오류는 {@link #INVALID}.
	 */
	static String singleLine(String raw, int max) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip();
		if (value.isEmpty()) {
			return null;
		}
		if (value.codePointCount(0, value.length()) > max || hasControl(value, false)) {
			return INVALID;
		}
		return value;
	}

	/** 여러 줄 텍스트(설명, 사유, 근거): 줄바꿈·탭만 허용한다. 빈 값은 null, 형식 오류는 {@link #INVALID}. */
	static String multiLine(String raw, int max) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip();
		if (value.isEmpty()) {
			return null;
		}
		if (value.codePointCount(0, value.length()) > max || hasControl(value, true)) {
			return INVALID;
		}
		return value;
	}

	private static boolean hasControl(String value, boolean allowLineBreaks) {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (allowLineBreaks && (c == '\n' || c == '\r' || c == '\t')) {
				continue;
			}
			if (c < 0x20 || (c >= 0x7F && c <= 0x9F) || c == ' ' || c == ' ') {
				return true;
			}
		}
		return false;
	}

}
