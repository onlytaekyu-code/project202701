package com.security.web.inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.security.common.code.vuln.OrganizationStatus;
import com.security.common.code.vuln.SystemCriticality;
import com.security.common.code.vuln.SystemEnvironment;
import com.security.common.code.vuln.SystemStatus;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.inventory.InventoryRows.NameRow;
import com.security.web.product.ProductNames;

/**
 * 회사·팀·시스템 입력 규칙(sub01 SCR-07, D-063-2·4). DB 없는 순수 함수이며 단위 테스트로 확인한다.
 * <ul>
 * <li>이름: 필수, 100자, 부모 범위 안에서 정규화 값(NFKC·소문자·공백 정리) 고유.</li>
 * <li>비슷한 이름: 공백·기호를 뺀 값이 같으면 경고만 한다(자동 병합·차단하지 않음).</li>
 * <li>시스템: 환경·운영 상태·중요도는 enum, 담당자 100자, 비고 1000자. 중지·폐기는 사유 필수.</li>
 * </ul>
 */
public final class OrganizationRules {

	static final int MAX_NAME = 100;
	static final int MAX_MANAGER = 100;
	static final int MAX_NOTE = 1000;
	static final int MAX_REASON = 1000;
	/** 정규화 값에서 지울 공백(유니코드 공백 포함). */
	private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");

	private OrganizationRules() {
	}

	/** 표시용 이름(NFKC·공백 정리). 빈 값은 null. */
	public static String displayName(String raw) {
		return ProductNames.display(raw);
	}

	/**
	 * 고유 비교용 이름: NFKC·소문자에 공백을 모두 지운다. "가상회사 A"와 "가상회사A"는 같은 이름이다
	 * (2026-12-04 사용자 확인, D-065). 기호가 다른 이름은 비슷한 이름으로 확인만 받는다.
	 */
	public static String normalizeName(String raw) {
		return WHITESPACE.matcher(ProductNames.normalize(raw)).replaceAll("");
	}

	/** 비슷한 이름 비교용 값: 정규화 값에서 글자·숫자만 남긴다. */
	public static String compactName(String raw) {
		String norm = normalizeName(raw);
		StringBuilder out = new StringBuilder(norm.length());
		norm.codePoints().filter(Character::isLetterOrDigit).forEach(out::appendCodePoint);
		return out.toString();
	}

	public static void name(List<FieldErrorItem> errors, String field, String value, String label) {
		if (value == null || normalizeName(value).isEmpty()) {
			errors.add(new FieldErrorItem(field, "REQUIRED", label + "을(를) 입력해 주세요."));
		} else if (value.length() > MAX_NAME) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", "100자 이내로 입력해 주세요."));
		}
	}

	public static void text(List<FieldErrorItem> errors, String field, String value, int max) {
		if (value != null && value.length() > max) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", max + "자 이내로 입력해 주세요."));
		}
	}

	/**
	 * 같은 정규화 이름의 형제(자기 자신 제외)가 있는지. 저장된 name_norm이 아니라 이름에서 다시 계산한다
	 * (규칙이 바뀌기 전에 저장한 행도 같은 기준으로 비교).
	 */
	public static boolean duplicated(String name, List<NameRow> siblings, UUID selfId) {
		String norm = normalizeName(name);
		return siblings.stream().anyMatch(s -> !s.id.equals(selfId) && norm.equals(normalizeName(s.name)));
	}

	/** 기호만 다른 형제 이름(저장 전 확인용, 자기 자신·같은 이름 제외). */
	public static List<String> similarNames(String name, List<NameRow> siblings, UUID selfId) {
		String norm = normalizeName(name);
		String compact = compactName(name);
		List<String> similar = new ArrayList<>();
		if (compact.isEmpty()) {
			return similar;
		}
		for (NameRow sibling : siblings) {
			if (!sibling.id.equals(selfId) && !norm.equals(normalizeName(sibling.name))
					&& compact.equals(compactName(sibling.name))) {
				similar.add(sibling.name);
			}
		}
		return similar;
	}

	/**
	 * 시스템 입력.
	 *
	 * @param teamId      소속 팀(바뀌면 이관)
	 * @param criticality 비우면 UNDECIDED
	 */
	public record SystemInput(UUID teamId, String name, String environment, String criticality, String manager,
			String note) {
	}

	public static SystemInput clean(SystemInput input) {
		String criticality = strip(input.criticality());
		return new SystemInput(input.teamId(), displayName(input.name()), strip(input.environment()),
				criticality == null ? SystemCriticality.UNDECIDED.name() : criticality, displayText(input.manager()),
				strip(input.note()));
	}

	public static List<FieldErrorItem> systemErrors(SystemInput input) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (input.teamId() == null) {
			errors.add(new FieldErrorItem("teamId", "REQUIRED", "팀을 고르세요."));
		}
		name(errors, "name", input.name(), "시스템명");
		if (parse(SystemEnvironment.class, input.environment()) == null) {
			errors.add(new FieldErrorItem("environment", "NOT_ALLOWED", "환경을 고르세요."));
		}
		if (parse(SystemCriticality.class, input.criticality()) == null) {
			errors.add(new FieldErrorItem("criticality", "NOT_ALLOWED", "중요도를 고르세요."));
		}
		text(errors, "manager", input.manager(), MAX_MANAGER);
		text(errors, "note", input.note(), MAX_NOTE);
		return errors;
	}

	/** 시스템 상태 변경 검사. 중지·폐기는 사유 필수(D-063-4). */
	public static List<FieldErrorItem> systemStatusErrors(String status, String reason) {
		List<FieldErrorItem> errors = new ArrayList<>();
		SystemStatus target = parse(SystemStatus.class, status);
		if (target == null) {
			errors.add(new FieldErrorItem("status", "NOT_ALLOWED", "상태를 고르세요."));
		} else if (target.requiresReason() && reason == null) {
			errors.add(new FieldErrorItem("reason", "REQUIRED", "중지·폐기 사유를 입력해 주세요."));
		}
		text(errors, "reason", reason, MAX_REASON);
		return errors;
	}

	public static List<FieldErrorItem> organizationStatusErrors(String status) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (parse(OrganizationStatus.class, status) == null) {
			errors.add(new FieldErrorItem("status", "NOT_ALLOWED", "상태를 고르세요."));
		}
		return errors;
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

	/** 앞뒤 공백 제거, 빈 값은 null. */
	public static String strip(String value) {
		if (value == null) {
			return null;
		}
		String stripped = value.strip();
		return stripped.isEmpty() ? null : stripped;
	}

	/** 한 줄 표시 값(NFKC·공백 정리). 빈 값은 null. */
	public static String displayText(String value) {
		return ProductNames.display(value);
	}

}
