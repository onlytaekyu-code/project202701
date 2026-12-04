package com.security.web.advisory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.security.web.advisory.ExtractionModels.ConditionFlag;
import com.security.web.advisory.ExtractionModels.ConditionKind;
import com.security.web.advisory.ExtractionModels.PhraseResult;
import com.security.web.advisory.ExtractionModels.VersionCondition;

/**
 * 영향 버전·해결 버전 문구를 조건 후보로 바꾼다(D-047-11). 결과는 후보이며 판정에 바로 쓰지 않는다.
 * <ul>
 * <li>{@code A 미만}, {@code A 이하}, {@code A 이상}, {@code A 이상 B 미만/이하}, {@code A ~ B}(양끝 포함),
 * {@code A 모든 버전}(A 계열 전체)은 그대로 조건으로 만든다.</li>
 * <li>버전만 적힌 경우: 해결 버전이 그 버전 계열이면 "그 계열 중 해결 버전 미만"(확인 필요), 아니면 정확히 그 버전.</li>
 * <li>"미만"·"이하"를 쉼표 또는 공백 있는 슬래시({@code " / "})로 나열하면 상한 앞 두 자리를 계열로 하는 계열별 조건으로 나눈다(계열 추정).</li>
 * <li>첫 자리 x(자리표시), 숫자 점 형식이 아닌 제조사 고유 표기, 해석할 수 없는 문구는 원문만 남긴다.</li>
 * </ul>
 * 버전 값은 숫자 점 형식({@code 1.2.3})만 조건으로 만든다. 앞의 {@code v}는 떼고, 그 밖의 접두어·접미어가 있으면
 * 제조사 고유로 본다. 원문에 없는 값(해결 버전 등)은 만들지 않는다.
 */
final class VersionPhraseParser {

	static final int MAX_PHRASE = 500;

	private static final String V = "[vV]?(\\d+(?:\\.\\d+)*)";
	private static final Pattern RANGE_LT = Pattern.compile("^" + V + "\\s*이상\\s*,?\\s*" + V + "\\s*미만$");
	private static final Pattern RANGE_LE = Pattern.compile("^" + V + "\\s*이상\\s*,?\\s*" + V + "\\s*이하$");
	private static final Pattern RANGE_TILDE = Pattern.compile("^" + V + "\\s*~\\s*" + V + "$");
	private static final Pattern LT = Pattern.compile("^" + V + "\\s*미만$");
	private static final Pattern LE = Pattern.compile("^" + V + "\\s*이하$");
	private static final Pattern GE = Pattern.compile("^" + V + "\\s*이상$");
	private static final Pattern BRANCH_ALL = Pattern.compile("^" + V + "\\s*(?:모든\\s*버전|전\\s*버전|전체\\s*버전|전체)$");
	private static final Pattern BARE = Pattern.compile("^" + V + "$");
	/** 점으로 나뉜 버전 토큰(자리에 x·* 허용) */
	private static final Pattern DOTTED_TOKEN = Pattern.compile("[vV]?[0-9xX*]+(?:\\.[0-9xX*]+)+");
	private static final Pattern PLACEHOLDER = Pattern.compile("[xX*]+");
	private static final Pattern TOKEN_SPLIT = Pattern.compile("[\\s,()]+");
	private static final Pattern FIXED = Pattern.compile("^" + V + "(?:\\s*(?:이상|버전|부터))?$");
	private static final Pattern HAS_DIGIT = Pattern.compile("\\d");
	/** 나열 구분: 쉼표, 공백 있는 슬래시("1.2 미만 / 2.3 미만"). 붙은 슬래시("N/A")는 나누지 않는다. */
	private static final Pattern LIST_SEPARATOR = Pattern.compile(",|\\s+/\\s+");

	private VersionPhraseParser() {
	}

	/**
	 * @param affected 영향 버전 원문
	 * @param fixed    해결 버전 원문(없으면 null)
	 */
	static PhraseResult parse(String affected, String fixed) {
		String fixedVersion = fixedVersion(fixed);
		String text = normalize(affected);
		if (text.isEmpty()) {
			return new PhraseResult(List.of(VersionCondition.rawOnly("", ConditionFlag.UNPARSED)), fixedVersion);
		}
		if (text.length() > MAX_PHRASE) {
			return new PhraseResult(List.of(VersionCondition.rawOnly(text.substring(0, MAX_PHRASE),
					ConditionFlag.UNPARSED)), fixedVersion);
		}
		List<String> parts = splitList(text);
		if (parts.size() > 1) {
			List<VersionCondition> conditions = new ArrayList<>();
			for (String part : parts) {
				VersionCondition condition = single(part, null);
				if (condition.kind() == ConditionKind.RAW_ONLY) {
					// 하나라도 해석하지 못하면 나열 전체를 원문으로 둔다(일부만 조건으로 만들면 누락이 보이지 않는다).
					return new PhraseResult(List.of(VersionCondition.rawOnly(text, rawFlag(text))), fixedVersion);
				}
				conditions.add(condition);
			}
			return new PhraseResult(estimateBranches(conditions), fixedVersion);
		}
		VersionCondition condition = single(text, fixedVersion);
		if (condition.kind() == ConditionKind.EXACT && fixedVersion == null && !normalize(fixed).isEmpty()) {
			// "3.1" / "3.1 Patch 12"처럼 해결 버전이 숫자 점 형식이 아니면 계열 안 패치 전 버전일 수 있어 확인 필요로 둔다.
			condition = new VersionCondition(ConditionKind.EXACT, null, false, null, false, condition.exact(), null,
					Set.of(ConditionFlag.REVIEW_REQUIRED), condition.raw());
		}
		return new PhraseResult(List.of(condition), fixedVersion);
	}

	/**
	 * 상한만 있는 조건이 2개 이상이고 상한이 서로 다르면 계열별 조건으로 바꾼다(D-047-11).
	 * 같은 제품의 여러 행에도 같은 규칙을 쓴다({@link AdvisoryExtractor}).
	 */
	static List<VersionCondition> estimateBranches(List<VersionCondition> conditions) {
		long distinctUppers = conditions.stream()
				.filter(VersionCondition::upperOnly)
				.map(VersionCondition::upper)
				.distinct()
				.count();
		if (distinctUppers < 2) {
			return conditions;
		}
		List<VersionCondition> result = new ArrayList<>(conditions.size());
		for (VersionCondition condition : conditions) {
			result.add(condition.upperOnly() ? withBranch(condition) : condition);
		}
		return result;
	}

	/** 해결 버전 칸: {@code X}, {@code X 이상}이면 X. 숫자 점 형식이 아니면 null(원문은 따로 보존). */
	static String fixedVersion(String fixed) {
		String text = normalize(fixed);
		if (text.isEmpty() || text.length() > MAX_PHRASE) {
			return null;
		}
		Matcher matcher = FIXED.matcher(text);
		return matcher.matches() ? matcher.group(1) : null;
	}

	/** NFKC, 물결표 통일, 공백 정리. */
	static String normalize(String raw) {
		if (raw == null) {
			return "";
		}
		String text = Normalizer.normalize(raw, Normalizer.Form.NFKC)
				.replace('∼', '~')
				.replace('〜', '~');
		return text.replaceAll("\\s+", " ").strip();
	}

	/** 계열: 버전 앞 두 자리. 한 자리면 null. */
	static String branchOf(String version) {
		String[] tokens = version.split("\\.");
		return tokens.length >= 2 ? tokens[0] + "." + tokens[1] : null;
	}

	// ------------------------------------------------------------------ 내부

	private static List<String> splitList(String text) {
		List<String> parts = new ArrayList<>();
		for (String part : LIST_SEPARATOR.split(text)) {
			String value = part.strip();
			if (!value.isEmpty()) {
				parts.add(value);
			}
		}
		// "A 이상, B 미만"처럼 쉼표가 범위 안에 있으면 나열이 아니다.
		if (parts.size() == 2 && (RANGE_LT.matcher(text).matches() || RANGE_LE.matcher(text).matches())) {
			return List.of(text);
		}
		return parts;
	}

	private static VersionCondition single(String text, String fixedVersion) {
		Matcher m;
		if ((m = RANGE_LT.matcher(text)).matches()) {
			return range(m.group(1), true, m.group(2), false, text);
		}
		if ((m = RANGE_LE.matcher(text)).matches() || (m = RANGE_TILDE.matcher(text)).matches()) {
			return range(m.group(1), true, m.group(2), true, text);
		}
		if ((m = LT.matcher(text)).matches()) {
			return range(null, false, m.group(1), false, text);
		}
		if ((m = LE.matcher(text)).matches()) {
			return range(null, false, m.group(1), true, text);
		}
		if ((m = GE.matcher(text)).matches()) {
			return range(m.group(1), true, null, false, text);
		}
		if ((m = BRANCH_ALL.matcher(text)).matches()) {
			return new VersionCondition(ConditionKind.BRANCH_ALL, null, false, null, false, null, m.group(1), Set.of(),
					text);
		}
		if ((m = BARE.matcher(text)).matches()) {
			return bare(m.group(1), fixedVersion, text);
		}
		return VersionCondition.rawOnly(text, rawFlag(text));
	}

	/**
	 * 버전만 적힌 경우. 해결 버전이 그 버전으로 시작하는 하위 버전이면(9.18 → 9.18.4.96) 그 계열 중 해결 버전 미만.
	 */
	private static VersionCondition bare(String version, String fixedVersion, String raw) {
		if (fixedVersion != null && fixedVersion.startsWith(version + ".")) {
			return new VersionCondition(ConditionKind.RANGE, null, false, fixedVersion, false, null, version,
					Set.of(ConditionFlag.REVIEW_REQUIRED), raw);
		}
		return new VersionCondition(ConditionKind.EXACT, null, false, null, false, version, null, Set.of(), raw);
	}

	private static VersionCondition range(String lower, boolean lowerInclusive, String upper, boolean upperInclusive,
			String raw) {
		return new VersionCondition(ConditionKind.RANGE, lower, lower != null && lowerInclusive, upper,
				upper != null && upperInclusive, null, null, Set.of(), raw);
	}

	private static VersionCondition withBranch(VersionCondition condition) {
		String branch = branchOf(condition.upper());
		EnumSet<ConditionFlag> flags = EnumSet.noneOf(ConditionFlag.class);
		flags.addAll(condition.flags());
		// 한 자리 상한("5 미만")은 계열을 정할 수 없어 확인 필요로 둔다.
		flags.add(branch == null ? ConditionFlag.REVIEW_REQUIRED : ConditionFlag.BRANCH_ESTIMATED);
		return new VersionCondition(condition.kind(), condition.lower(), condition.lowerInclusive(), condition.upper(),
				condition.upperInclusive(), condition.exact(), branch, flags, condition.raw());
	}

	/** 버전 자리에 x·*가 들어간 표기(x.63.5, 5.0.x, 9.1.x.x, v5.2.xxxx). 어느 계열인지 원문만으로 확정하지 않는다. */
	private static boolean hasPlaceholder(String text) {
		for (String token : TOKEN_SPLIT.split(text)) {
			if (DOTTED_TOKEN.matcher(token).matches()) {
				String body = token.charAt(0) == 'v' || token.charAt(0) == 'V' ? token.substring(1) : token;
				for (String part : body.split("\\.")) {
					if (PLACEHOLDER.matcher(part).matches()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static ConditionFlag rawFlag(String text) {
		if (hasPlaceholder(text)) {
			return ConditionFlag.WILDCARD;
		}
		return HAS_DIGIT.matcher(text).find() ? ConditionFlag.VENDOR_SPECIFIC : ConditionFlag.UNPARSED;
	}

}
