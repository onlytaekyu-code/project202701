package com.security.web.advisory;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 공지 날짜 필드(등록일·조치예정일·조치일) 해석(sub01 §4.1 "날짜 실패 원문+경고").
 * <p>
 * 날짜 서식 셀은 셀 날짜를 그대로 쓰고, 문자열은 흔한 표기만 받는다. 해석하지 못하면 null이며 원문은 호출 측이 보존한다.
 * 시각이 붙어 있으면 날짜 부분만 쓴다. 연도 두 자리·월 이름 등 모호한 표기는 해석하지 않는다(추정 금지).
 */
final class DateValues {

	/** 2026-05-01, 2026.5.1, 2026/05/01, 2026. 5. 1., 2026년 5월 1일 (뒤에 시각 등이 붙어도 됨) */
	private static final Pattern SEPARATED = Pattern.compile(
			"^(\\d{4})\\s*[-./년]\\s*(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})\\s*(?:[.일])?(?:[\\sT].*)?$");
	/** 20260501 */
	private static final Pattern COMPACT = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})$");

	private DateValues() {
	}

	/**
	 * @param cell 셀(없으면 null)
	 * @return 날짜. 값이 없거나 해석할 수 없으면 null
	 */
	static LocalDate parse(SheetData.Cell cell) {
		if (cell == null) {
			return null;
		}
		if (cell.date() != null) {
			return cell.date();
		}
		return parse(cell.text());
	}

	static LocalDate parse(String raw) {
		if (raw == null) {
			return null;
		}
		String text = Normalizer.normalize(raw, Normalizer.Form.NFKC).strip();
		if (text.isEmpty()) {
			return null;
		}
		Matcher matcher = SEPARATED.matcher(text);
		if (!matcher.matches()) {
			matcher = COMPACT.matcher(text);
			if (!matcher.matches()) {
				return null;
			}
		}
		try {
			return LocalDate.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
					Integer.parseInt(matcher.group(3)));
		} catch (DateTimeException | NumberFormatException e) {
			return null;
		}
	}

}
