package com.security.web.advisory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.security.web.advisory.ExtractionModels.CveHit;

/**
 * 본문에서 CVE 번호를 찾는다(sub01 §4.1 정규식 {@code (?i)\bCVE-\d{4}-\d{4,}\b}).
 * <p>
 * Java의 {@code \b}는 버전마다 ASCII·유니코드 기준이 달라, 경계를 "앞뒤가 영문·숫자·밑줄이 아님"으로 명시한다.
 * 한글이 바로 붙은 표기("취약점CVE-…")도 찾는다. 결과는 대문자로 통일하고 처음 나온 순서를 지킨다.
 * 번호가 실제로 발급된 CVE인지는 확인하지 않는다(정규식 추출 수, sub01 §1.4).
 */
final class CveExtractor {

	static final int MAX_CVES = 500;

	private static final Pattern CVE = Pattern.compile("(?<![A-Za-z0-9_])CVE-\\d{4}-\\d{4,}(?![A-Za-z0-9_])",
			Pattern.CASE_INSENSITIVE);

	private CveExtractor() {
	}

	/**
	 * @param hits      처음 나온 순서의 CVE(최대 {@link #MAX_CVES}개)
	 * @param truncated 상한을 넘는 번호가 있어 일부만 담았는지
	 */
	record Extracted(List<CveHit> hits, boolean truncated) {
	}

	/** @param text 본문(null이면 빈 결과) */
	static Extracted extract(String text) {
		if (text == null || text.isEmpty()) {
			return new Extracted(List.of(), false);
		}
		Map<String, int[]> found = new LinkedHashMap<>();
		boolean truncated = false;
		int line = 1;
		int scanned = 0;
		Matcher matcher = CVE.matcher(text);
		while (matcher.find()) {
			for (; scanned < matcher.start(); scanned++) {
				if (text.charAt(scanned) == '\n') {
					line++;
				}
			}
			String id = matcher.group().toUpperCase(Locale.ROOT);
			int[] slot = found.get(id);
			if (slot != null) {
				slot[0]++;
			} else if (found.size() < MAX_CVES) {
				found.put(id, new int[] { 1, line });
			} else {
				truncated = true;
			}
		}
		List<CveHit> hits = new ArrayList<>(found.size());
		found.forEach((id, slot) -> hits.add(new CveHit(id, slot[0], slot[1])));
		return new Extracted(hits, truncated);
	}

	/** 문자열 안 첫 CVE(표의 취약점 칸 등). 없으면 null. */
	static String first(String text) {
		if (text == null) {
			return null;
		}
		Matcher matcher = CVE.matcher(text);
		return matcher.find() ? matcher.group().toUpperCase(Locale.ROOT) : null;
	}

}
