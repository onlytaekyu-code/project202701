package com.security.web.inventory;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.security.common.code.vuln.AssetStatus;
import com.security.common.error.FieldErrorItem;
import com.security.web.product.ProductNames;

/**
 * 자산 입력 규칙(sub01 SCR-08, D-063 AI 진행 3). DB 없는 순수 함수이며 단위 테스트로 확인한다.
 * <ul>
 * <li>호스트명(서버 hostname 또는 장비 식별명): 필수, 200자. 같은 시스템 안에서 정규화 값 고유(서비스).</li>
 * <li>IP: 선택, 최대 16개, IPv4·IPv6 표기만 허용(이름 해석하지 않음). 정규화·중복 제거해 저장하며 식별 키로 쓰지 않는다.</li>
 * <li>자산 유형은 사용 중 공통코드(수정 때는 현재 값 유지 허용).</li>
 * </ul>
 */
public final class AssetRules {

	static final int MAX_HOSTNAME = 200;
	static final int MAX_ROLE = 100;
	static final int MAX_NOTE = 1000;
	static final int MAX_IPS = 16;
	static final int MAX_IP_LENGTH = 45;
	/** 임시 논리 자산 유형(D-063-8, 예약 코드). */
	public static final String LOGICAL = "LOGICAL";

	private static final Pattern IPV4 = Pattern
			.compile("^(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])(\\.(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])){3}$");
	/** IPv6 표기에 쓰는 문자만(영역 ID %, 괄호, 접두 길이 / 불가). */
	private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

	private AssetRules() {
	}

	/**
	 * 자산 입력.
	 *
	 * @param ipAddresses IP 문자열 목록(null 가능)
	 */
	public record AssetInput(UUID systemId, String hostname, String assetType, String role, List<String> ipAddresses,
			String note) {
	}

	public static AssetInput clean(AssetInput input) {
		List<String> ips = new ArrayList<>();
		if (input.ipAddresses() != null) {
			for (String ip : input.ipAddresses()) {
				String value = OrganizationRules.strip(ip);
				if (value != null) {
					ips.add(value);
				}
			}
		}
		return new AssetInput(input.systemId(), ProductNames.display(input.hostname()),
				OrganizationRules.strip(input.assetType()), ProductNames.display(input.role()), ips,
				OrganizationRules.strip(input.note()));
	}

	/**
	 * @param allowedTypes 고를 수 있는 자산 유형(사용 중 + 수정 때 현재 값)
	 */
	public static List<FieldErrorItem> errors(AssetInput input, Set<String> allowedTypes) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (input.systemId() == null) {
			errors.add(new FieldErrorItem("systemId", "REQUIRED", "시스템을 고르세요."));
		}
		if (input.hostname() == null || ProductNames.normalize(input.hostname()).isEmpty()) {
			errors.add(new FieldErrorItem("hostname", "REQUIRED", "호스트명 또는 식별명을 입력해 주세요."));
		} else if (input.hostname().length() > MAX_HOSTNAME) {
			errors.add(new FieldErrorItem("hostname", "TOO_LONG", "200자 이내로 입력해 주세요."));
		}
		if (input.assetType() == null || !allowedTypes.contains(input.assetType())) {
			errors.add(new FieldErrorItem("assetType", "NOT_ALLOWED", "자산 유형을 고르세요."));
		}
		OrganizationRules.text(errors, "role", input.role(), MAX_ROLE);
		OrganizationRules.text(errors, "note", input.note(), MAX_NOTE);
		List<String> ips = input.ipAddresses() == null ? List.of() : input.ipAddresses();
		if (ips.size() > MAX_IPS) {
			errors.add(new FieldErrorItem("ipAddresses", "TOO_MANY", "IP는 16개까지 입력할 수 있습니다."));
		} else {
			for (String ip : ips) {
				if (normalizeIp(ip) == null) {
					errors.add(new FieldErrorItem("ipAddresses", "FORMAT", "IP 형식이 올바르지 않습니다: " + abbreviate(ip)));
					break;
				}
			}
		}
		return errors;
	}

	/**
	 * IP 표기를 정규화한다. IPv4는 점 네 자리 10진 표기만, IPv6는 표준 표기만(영역 ID 불가) 받는다. 이름 해석(DNS)을 하지 않는다.
	 *
	 * @return 정규화한 값(IPv4 그대로, IPv6 소문자 압축 표기). 형식이 아니면 null
	 */
	public static String normalizeIp(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip();
		if (value.isEmpty() || value.length() > MAX_IP_LENGTH) {
			return null;
		}
		if (IPV4.matcher(value).matches()) {
			return value;
		}
		if (!value.contains(":") || !IPV6_CHARS.matcher(value).matches()) {
			return null;
		}
		try {
			// ofLiteral은 표기만 해석하고 이름 조회를 하지 않는다(Java 22+).
			InetAddress address = Inet6Address.ofLiteral(value);
			return compressIpv6(address.getAddress());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** 정규화·중복 제거한 IP 목록(입력 순서 유지). 형식이 아닌 값은 뺀다(검사는 errors가 먼저 한다). */
	public static List<String> normalizeIps(List<String> raw) {
		Map<String, Boolean> unique = new LinkedHashMap<>();
		if (raw != null) {
			for (String ip : raw) {
				String value = normalizeIp(ip);
				if (value != null) {
					unique.putIfAbsent(value, Boolean.TRUE);
				}
			}
		}
		return List.copyOf(unique.keySet());
	}

	/** 자산 상태 변경 검사. 폐기는 사유 필수. */
	public static List<FieldErrorItem> statusErrors(String status, String reason) {
		List<FieldErrorItem> errors = new ArrayList<>();
		AssetStatus target = OrganizationRules.parse(AssetStatus.class, status);
		if (target == null) {
			errors.add(new FieldErrorItem("status", "NOT_ALLOWED", "상태를 고르세요."));
		} else if (target == AssetStatus.RETIRED && reason == null) {
			errors.add(new FieldErrorItem("reason", "REQUIRED", "폐기 사유를 입력해 주세요."));
		}
		OrganizationRules.text(errors, "reason", reason, OrganizationRules.MAX_REASON);
		return errors;
	}

	/** RFC 5952 형식(소문자, 가장 긴 0 묶음 하나를 ::로)으로 쓴다. IPv4 매핑 주소도 16진 표기로 쓴다. */
	static String compressIpv6(byte[] bytes) {
		if (bytes.length == 4) {
			return (bytes[0] & 0xff) + "." + (bytes[1] & 0xff) + "." + (bytes[2] & 0xff) + "." + (bytes[3] & 0xff);
		}
		int[] groups = new int[8];
		for (int i = 0; i < 8; i++) {
			groups[i] = ((bytes[i * 2] & 0xff) << 8) | (bytes[i * 2 + 1] & 0xff);
		}
		int bestStart = -1;
		int bestLength = 0;
		for (int i = 0; i < 8;) {
			if (groups[i] != 0) {
				i++;
				continue;
			}
			int start = i;
			while (i < 8 && groups[i] == 0) {
				i++;
			}
			if (i - start > bestLength) {
				bestStart = start;
				bestLength = i - start;
			}
		}
		if (bestLength < 2) {
			bestStart = -1;
		}
		StringBuilder out = new StringBuilder(39);
		for (int i = 0; i < 8; i++) {
			if (i == bestStart) {
				out.append(i == 0 ? "::" : ":");
				i += bestLength - 1;
				continue;
			}
			out.append(Integer.toHexString(groups[i]).toLowerCase(Locale.ROOT));
			if (i < 7) {
				out.append(':');
			}
		}
		return out.toString();
	}

	private static String abbreviate(String value) {
		String text = value == null ? "" : value.strip();
		return text.length() > 45 ? text.substring(0, 45) + "..." : text;
	}

}
