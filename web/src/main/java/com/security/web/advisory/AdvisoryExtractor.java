package com.security.web.advisory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.security.web.advisory.ExtractionModels.AffectedCandidate;
import com.security.web.advisory.ExtractionModels.AffectedEntry;
import com.security.web.advisory.ExtractionModels.ExtractionResult;
import com.security.web.advisory.ExtractionModels.PhraseResult;
import com.security.web.advisory.ExtractionModels.VersionCondition;

/**
 * 공지 1건의 후보 추출(sub01 §4.1 추출 알고리즘, D-045-4·11). DB·외부 호출 없는 순수 함수다.
 * <ol>
 * <li>CVE: 내용(본문)에서 찾는다. 기준 문서 집계(고유 334, 미기재 40)도 내용 기준이다(D-045).</li>
 * <li>영향 제품 줄: 표·항목 : 값 형식을 찾아 원문 그대로 둔다.</li>
 * <li>버전 해석: 줄마다 조건 후보를 만들고, 같은 제품의 여러 줄이 각각 "미만"·"이하"이면 계열별 조건으로 바꾼다.</li>
 * <li>첨부파일 안내만 있는 영향 제품 절은 "추가자료 필요" 추천으로 표시한다(상태는 바꾸지 않음).</li>
 * </ol>
 * 원문에 없는 CVSS·해결 버전·악용 여부는 만들지 않는다.
 */
final class AdvisoryExtractor {

	private AdvisoryExtractor() {
	}

	static ExtractionResult extract(String content) {
		CveExtractor.Extracted cves = CveExtractor.extract(content);
		AffectedSectionParser.Parsed parsed = AffectedSectionParser.parse(content);

		List<PhraseResult> phrases = new ArrayList<>(parsed.entries().size());
		for (AffectedEntry entry : parsed.entries()) {
			phrases.add(VersionPhraseParser.parse(entry.affected(), entry.fixed()));
		}
		List<List<VersionCondition>> conditions = estimateBranchesPerProduct(parsed.entries(), phrases);

		List<AffectedCandidate> candidates = new ArrayList<>(parsed.entries().size());
		for (int i = 0; i < parsed.entries().size(); i++) {
			candidates.add(new AffectedCandidate(parsed.entries().get(i), conditions.get(i),
					phrases.get(i).fixedVersion()));
		}
		boolean attachmentOnly = parsed.affectedSection() && candidates.isEmpty()
				&& parsed.sectionText() != null && parsed.sectionText().contains("첨부");
		return new ExtractionResult(cves.hits(), candidates, attachmentOnly, parsed.affectedSection(),
				cves.truncated() || parsed.truncated());
	}

	/**
	 * 같은 제품(원문 정규화 값)의 줄들에서 상한만 있는 조건을 모아 계열 추정을 적용한다(D-045-11).
	 * 같은 상한이 CVE마다 반복된 경우(서로 다른 상한이 1개)는 바꾸지 않는다.
	 */
	private static List<List<VersionCondition>> estimateBranchesPerProduct(List<AffectedEntry> entries,
			List<PhraseResult> phrases) {
		Map<String, List<Integer>> byProduct = new LinkedHashMap<>();
		for (int i = 0; i < entries.size(); i++) {
			byProduct.computeIfAbsent(productKey(entries.get(i)), key -> new ArrayList<>()).add(i);
		}
		List<List<VersionCondition>> result = new ArrayList<>(entries.size());
		for (PhraseResult phrase : phrases) {
			result.add(phrase.conditions());
		}
		for (List<Integer> indexes : byProduct.values()) {
			if (indexes.size() < 2) {
				continue;
			}
			List<VersionCondition> all = new ArrayList<>();
			for (int index : indexes) {
				all.addAll(result.get(index));
			}
			List<VersionCondition> estimated = VersionPhraseParser.estimateBranches(all);
			if (estimated == all) {
				continue;
			}
			int offset = 0;
			for (int index : indexes) {
				int size = result.get(index).size();
				result.set(index, List.copyOf(estimated.subList(offset, offset + size)));
				offset += size;
			}
		}
		return result;
	}

	private static String productKey(AffectedEntry entry) {
		String vendor = entry.vendor() == null ? "" : VersionPhraseParser.normalize(entry.vendor());
		String product = entry.product() == null ? "" : VersionPhraseParser.normalize(entry.product());
		return (vendor + "\u0000" + product).toLowerCase(Locale.ROOT);
	}

}
