package com.security.web.inventory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

import com.security.common.code.vuln.ProductVersionScheme;
import com.security.common.code.vuln.SoftwareStatus;
import com.security.common.error.FieldErrorItem;
import com.security.web.product.NumericVersions;
import com.security.web.product.ProductNames;
import com.security.web.product.ProductRules;

/**
 * 설치 제품(제품 설치 인스턴스) 입력 규칙(sub01 SCR-08, §5.1, D-063-9·10·11). DB 없는 순수 함수이며 단위 테스트로 확인한다.
 * 수동 입력(DEV-03)과 표준 XLSX(DEV-04)가 같은 규칙을 쓴다(공통 입력 DTO).
 * <ul>
 * <li>제조사·제품·분류 필수. 표준 제품 연결은 서비스가 정한다(없으면 원문만, 여러 개면 확인 필요).</li>
 * <li>버전: 원본 문자열 그대로. 미확인은 NULL+UNKNOWN이며 "0", "latest", "최신", "미상" 같은 값을 버전으로 받지 않는다.</li>
 * <li>점검 제외는 사유 필수, 미사용은 근거 필수, 확인일은 날짜(미래 불가) 또는 "미상" 중 하나.</li>
 * <li>포트 1~65535 최대 16개, CPE·PURL은 형식만 본다.</li>
 * </ul>
 */
public final class SoftwareRules {

	static final int MAX_NAME = 200;
	static final int MAX_VERSION = 200;
	static final int MAX_DETAIL = 100;
	static final int MAX_ARCHITECTURE = 50;
	static final int MAX_PACKAGE = 200;
	static final int MAX_PATH = 500;
	static final int MAX_TEXT = 1000;
	static final int MAX_PORTS = 16;

	/** 모르는 버전을 대신해 적는 값. 버전으로 받지 않고 "미확인"을 고르게 한다(D-063-10). */
	private static final Set<String> UNKNOWN_WORDS = Set.of("0", "latest", "최신", "최신버전", "최신 버전", "unknown", "미확인",
			"미상", "모름", "-", "n/a", "na", "none", "null", "?");
	private static final Pattern SLASHES = Pattern.compile("[/\\\\]+");

	private SoftwareRules() {
	}

	/**
	 * 설치 제품 공통 입력(DEV-04 엑셀 행도 이 형태로 바꿔 넘긴다).
	 *
	 * @param productId       고른 표준 제품(없으면 원문 이름으로 서비스가 찾는다)
	 * @param versionUnknown  버전 미확인이면 true(versionRaw는 비워야 한다)
	 * @param status          IN_USE, NOT_USED, RETIRED(비우면 IN_USE)
	 * @param checkEnabled    점검 포함(비우면 true)
	 * @param verifiedOn      확인일 YYYY-MM-DD
	 * @param verifiedUnknown 확인일 미상 명시
	 */
	public record SoftwareInput(UUID productId, String vendorRaw, String productRaw, String categoryCode,
			String versionRaw, boolean versionUnknown, String edition, String build, String patch, String architecture,
			String packageName, String installPath, List<Integer> ports, String cpe, String purl, String status,
			Boolean checkEnabled, String excludeReason, String evidence, String verifiedOn, boolean verifiedUnknown,
			String note) {
	}

	public static SoftwareInput clean(SoftwareInput input) {
		boolean checkEnabled = input.checkEnabled() == null || input.checkEnabled();
		String status = strip(input.status());
		return new SoftwareInput(input.productId(), ProductNames.display(input.vendorRaw()),
				ProductNames.display(input.productRaw()), strip(input.categoryCode()), strip(input.versionRaw()),
				input.versionUnknown(), ProductNames.display(input.edition()), ProductNames.display(input.build()),
				ProductNames.display(input.patch()), ProductNames.display(input.architecture()),
				ProductNames.display(input.packageName()), strip(input.installPath()),
				input.ports() == null || input.ports().isEmpty() ? null : input.ports(), strip(input.cpe()),
				strip(input.purl()), status == null ? SoftwareStatus.IN_USE.name() : status, checkEnabled,
				checkEnabled ? null : strip(input.excludeReason()), strip(input.evidence()), strip(input.verifiedOn()),
				input.verifiedUnknown(), strip(input.note()));
	}

	/**
	 * @param allowedCategories 고를 수 있는 제품 분류(사용 중 + 수정 때 현재 값)
	 * @param today             오늘(KST). 확인일은 이후 날짜를 받지 않는다
	 */
	public static List<FieldErrorItem> errors(SoftwareInput input, Set<String> allowedCategories, LocalDate today) {
		List<FieldErrorItem> errors = new ArrayList<>();
		name(errors, "vendorRaw", input.vendorRaw(), "제조사");
		name(errors, "productRaw", input.productRaw(), "제품명");
		if (input.categoryCode() == null || !allowedCategories.contains(input.categoryCode())) {
			errors.add(new FieldErrorItem("categoryCode", "NOT_ALLOWED", "제품 분류를 고르세요."));
		}
		if (input.versionUnknown()) {
			if (input.versionRaw() != null) {
				errors.add(new FieldErrorItem("versionRaw", "NOT_ALLOWED", "버전 미확인이면 버전을 비워 두세요."));
			}
		} else if (input.versionRaw() == null) {
			errors.add(new FieldErrorItem("versionRaw", "REQUIRED", "버전을 입력하거나 미확인을 고르세요."));
		} else if (input.versionRaw().length() > MAX_VERSION) {
			errors.add(new FieldErrorItem("versionRaw", "TOO_LONG", "200자 이내로 입력해 주세요."));
		} else if (isUnknownWord(input.versionRaw())) {
			errors.add(new FieldErrorItem("versionRaw", "UNKNOWN_VALUE",
					"모르는 버전은 0이나 최신으로 적지 말고 미확인을 고르세요."));
		} else if (hasControl(input.versionRaw())) {
			errors.add(new FieldErrorItem("versionRaw", "FORMAT", "버전에 줄바꿈·제어 문자를 넣을 수 없습니다."));
		}
		OrganizationRules.text(errors, "edition", input.edition(), MAX_DETAIL);
		OrganizationRules.text(errors, "build", input.build(), MAX_DETAIL);
		OrganizationRules.text(errors, "patch", input.patch(), MAX_DETAIL);
		OrganizationRules.text(errors, "architecture", input.architecture(), MAX_ARCHITECTURE);
		OrganizationRules.text(errors, "packageName", input.packageName(), MAX_PACKAGE);
		OrganizationRules.text(errors, "installPath", input.installPath(), MAX_PATH);
		if (input.installPath() != null && hasControl(input.installPath())) {
			errors.add(new FieldErrorItem("installPath", "FORMAT", "설치 경로에 줄바꿈·제어 문자를 넣을 수 없습니다."));
		}
		ports(errors, input.ports());
		if (input.cpe() != null && !ProductRules.validCpe(input.cpe())) {
			errors.add(new FieldErrorItem("cpe", "FORMAT", "CPE는 cpe:2.3:a:제조사:제품:… 형식입니다."));
		}
		if (input.purl() != null && !ProductRules.validPurl(input.purl())) {
			errors.add(new FieldErrorItem("purl", "FORMAT", "PURL은 pkg:유형/이름 형식입니다."));
		}
		statusErrors(errors, input.status(), Boolean.TRUE.equals(input.checkEnabled()), input.excludeReason(),
				input.evidence());
		verified(errors, input.verifiedOn(), input.verifiedUnknown(), today);
		OrganizationRules.text(errors, "note", input.note(), MAX_TEXT);
		return errors;
	}

	/** 상태·점검 포함 검사(등록·수정·상태 변경 공통). 제외는 사유, 미사용은 근거 필수(D-063-11). */
	public static void statusErrors(List<FieldErrorItem> errors, String status, boolean checkEnabled,
			String excludeReason, String evidence) {
		SoftwareStatus target = OrganizationRules.parse(SoftwareStatus.class, status);
		if (target == null) {
			errors.add(new FieldErrorItem("status", "NOT_ALLOWED", "상태를 고르세요."));
		} else if (target == SoftwareStatus.NOT_USED && evidence == null) {
			errors.add(new FieldErrorItem("evidence", "REQUIRED", "미사용은 부재를 확인한 근거를 입력해 주세요."));
		}
		if (!checkEnabled && excludeReason == null) {
			errors.add(new FieldErrorItem("excludeReason", "REQUIRED", "점검에서 제외하는 사유를 입력해 주세요."));
		}
		OrganizationRules.text(errors, "excludeReason", excludeReason, MAX_TEXT);
		OrganizationRules.text(errors, "evidence", evidence, MAX_TEXT);
	}

	/** 확인일 파싱. errors가 먼저 형식을 검사한다. 미상이면 null. */
	public static LocalDate verifiedDate(String raw) {
		if (raw == null) {
			return null;
		}
		try {
			return LocalDate.parse(raw);
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	/** 버전 비교 방식과 맞지 않아 자동 비교할 수 없는 버전인지("비교 불가" 경고, D-063-10). */
	public static boolean versionMismatch(String productScheme, String versionRaw) {
		return ProductVersionScheme.NUMERIC_DOTTED.name().equals(productScheme) && versionRaw != null
				&& !NumericVersions.isNumeric(versionRaw);
	}

	/** 정렬·중복 제거한 포트 목록을 쉼표로 이은 값(없으면 null). */
	public static String portsText(List<Integer> ports) {
		if (ports == null || ports.isEmpty()) {
			return null;
		}
		return String.join(",", new TreeSet<>(ports).stream().map(String::valueOf).toList());
	}

	/**
	 * 설치 구분 키(D-063 AI 진행 4): SHA-256(표준 제품 ID 또는 정규화한 원문 제조사·제품명, 설치 경로, 패키지명).
	 * 같은 자산에서 같은 제품의 여러 설치는 설치 경로나 패키지명으로 구분한다. 경로는 구분자(/, \)를 하나로 맞추고 끝 구분자를 뺀다.
	 */
	public static String instanceKey(UUID productId, String vendorRaw, String productRaw, String installPath,
			String packageName) {
		String product = productId != null ? "p:" + productId
				: "r:" + ProductNames.normalize(vendorRaw) + '\u001f' + ProductNames.normalize(productRaw);
		String source = product + '\u001f' + normalizePath(installPath) + '\u001f'
				+ ProductNames.normalize(packageName);
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
			StringBuilder hex = new StringBuilder(64);
			for (byte b : digest) {
				hex.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
			}
			return hex.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	/** 설치 경로 비교 값: NFKC, 구분자 통일(/), 끝 구분자 제거. 대소문자는 유지한다(Linux 경로). */
	static String normalizePath(String raw) {
		if (raw == null) {
			return "";
		}
		String value = SLASHES.matcher(Normalizer.normalize(raw.strip(), Normalizer.Form.NFKC)).replaceAll("/");
		while (value.length() > 1 && value.endsWith("/")) {
			value = value.substring(0, value.length() - 1);
		}
		return value;
	}

	static boolean isUnknownWord(String version) {
		return UNKNOWN_WORDS.contains(version.strip().toLowerCase(Locale.ROOT));
	}

	private static void ports(List<FieldErrorItem> errors, List<Integer> ports) {
		if (ports == null) {
			return;
		}
		if (ports.size() > MAX_PORTS) {
			errors.add(new FieldErrorItem("ports", "TOO_MANY", "포트는 16개까지 입력할 수 있습니다."));
			return;
		}
		for (Integer port : ports) {
			if (port == null || port < 1 || port > 65535) {
				errors.add(new FieldErrorItem("ports", "RANGE", "포트는 1~65535입니다."));
				return;
			}
		}
	}

	private static void verified(List<FieldErrorItem> errors, String verifiedOn, boolean verifiedUnknown,
			LocalDate today) {
		if (verifiedUnknown) {
			if (verifiedOn != null) {
				errors.add(new FieldErrorItem("verifiedOn", "NOT_ALLOWED", "확인일 미상이면 날짜를 비워 두세요."));
			}
			return;
		}
		if (verifiedOn == null) {
			errors.add(new FieldErrorItem("verifiedOn", "REQUIRED", "확인일을 입력하거나 미상을 고르세요."));
			return;
		}
		LocalDate date = verifiedDate(verifiedOn);
		if (date == null) {
			errors.add(new FieldErrorItem("verifiedOn", "FORMAT", "확인일은 YYYY-MM-DD 형식입니다."));
		} else if (date.isAfter(today)) {
			errors.add(new FieldErrorItem("verifiedOn", "RANGE", "확인일은 오늘 이후일 수 없습니다."));
		} else if (date.getYear() < 2000) {
			errors.add(new FieldErrorItem("verifiedOn", "RANGE", "확인일이 너무 이릅니다."));
		}
	}

	private static void name(List<FieldErrorItem> errors, String field, String value, String label) {
		if (value == null || ProductNames.normalize(value).isEmpty()) {
			errors.add(new FieldErrorItem(field, "REQUIRED", label + "을(를) 입력해 주세요."));
		} else if (value.length() > MAX_NAME) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", "200자 이내로 입력해 주세요."));
		}
	}

	private static boolean hasControl(String value) {
		return value.codePoints().anyMatch(Character::isISOControl);
	}

	private static String strip(String value) {
		return OrganizationRules.strip(value);
	}

}
