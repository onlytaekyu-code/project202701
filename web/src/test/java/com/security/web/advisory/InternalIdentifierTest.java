package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * CVE 없는 공지의 내부 취약점 번호 형식(D-047-4).
 */
class InternalIdentifierTest {

	@Test
	void formatsYearAndZeroPaddedNumber() {
		assertThat(AdvisoryDraftService.internalIdentifier(2031, 1)).isEqualTo("P27-2031-0001");
		assertThat(AdvisoryDraftService.internalIdentifier(2031, 9999)).isEqualTo("P27-2031-9999");
	}

}
