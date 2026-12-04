package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.security.persistence.audit.AuditDetail;
import com.security.web.advisory.ExtractionModels.ExtractionResult;

/**
 * 추출 감사 detail(D-048-6). AuditDetail이 예약한 키({@code truncated})를 쓰면 예외로 추출 전체가 되돌려지므로
 * 실제 추출 결과로 detail을 만들어 본다(2026-12-02 후보 추출 실패 원인).
 */
class AdvisoryReviewAuditTest {

	private static final String CONTENT = String.join("\n",
			"□ 영향을 받는 제품 및 해결 방안",
			"취약점 / 제품명 / 영향받는 버전 / 해결 버전",
			"CVE-2031-7001 / Example Server / 3.1.0 이상 3.1.4 미만 / 3.1.4",
			"□ 참고사이트");

	@Test
	void extractionDetailUsesOnlyAllowedKeys() {
		ExtractionResult result = AdvisoryExtractor.extract(CONTENT);

		AuditDetail detail = AdvisoryReviewService.extractionAuditDetail(result, false);

		assertThat(detail.isTruncated()).isFalse();
		assertThat(detail.values()).containsEntry("rulesVersion", ExtractionModels.RULES_VERSION)
				.containsEntry("rerun", "false")
				.containsEntry("cveCount", "1")
				.containsEntry("candidateCount", "1")
				.containsEntry("attachmentOnly", "false")
				.containsEntry("limitExceeded", "false")
				.doesNotContainKey("truncated");
	}

	@Test
	void extractionDetailHasNoNoticeText() {
		AuditDetail detail = AdvisoryReviewService.extractionAuditDetail(AdvisoryExtractor.extract(CONTENT), true);

		assertThat(detail.values().values()).noneMatch(value -> value.contains("Example") || value.contains("CVE-"));
	}

	@Test
	void batchDetailUsesOnlyAllowedKeys() {
		AuditDetail detail = AdvisoryReviewService.batchAuditDetail(166, 69, 45, 40, false, 0, 0, 3, 1);

		assertThat(detail.values()).containsEntry("extracted", "166")
				.containsEntry("withCandidates", "69")
				.containsEntry("attachmentOnly", "45")
				.containsEntry("withoutCve", "40")
				.containsEntry("more", "false")
				.containsEntry("reextracted", "3")
				.containsEntry("skippedEdited", "1");
	}

}
