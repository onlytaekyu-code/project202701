package com.security.web.advisory;

import java.util.List;
import java.util.Set;

/**
 * 공지 추출 결과(sub01 DEV-02-01, SCR-04, D-047). 모두 "후보"이며 담당자 확인·관리자 승인 전에는 판정에 쓰지 않는다.
 */
public final class ExtractionModels {

	/** 추출 규칙 버전. 규칙(정규식·문구 해석)을 바꾸면 올린다. 후보마다 기록해 어느 규칙으로 만든 후보인지 남긴다. */
	public static final String RULES_VERSION = "2026.12-1";

	private ExtractionModels() {
	}

	/**
	 * 본문에서 찾은 CVE.
	 *
	 * @param cveId       대문자 표기(CVE-YYYY-NNNN…)
	 * @param occurrences 본문에 나온 횟수
	 * @param firstLine   처음 나온 줄 번호(1부터)
	 */
	public record CveHit(String cveId, int occurrences, int firstLine) {
	}

	/** 영향 제품 줄을 읽은 형식. */
	public enum EntryForm {
		/** "취약점 / 제품명 / 영향받는 버전 / 해결 버전" 같은 머리글이 있는 표(슬래시·탭 구분) */
		TABLE,
		/** "제품명 : …", "영향받는 버전 : …" 같은 항목 : 값 줄 */
		KEY_VALUE
	}

	/**
	 * 영향 제품 줄(원문 그대로).
	 *
	 * @param cveId    같은 줄의 CVE(없으면 null)
	 * @param vendor   제조사 원문
	 * @param product  제품 원문
	 * @param affected 영향 버전 원문
	 * @param fixed    해결 버전(또는 해결 방안) 원문
	 * @param form     읽은 형식
	 * @param lineNo   근거 줄 번호(1부터, 영향 버전이 있는 줄)
	 * @param evidence 근거 줄 원문(최대 500자)
	 */
	public record AffectedEntry(String cveId, String vendor, String product, String affected, String fixed,
			EntryForm form, int lineNo, String evidence) {
	}

	/** 조건 종류. */
	public enum ConditionKind {
		/** 하한·상한(각각 없을 수 있음) 범위 */
		RANGE,
		/** 정확히 그 버전 */
		EXACT,
		/** 계열 전체("7.2 모든 버전") */
		BRANCH_ALL,
		/** 자동 조건 없음. 원문만 보존 */
		RAW_ONLY
	}

	/** 후보 표시. 화면에서 담당자가 확인해야 할 이유를 보인다. */
	public enum ConditionFlag {
		/** "미만" 나열·같은 제품 여러 행에서 계열을 상한 앞 두 자리로 추정했다 */
		BRANCH_ESTIMATED,
		/** 버전만 적혀 있어 해결 버전 계열로 범위를 추정했다 등, 담당자 확인 필요 */
		REVIEW_REQUIRED,
		/** 숫자 점 형식이 아닌 제조사 고유 표기 */
		VENDOR_SPECIFIC,
		/** 첫 자리가 x 같은 자리표시 */
		WILDCARD,
		/** 해석할 수 없는 문구 */
		UNPARSED
	}

	/**
	 * 영향 버전 조건 후보.
	 *
	 * @param kind           종류
	 * @param lower          하한(없으면 null)
	 * @param lowerInclusive 하한 포함 여부
	 * @param upper          상한(없으면 null)
	 * @param upperInclusive 상한 포함 여부
	 * @param exact          정확한 버전(EXACT)
	 * @param branch         계열(BRANCH_ALL, 계열 추정 범위)
	 * @param flags          확인 표시
	 * @param raw            이 조건을 만든 원문 조각
	 */
	public record VersionCondition(ConditionKind kind, String lower, boolean lowerInclusive, String upper,
			boolean upperInclusive, String exact, String branch, Set<ConditionFlag> flags, String raw) {

		public VersionCondition {
			flags = Set.copyOf(flags);
		}

		static VersionCondition rawOnly(String raw, ConditionFlag flag) {
			return new VersionCondition(ConditionKind.RAW_ONLY, null, false, null, false, null, null, Set.of(flag), raw);
		}

		/** 상한만 있는 범위("A 미만", "A 이하")인지. */
		boolean upperOnly() {
			return kind == ConditionKind.RANGE && lower == null && upper != null && branch == null;
		}
	}

	/**
	 * 한 줄의 해석 결과.
	 *
	 * @param conditions   영향 조건 후보(1개 이상)
	 * @param fixedVersion 해석한 해결 버전(숫자 점 형식일 때만, 없으면 null)
	 */
	public record PhraseResult(List<VersionCondition> conditions, String fixedVersion) {

		public PhraseResult {
			conditions = List.copyOf(conditions);
		}
	}

	/**
	 * 영향 제품 후보(줄 + 해석).
	 *
	 * @param entry        원문 줄
	 * @param conditions   영향 조건 후보
	 * @param fixedVersion 해결 버전
	 */
	public record AffectedCandidate(AffectedEntry entry, List<VersionCondition> conditions, String fixedVersion) {

		public AffectedCandidate {
			conditions = List.copyOf(conditions);
		}
	}

	/**
	 * 공지 1건의 추출 결과.
	 *
	 * @param cves             CVE(처음 나온 순)
	 * @param candidates       영향 제품 후보(원문 순)
	 * @param attachmentOnly   영향 제품 절이 첨부파일만 가리킨다("추가자료 필요" 추천)
	 * @param affectedSection  영향 제품 절을 찾았는지
	 * @param truncated        상한(CVE·후보 수)을 넘어 일부만 담았는지
	 */
	public record ExtractionResult(List<CveHit> cves, List<AffectedCandidate> candidates, boolean attachmentOnly,
			boolean affectedSection, boolean truncated) {

		public ExtractionResult {
			cves = List.copyOf(cves);
			candidates = List.copyOf(candidates);
		}
	}

}
