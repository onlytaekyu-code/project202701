package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.security.web.advisory.ExtractionModels.ConditionFlag;
import com.security.web.advisory.ExtractionModels.ConditionKind;
import com.security.web.advisory.ExtractionModels.PhraseResult;
import com.security.web.advisory.ExtractionModels.VersionCondition;

/**
 * 버전 문구 해석(D-047-11). 값은 모두 가상 문구다.
 */
class VersionPhraseParserTest {

	private static VersionCondition one(String affected, String fixed) {
		PhraseResult result = VersionPhraseParser.parse(affected, fixed);
		assertThat(result.conditions()).hasSize(1);
		return result.conditions().get(0);
	}

	@Test
	void lessThanAndAtMost() {
		VersionCondition lt = one("3.4.5 미만", null);
		assertThat(lt.kind()).isEqualTo(ConditionKind.RANGE);
		assertThat(lt.lower()).isNull();
		assertThat(lt.upper()).isEqualTo("3.4.5");
		assertThat(lt.upperInclusive()).isFalse();
		assertThat(lt.branch()).isNull();
		assertThat(lt.flags()).isEmpty();

		VersionCondition le = one("v2.0.1 이하", null);
		assertThat(le.upper()).isEqualTo("2.0.1");
		assertThat(le.upperInclusive()).isTrue();
	}

	@Test
	void boundedRanges() {
		VersionCondition lt = one("1.10.0 이상 1.12.3 미만", null);
		assertThat(lt.lower()).isEqualTo("1.10.0");
		assertThat(lt.lowerInclusive()).isTrue();
		assertThat(lt.upper()).isEqualTo("1.12.3");
		assertThat(lt.upperInclusive()).isFalse();

		VersionCondition le = one("1.0 이상, 2.5 이하", null);
		assertThat(le.lower()).isEqualTo("1.0");
		assertThat(le.upper()).isEqualTo("2.5");
		assertThat(le.upperInclusive()).isTrue();

		VersionCondition tilde = one("1.0.00 ～ 3.0.09", null);
		assertThat(tilde.lower()).isEqualTo("1.0.00");
		assertThat(tilde.lowerInclusive()).isTrue();
		assertThat(tilde.upper()).isEqualTo("3.0.09");
		assertThat(tilde.upperInclusive()).isTrue();

		VersionCondition ge = one("4.2 이상", null);
		assertThat(ge.lower()).isEqualTo("4.2");
		assertThat(ge.upper()).isNull();
	}

	@Test
	void wholeBranch() {
		VersionCondition all = one("6.4 모든 버전", "새 계열로 이전");
		assertThat(all.kind()).isEqualTo(ConditionKind.BRANCH_ALL);
		assertThat(all.branch()).isEqualTo("6.4");
	}

	@Test
	void bareVersionWithFixInSameBranchBecomesBranchRange() {
		PhraseResult result = VersionPhraseParser.parse("8.20", "8.20.3.11 이상");
		VersionCondition condition = result.conditions().get(0);

		assertThat(result.fixedVersion()).isEqualTo("8.20.3.11");
		assertThat(condition.kind()).isEqualTo(ConditionKind.RANGE);
		assertThat(condition.branch()).isEqualTo("8.20");
		assertThat(condition.upper()).isEqualTo("8.20.3.11");
		assertThat(condition.upperInclusive()).isFalse();
		assertThat(condition.flags()).containsExactly(ConditionFlag.REVIEW_REQUIRED);
	}

	@Test
	void bareVersionWithoutMatchingFixIsExact() {
		assertThat(one("5.1.2", null).kind()).isEqualTo(ConditionKind.EXACT);
		VersionCondition other = one("8.20", "8.21.0");
		assertThat(other.kind()).isEqualTo(ConditionKind.EXACT);
		assertThat(other.exact()).isEqualTo("8.20");
		// 8.2와 8.20은 다른 계열이다(접두 문자열이 아니라 자리 단위로 비교).
		assertThat(one("8.2", "8.20.1").kind()).isEqualTo(ConditionKind.EXACT);
	}

	@Test
	void listOfUpperBoundsIsSplitIntoBranches() {
		PhraseResult result = VersionPhraseParser.parse("4.0.6 미만, 3.8.12 미만, 3.7.20 미만", null);

		assertThat(result.conditions()).extracting(VersionCondition::branch).containsExactly("4.0", "3.8", "3.7");
		assertThat(result.conditions()).extracting(VersionCondition::upper).containsExactly("4.0.6", "3.8.12", "3.7.20");
		assertThat(result.conditions()).allSatisfy(c -> assertThat(c.flags()).contains(ConditionFlag.BRANCH_ESTIMATED));
	}

	@Test
	void listOfRangesStaysAsRanges() {
		PhraseResult result = VersionPhraseParser.parse("1.0.1 이상 1.0.9 미만, 1.1.0 이상 1.1.4 미만", null);

		assertThat(result.conditions()).hasSize(2);
		assertThat(result.conditions()).allSatisfy(c -> {
			assertThat(c.branch()).isNull();
			assertThat(c.flags()).isEmpty();
		});
	}

	@Test
	void sameUpperRepeatedIsNotBranchEstimated() {
		List<VersionCondition> conditions = VersionPhraseParser.estimateBranches(List.of(
				one("2.3.4 미만", null), one("2.3.4 미만", null)));
		assertThat(conditions).allSatisfy(c -> assertThat(c.branch()).isNull());
	}

	@Test
	void singleDigitUpperCannotBeBranchEstimated() {
		PhraseResult result = VersionPhraseParser.parse("5 미만, 4.3.1 미만", null);

		assertThat(result.conditions().get(0).branch()).isNull();
		assertThat(result.conditions().get(0).flags()).containsExactly(ConditionFlag.REVIEW_REQUIRED);
		assertThat(result.conditions().get(1).branch()).isEqualTo("4.3");
	}

	@Test
	void wildcardAndVendorSpecificStayRaw() {
		VersionCondition wildcard = one("x.71.2 미만", "x.71.2 이상");
		assertThat(wildcard.kind()).isEqualTo(ConditionKind.RAW_ONLY);
		assertThat(wildcard.flags()).containsExactly(ConditionFlag.WILDCARD);
		assertThat(wildcard.raw()).isEqualTo("x.71.2 미만");

		for (String vendor : List.of("Build 12345 미만", "R21 이하", "3.2-10.15 FIPS 미만", "1.5+distro20.04.2 미만",
				"f2.1.0.3 이상, f2.1.0.9-rc1 이하")) {
			VersionCondition condition = one(vendor, null);
			assertThat(condition.kind()).as(vendor).isEqualTo(ConditionKind.RAW_ONLY);
			assertThat(condition.flags()).as(vendor).containsExactly(ConditionFlag.VENDOR_SPECIFIC);
		}
	}

	@Test
	void placeholderDigitsAnywhereAreWildcard() {
		for (String text : List.of("4.0.x", "7.1.x.x", "v3.2.xxxx v4.2.xxxx", "x.71.2 미만", "2.x")) {
			VersionCondition condition = one(text, null);
			assertThat(condition.kind()).as(text).isEqualTo(ConditionKind.RAW_ONLY);
			assertThat(condition.flags()).as(text).containsExactly(ConditionFlag.WILDCARD);
		}
		// 밑줄 뒤 자리표시는 점 버전이 아니므로 제조사 고유
		assertThat(one("1.0.0_xxxxxx", null).flags()).containsExactly(ConditionFlag.VENDOR_SPECIFIC);
	}

	@Test
	void bareVersionWithNonNumericFixIsExactButNeedsReview() {
		VersionCondition patch = one("4.1", "4.1 Patch 9");
		assertThat(patch.kind()).isEqualTo(ConditionKind.EXACT);
		assertThat(patch.exact()).isEqualTo("4.1");
		assertThat(patch.flags()).containsExactly(ConditionFlag.REVIEW_REQUIRED);

		// 해결 버전이 없으면 표시 없이 정확한 버전
		assertThat(one("4.1", " ").flags()).isEmpty();
	}

	@Test
	void listWithAnyUnparsedPartStaysRawAsWhole() {
		VersionCondition condition = one("2.1.0 미만, 공급사 확인 필요", null);
		assertThat(condition.kind()).isEqualTo(ConditionKind.RAW_ONLY);
		assertThat(condition.raw()).isEqualTo("2.1.0 미만, 공급사 확인 필요");
	}

	@Test
	void textWithoutVersionIsUnparsed() {
		assertThat(one("제조사 미공개", null).flags()).containsExactly(ConditionFlag.UNPARSED);
		assertThat(one("", null).flags()).containsExactly(ConditionFlag.UNPARSED);
		assertThat(one(null, null).flags()).containsExactly(ConditionFlag.UNPARSED);
	}

	@Test
	void fixedVersionOnlyWhenNumericDotted() {
		assertThat(VersionPhraseParser.fixedVersion("2.41.0")).isEqualTo("2.41.0");
		assertThat(VersionPhraseParser.fixedVersion("2.41.0 이상")).isEqualTo("2.41.0");
		assertThat(VersionPhraseParser.fixedVersion("v7.1")).isEqualTo("7.1");
		assertThat(VersionPhraseParser.fixedVersion("공급사 지원에 따라 패치")).isNull();
		assertThat(VersionPhraseParser.fixedVersion("1.5+distro20.04.2 이상")).isNull();
		assertThat(VersionPhraseParser.fixedVersion(null)).isNull();
	}

	@Test
	void overlongPhraseIsRawAndCut() {
		VersionCondition condition = one("1".repeat(600), null);
		assertThat(condition.kind()).isEqualTo(ConditionKind.RAW_ONLY);
		assertThat(condition.raw()).hasSize(VersionPhraseParser.MAX_PHRASE);
		assertThat(condition.flags()).isEqualTo(Set.of(ConditionFlag.UNPARSED));
	}

}
