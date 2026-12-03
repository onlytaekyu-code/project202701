package com.security.web.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * 숫자 점 형식 버전 검사·비교(승인 규칙 입력 검사용).
 */
class NumericVersionsTest {

	@Test
	void recognizesNumericDottedVersions() {
		assertThat(NumericVersions.isNumeric("2")).isTrue();
		assertThat(NumericVersions.isNumeric("2.4.62")).isTrue();
		assertThat(NumericVersions.isNumeric("1.2.3.4.5.6.7.8.9.10")).isTrue();
		assertThat(NumericVersions.isNumeric("1.2.3.4.5.6.7.8.9.10.11")).isFalse();
		assertThat(NumericVersions.isNumeric("2.4.x")).isFalse();
		assertThat(NumericVersions.isNumeric("2..4")).isFalse();
		assertThat(NumericVersions.isNumeric("v2.4")).isFalse();
		assertThat(NumericVersions.isNumeric("")).isFalse();
		assertThat(NumericVersions.isNumeric(null)).isFalse();
	}

	@Test
	void comparesTokensNumericallyWithZeroFill() {
		assertThat(NumericVersions.compare("2.10", "2.9")).isPositive();
		assertThat(NumericVersions.compare("2.4", "2.4.0")).isZero();
		assertThat(NumericVersions.compare("2.4.0.1", "2.4")).isPositive();
		assertThat(NumericVersions.compare("1.0", "1.0.1")).isNegative();
		assertThat(NumericVersions.compare("007", "7")).isZero();
	}

	@Test
	void branchMatchesWholeComponents() {
		assertThat(NumericVersions.inBranch("7.2.15", "7.2")).isTrue();
		assertThat(NumericVersions.inBranch("7.2", "7.2")).isTrue();
		assertThat(NumericVersions.inBranch("7.20", "7.2")).isFalse();
		assertThat(NumericVersions.inBranch("7", "7.2")).isFalse();
	}

	@Test
	void rejectsNonNumericInput() {
		assertThatThrownBy(() -> NumericVersions.compare("1.a", "1"))
				.isInstanceOf(IllegalArgumentException.class);
	}

}
