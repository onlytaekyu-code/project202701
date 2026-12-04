package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.security.web.advisory.ExtractionModels.AffectedCandidate;
import com.security.web.advisory.ExtractionModels.ConditionFlag;
import com.security.web.advisory.ExtractionModels.ConditionKind;
import com.security.web.advisory.ExtractionModels.CveHit;
import com.security.web.advisory.ExtractionModels.EntryForm;
import com.security.web.advisory.ExtractionModels.ExtractionResult;
import com.security.web.advisory.ExtractionModels.VersionCondition;

/**
 * 공지 후보 추출: CVE, 영향 제품 줄(표·항목 : 값), 계열 추정, 첨부 안내(D-047-4·11). 본문은 모두 가상 문구다.
 */
class AdvisoryExtractorTest {

	private static String lines(String... lines) {
		return String.join("\n", lines);
	}

	// ------------------------------------------------------------------ CVE

	@Test
	void cvesAreUniqueUppercaseInFirstAppearanceOrder() {
		CveExtractor.Extracted extracted = CveExtractor.extract(lines(
				"□ 설명",
				"o 예제 서버에서 발생하는 취약점(cve-2031-0007)",
				"o 같은 제품 CVE-2031-12345, CVE-2031-0007 재언급",
				"취약점CVE-2031-555555 한글이 붙은 표기"));

		assertThat(extracted.hits()).extracting(CveHit::cveId)
				.containsExactly("CVE-2031-0007", "CVE-2031-12345", "CVE-2031-555555");
		assertThat(extracted.hits().get(0).occurrences()).isEqualTo(2);
		assertThat(extracted.hits().get(0).firstLine()).isEqualTo(2);
		assertThat(extracted.hits().get(2).firstLine()).isEqualTo(4);
		assertThat(extracted.truncated()).isFalse();
	}

	@Test
	void malformedCveIsIgnored() {
		CveExtractor.Extracted extracted = CveExtractor.extract(
				"CVE-2031-123 너무 짧음, XCVE-2031-1234 앞에 문자, CVE-2031-12345A 뒤에 문자, CVE-31-1234");
		assertThat(extracted.hits()).isEmpty();
	}

	@Test
	void cveLimitMarksTruncated() {
		StringBuilder text = new StringBuilder();
		for (int i = 0; i < CveExtractor.MAX_CVES + 3; i++) {
			text.append("CVE-2031-").append(10000 + i).append('\n');
		}
		CveExtractor.Extracted extracted = CveExtractor.extract(text.toString());
		assertThat(extracted.hits()).hasSize(CveExtractor.MAX_CVES);
		assertThat(extracted.truncated()).isTrue();
	}

	// ------------------------------------------------------------------ 표

	@Test
	void slashTableRowsBecomeCandidates() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 개요",
				"o 예제재단은 보안 업데이트 발표",
				"□ 영향을 받는 제품 및 해결 방안",
				"취약점 / 제품명 / 영향받는 버전 / 해결 버전",
				"CVE-2031-1001 / Example Server / 3.1.0 이상 3.1.4 미만 / 3.1.4",
				"CVE-2031-1001 / Example Server / 3.0.0 이상 3.0.9 미만 / 3.0.9",
				"",
				"※ 하단의 참고 사이트를 확인하여 업데이트 수행",
				"□ 참고사이트"));

		assertThat(result.affectedSection()).isTrue();
		assertThat(result.candidates()).hasSize(2);
		AffectedCandidate first = result.candidates().get(0);
		assertThat(first.entry().form()).isEqualTo(EntryForm.TABLE);
		assertThat(first.entry().cveId()).isEqualTo("CVE-2031-1001");
		assertThat(first.entry().product()).isEqualTo("Example Server");
		assertThat(first.entry().affected()).isEqualTo("3.1.0 이상 3.1.4 미만");
		assertThat(first.entry().lineNo()).isEqualTo(5);
		assertThat(first.fixedVersion()).isEqualTo("3.1.4");
		assertThat(first.conditions().get(0).lower()).isEqualTo("3.1.0");
	}

	@Test
	void slashInsideProductCellIsMergedIntoProduct() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"취약점 / 제품명 / 영향받는 버전 / 해결 버전",
				"CVE-2031-1002 / Sample Suite CE / EE / 9.2 이상 9.2.7 미만 / 9.2.7 이상"));

		AffectedCandidate candidate = result.candidates().get(0);
		assertThat(candidate.entry().product()).isEqualTo("Sample Suite CE / EE");
		assertThat(candidate.entry().affected()).isEqualTo("9.2 이상 9.2.7 미만");
		assertThat(candidate.fixedVersion()).isEqualTo("9.2.7");
	}

	@Test
	void unspacedSlashInsideCellIsKeptWhenHeaderUsesSpacedSlash() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"취약점 / 제품명 / 영향받는 버전 / 해결 버전",
				"CVE-2031-1003 / Sample TCP/IP Stack / 2.2 미만 / N/A"));

		AffectedCandidate candidate = result.candidates().get(0);
		assertThat(candidate.entry().product()).isEqualTo("Sample TCP/IP Stack");
		assertThat(candidate.entry().fixed()).isEqualTo("N/A");
		assertThat(candidate.fixedVersion()).isNull();
	}

	@Test
	void tabInsideSlashRowSeparatesCells() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"취약점 / 제품명 / 영향받는 버전 / 해결 버전",
				"CVE-2031-1007 / Sample Agent / 1.0 이상 1.0.3 미만\t1.0.3 이상"));

		AffectedCandidate candidate = result.candidates().get(0);
		assertThat(candidate.entry().affected()).isEqualTo("1.0 이상 1.0.3 미만");
		assertThat(candidate.fixedVersion()).isEqualTo("1.0.3");
		assertThat(candidate.conditions().get(0).kind()).isEqualTo(ConditionKind.RANGE);
	}

	@Test
	void tabTableIsRead() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"취약점\t제품명\t영향받는 버전\t해결 버전",
				"CVE-2031-1004\tSampleOS\t7.6.0 이상 7.6.2 미만\t7.6.2 이상",
				"CVE-2031-1004\tSampleOS\t7.2 모든 버전\t새 계열로 이전"));

		assertThat(result.candidates()).hasSize(2);
		assertThat(result.candidates().get(1).conditions().get(0).kind()).isEqualTo(ConditionKind.BRANCH_ALL);
		assertThat(result.candidates().get(1).fixedVersion()).isNull();
		assertThat(result.candidates().get(1).entry().fixed()).isEqualTo("새 계열로 이전");
	}

	@Test
	void sameProductRowsWithDifferentUpperBoundsAreBranchEstimated() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"취약점 / 제품명 / 영향받는 버전 / 해결 버전",
				"CVE-2031-1005 / Sample Kernel / 7.1.8 미만 / 7.1.8 이상",
				"CVE-2031-1005 / Sample Kernel / 6.9.33 미만 / 6.9.33 이상",
				"CVE-2031-1006 / Sample Kernel / 7.1.8 미만 / 7.1.8 이상",
				"CVE-2031-1006 / Other Tool / 2.0 미만 / 2.0 이상"));

		List<VersionCondition> kernel = result.candidates().subList(0, 3).stream()
				.map(c -> c.conditions().get(0))
				.toList();
		assertThat(kernel).extracting(VersionCondition::branch).containsExactly("7.1", "6.9", "7.1");
		assertThat(kernel).allSatisfy(c -> assertThat(c.flags()).contains(ConditionFlag.BRANCH_ESTIMATED));
		VersionCondition other = result.candidates().get(3).conditions().get(0);
		assertThat(other.branch()).isNull();
		assertThat(other.flags()).isEmpty();
	}

	@Test
	void tableWithUnknownColumnKeepsKnownOnes() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"제품명 / 영향받는 버전 / 주요 취약점 내용",
				"SamplePKI / v1.2.8.9 이하 / 임의 파일 생성 가능"));

		AffectedCandidate candidate = result.candidates().get(0);
		assertThat(candidate.entry().product()).isEqualTo("SamplePKI");
		assertThat(candidate.entry().cveId()).isNull();
		assertThat(candidate.conditions().get(0).upper()).isEqualTo("1.2.8.9");
	}

	// ------------------------------------------------------------------ 항목 : 값

	@Test
	void keyValueBlocksBecomeCandidates() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품 및 해결 방안",
				" - 제조사명 : 예제네트웍스",
				" - 제품명 : SampleGate",
				" - 영향받는 버전 : 2.8.12.0.0 이상 2.8.19.0.11 미만",
				" - 해결 버전 : 2.8.19.0.11",
				" ",
				" - 제조사명 : 예제네트웍스",
				" - 제품명 : SampleGate",
				" - 영향받는 버전 : 2.8.20.0.0 이상 2.8.24.0.6 미만",
				" - 해결 버전 : 2.8.24.0.6",
				"□ 참고사이트"));

		assertThat(result.candidates()).hasSize(2);
		AffectedCandidate second = result.candidates().get(1);
		assertThat(second.entry().form()).isEqualTo(EntryForm.KEY_VALUE);
		assertThat(second.entry().vendor()).isEqualTo("예제네트웍스");
		assertThat(second.entry().product()).isEqualTo("SampleGate");
		assertThat(second.entry().lineNo()).isEqualTo(9);
		assertThat(second.fixedVersion()).isEqualTo("2.8.24.0.6");
	}

	@Test
	void keyValueWithInlineFixAndInheritedProduct() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품 및 해결 방안",
				"취약점 : CVE-2031-2001",
				"제품명 : Sample Kernel",
				"영향받는 버전 : 3.9 이상 5.10.257 미만 / 해결 버전 : 5.10.257 이상",
				"영향받는 버전 : 5.11 이상 5.15.208 미만 / 해결 버전 : 5.15.208 이상"));

		assertThat(result.candidates()).hasSize(2);
		AffectedCandidate second = result.candidates().get(1);
		assertThat(second.entry().product()).isEqualTo("Sample Kernel");
		assertThat(second.entry().cveId()).isEqualTo("CVE-2031-2001");
		assertThat(second.entry().affected()).isEqualTo("5.11 이상 5.15.208 미만");
		assertThat(second.fixedVersion()).isEqualTo("5.15.208");
	}

	@Test
	void bareVersionKeyOnlyInsideAffectedSection() {
		ExtractionResult inSection = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품",
				"  o 제품명 : 예제 업로더",
				"  o 버전 : 1.0.00 ~ 3.0.09"));
		assertThat(inSection.candidates()).hasSize(1);
		assertThat(inSection.candidates().get(0).conditions().get(0).upper()).isEqualTo("3.0.09");

		ExtractionResult outside = AdvisoryExtractor.extract(lines(
				"□ 설명",
				"  o 제품명 : 예제 업로더",
				"  o 버전 : 1.0.00 ~ 3.0.09",
				"□ 영향받는 제품",
				"  - 첨부파일 참고"));
		assertThat(outside.candidates()).isEmpty();
	}

	// ------------------------------------------------------------------ 2026.12-2 형식

	@Test
	void labelOnItsOwnLineTakesValueFromNextLines() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 개요",
				" o 예제재단은 보안 업데이트 발표",
				"□ 영향을 받는 제품 및 해결 방안",
				" o 취약점\t",
				"  - CVE-2031-6001",
				"",
				" o 제품명\t",
				"  - Example Server",
				" o 영향받는 버전\t",
				"  - 4.2.0 미만 / 4.1.8 미만",
				" o 해결 버전\t",
				"  - 4.2.0 / 4.1.8",
				"",
				" o 취약점\t",
				"  - CVE-2031-6002",
				" o 제품명\t",
				"  - Example Agent",
				" o 영향받는 버전\t",
				"  - 2.0 이하",
				"  - 1.5 이하",
				"□ 참고사이트"));

		assertThat(result.candidates()).hasSize(2);
		AffectedCandidate first = result.candidates().get(0);
		assertThat(first.entry().cveId()).isEqualTo("CVE-2031-6001");
		assertThat(first.entry().product()).isEqualTo("Example Server");
		assertThat(first.entry().affected()).isEqualTo("4.2.0 미만 / 4.1.8 미만");
		assertThat(first.entry().lineNo()).isEqualTo(10);
		assertThat(first.conditions()).extracting(VersionCondition::upper).containsExactly("4.2.0", "4.1.8");
		assertThat(first.conditions()).allSatisfy(c -> assertThat(c.flags()).contains(ConditionFlag.BRANCH_ESTIMATED));
		AffectedCandidate second = result.candidates().get(1);
		assertThat(second.entry().cveId()).isEqualTo("CVE-2031-6002");
		assertThat(second.entry().product()).isEqualTo("Example Agent");
		assertThat(second.entry().affected()).isEqualTo("2.0 이하, 1.5 이하");
		assertThat(second.conditions()).hasSize(2);
	}

	@Test
	void nonBreakingSpacesAreTreatedAsSpaces() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품 및 버전",
				"\u00a0ㅇ 제품명 : 예제 뷰어\u200b",
				"\u00a0ㅇ 영향받는 버전 : 3.2",
				"\u00a0ㅇ 해결된 버전 : 3.3"));

		assertThat(result.candidates()).hasSize(1);
		assertThat(result.candidates().get(0).entry().product()).isEqualTo("예제 뷰어");
		assertThat(result.candidates().get(0).conditions().get(0).exact()).isEqualTo("3.2");
	}

	@Test
	void severalKeyValuesOnOneLineAreSplit() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품 및 해결 방안",
				"- 취약점 : CVE-2031-6003 / - 제품명 : Sample Proxy / - 영향받는 버전 : 1.4.2 미만 / - 해결 버전 : 1.4.2 이상"));

		assertThat(result.candidates()).hasSize(1);
		AffectedCandidate candidate = result.candidates().get(0);
		assertThat(candidate.entry().cveId()).isEqualTo("CVE-2031-6003");
		assertThat(candidate.entry().product()).isEqualTo("Sample Proxy");
		assertThat(candidate.entry().affected()).isEqualTo("1.4.2 미만");
		assertThat(candidate.fixedVersion()).isEqualTo("1.4.2");
		assertThat(candidate.entry().lineNo()).isEqualTo(2);
	}

	@Test
	void slashInsideProductValueKeepsLineAsOneKeyValue() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품",
				"제품명 : Sample Suite CE / EE",
				"영향받는 버전 : 9.1 미만"));

		assertThat(result.candidates()).hasSize(1);
		assertThat(result.candidates().get(0).entry().product()).isEqualTo("Sample Suite CE / EE");
	}

	@Test
	void versionTableWithoutProductColumnInheritsProduct() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향을 받는 제품 및 해결 방안",
				"취약점 : CVE-2031-6004",
				"",
				"제품명 : Sample DB 15",
				"영향받는 버전 / 해결 버전",
				"15.8.1 미만 / 15.8.1 이상",
				"15.7.9 미만 / 15.7.9 이상",
				"",
				"제품명 : Sample DB 14",
				"영향받는 버전 / 해결 버전",
				"14.9.3 미만 / 14.9.3 이상",
				"□ 참고사이트"));

		assertThat(result.candidates()).extracting(c -> c.entry().product())
				.containsExactly("Sample DB 15", "Sample DB 15", "Sample DB 14");
		// 취약점은 제품을 이어받는 행에만 따라간다. 새 제품 묶음은 CVE가 없으면 공지의 모든 CVE를 적용 CVE로 쓴다.
		assertThat(result.candidates()).extracting(c -> c.entry().cveId())
				.containsExactly("CVE-2031-6004", "CVE-2031-6004", null);
		assertThat(result.candidates()).extracting(AffectedCandidate::fixedVersion)
				.containsExactly("15.8.1", "15.7.9", "14.9.3");
		assertThat(result.candidates().get(1).entry().lineNo()).isEqualTo(7);
		assertThat(result.candidates().get(1).entry().evidence()).isEqualTo("15.7.9 미만 / 15.7.9 이상");
	}

	@Test
	void loneLabelWithoutValueOrProseIsIgnored() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 영향받는 제품",
				" o 제품명",
				"",
				"□ 대응방안",
				" o 영향받는 버전",
				"□ 참고"));

		assertThat(result.candidates()).isEmpty();
	}

	// ------------------------------------------------------------------ 첨부·없음

	@Test
	void attachmentOnlySectionIsRecommendedForMoreInfo() {
		ExtractionResult result = AdvisoryExtractor.extract(lines(
				"□ 개요",
				"o 예제 제품 취약점 CVE-2031-3001",
				"□ 영향을 받는 제품 및 해결 방안",
				" - 첨부파일 참고",
				"□ 참고사이트"));

		assertThat(result.attachmentOnly()).isTrue();
		assertThat(result.candidates()).isEmpty();
		assertThat(result.cves()).extracting(CveHit::cveId).containsExactly("CVE-2031-3001");
	}

	@Test
	void noSectionNoCandidates() {
		ExtractionResult result = AdvisoryExtractor.extract("예제 기관에서 공유한 일반 보안 권고입니다.");

		assertThat(result.affectedSection()).isFalse();
		assertThat(result.attachmentOnly()).isFalse();
		assertThat(result.candidates()).isEmpty();
		assertThat(result.cves()).isEmpty();

		assertThat(AdvisoryExtractor.extract(null).candidates()).isEmpty();
	}

	@Test
	void entryLimitMarksTruncated() {
		StringBuilder text = new StringBuilder("취약점 / 제품명 / 영향받는 버전 / 해결 버전\n");
		for (int i = 0; i < AffectedSectionParser.MAX_ENTRIES + 5; i++) {
			text.append("CVE-2031-").append(5000 + i).append(" / Sample / 1.").append(i).append(" 미만 / 1.")
					.append(i).append('\n');
		}
		ExtractionResult result = AdvisoryExtractor.extract(text.toString());
		assertThat(result.candidates()).hasSize(AffectedSectionParser.MAX_ENTRIES);
		assertThat(result.truncated()).isTrue();
	}

}
