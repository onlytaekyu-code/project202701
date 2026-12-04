package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 공지 표준 필드 별칭과 헤더 정규화(sub01 §4.1).
 */
class AdvisoryFieldTest {

	@Test
	void matchesKnownAliases() {
		assertThat(AdvisoryField.fromHeader("tenant_id")).isEqualTo(AdvisoryField.TENANT_NAME);
		assertThat(AdvisoryField.fromHeader("reg_time")).isEqualTo(AdvisoryField.REGISTERED_AT);
		assertThat(AdvisoryField.fromHeader("등록일")).isEqualTo(AdvisoryField.REGISTERED_AT);
		assertThat(AdvisoryField.fromHeader("reference")).isEqualTo(AdvisoryField.SOURCE);
		assertThat(AdvisoryField.fromHeader("출처")).isEqualTo(AdvisoryField.SOURCE);
		assertThat(AdvisoryField.fromHeader("subject")).isEqualTo(AdvisoryField.TITLE);
		assertThat(AdvisoryField.fromHeader("내용")).isEqualTo(AdvisoryField.CONTENT);
		assertThat(AdvisoryField.fromHeader("desc")).isEqualTo(AdvisoryField.REMARK);
		assertThat(AdvisoryField.fromHeader("그룹ASP 조치내용")).isEqualTo(AdvisoryField.ACTION_DETAIL);
		assertThat(AdvisoryField.fromHeader("조치예정일")).isEqualTo(AdvisoryField.ACTION_DUE_DATE);
		assertThat(AdvisoryField.fromHeader("조치일")).isEqualTo(AdvisoryField.COMPLETED_AT);
	}

	@Test
	void ignoresCaseSpacesLineBreaksAndWidth() {
		assertThat(AdvisoryField.fromHeader("  Reference ")).isEqualTo(AdvisoryField.SOURCE);
		assertThat(AdvisoryField.fromHeader("조치\n필요사항")).isEqualTo(AdvisoryField.REQUIRED_ACTION);
		assertThat(AdvisoryField.fromHeader("조치필요사항")).isEqualTo(AdvisoryField.REQUIRED_ACTION);
		assertThat(AdvisoryField.fromHeader("조치 예정일")).isEqualTo(AdvisoryField.ACTION_DUE_DATE);
		// 전각 영문(NFKC)
		assertThat(AdvisoryField.fromHeader("ＳＵＢＪＥＣＴ")).isEqualTo(AdvisoryField.TITLE);
		// 줄바꿈 없는 공백(NBSP)과 전각 공백
		assertThat(AdvisoryField.fromHeader("그룹ASP 조치　내용")).isEqualTo(AdvisoryField.ACTION_DETAIL);
	}

	@Test
	void unknownOrBlankHeaderHasNoField() {
		assertThat(AdvisoryField.fromHeader("담당자")).isNull();
		assertThat(AdvisoryField.fromHeader("")).isNull();
		assertThat(AdvisoryField.fromHeader("   ")).isNull();
		assertThat(AdvisoryField.fromHeader(null)).isNull();
	}

	@Test
	void displayTextCollapsesWhitespace() {
		assertThat(HeaderText.display("  조치\r\n 필요사항\t ")).isEqualTo("조치 필요사항");
		assertThat(HeaderText.display(null)).isEmpty();
	}

	@Test
	void coreFieldsAreSourceTitleContent() {
		assertThat(AdvisoryField.SOURCE.coreField()).isTrue();
		assertThat(AdvisoryField.TITLE.coreField()).isTrue();
		assertThat(AdvisoryField.CONTENT.coreField()).isTrue();
		assertThat(AdvisoryField.REMARK.coreField()).isFalse();
	}

}
