package com.security.web.advisory;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.security.web.advisory.ExtractionModels.AffectedEntry;
import com.security.web.advisory.ExtractionModels.EntryForm;

/**
 * 공지 본문에서 영향 제품 줄을 찾는다(D-047-4). 값은 원문 그대로 두고 해석은 {@link VersionPhraseParser}가 한다.
 * <ul>
 * <li>표: 머리글 줄에 제품·영향 버전 칸이 있고 슬래시({@code " / "}) 또는 탭으로 나뉜 형식. 머리글 아래 줄을 같은 구분자로 읽는다.
 * 칸 수가 머리글보다 많으면 제품 칸 안의 슬래시로 보고 제품 칸에 합친다("CE / EE").</li>
 * <li>항목 : 값: "제품명 : …", "영향받는 버전 : …" 줄. 영향 제품 절(□ 영향…받는…)이 있으면 그 절 안에서만 읽는다.
 * 다음 형식도 항목 : 값으로 바꿔 읽는다(2026.12-2):
 * <ul>
 * <li>항목 이름만 있는 줄 다음 줄(들)에 값: "o 제품명" / "  - 값". 값이 여러 줄이면 쉼표로 잇는다.</li>
 * <li>한 줄에 여러 항목: "- 취약점 : … / - 제품명 : … / - 영향받는 버전 : …"(모든 조각이 알려진 항목일 때만).</li>
 * <li>제품 칸 없는 버전 표: "제품명 : …" 다음 "영향받는 버전 / 해결 버전" 머리글과 값 줄. 제품은 앞 항목에서 이어받는다.</li>
 * </ul></li>
 * </ul>
 * 줄 앞뒤의 특수 공백(줄바꿈 없는 공백, 전각 공백)은 공백으로, 폭 없는 공백은 지운 뒤 읽는다.</li>
 * 공지 원문 형식이 정해져 있지 않으므로 찾지 못한 줄은 담당자가 원문을 보고 입력한다(누락은 후보가 없다는 뜻이지 영향 없음이 아니다).
 */
final class AffectedSectionParser {

	static final int MAX_ENTRIES = 300;
	static final int MAX_EVIDENCE = 500;
	static final int MAX_CELL = 500;

	enum Column {
		CVE, VENDOR, PRODUCT, AFFECTED, FIXED
	}

	private static final Map<String, Column> HEADER_KEYS = Map.ofEntries(
			Map.entry("취약점", Column.CVE),
			Map.entry("cve", Column.CVE),
			Map.entry("cveid", Column.CVE),
			Map.entry("제조사", Column.VENDOR),
			Map.entry("제조사명", Column.VENDOR),
			Map.entry("벤더", Column.VENDOR),
			Map.entry("제품", Column.PRODUCT),
			Map.entry("제품명", Column.PRODUCT),
			Map.entry("영향받는버전", Column.AFFECTED),
			Map.entry("영향을받는버전", Column.AFFECTED),
			Map.entry("영향버전", Column.AFFECTED),
			Map.entry("취약버전", Column.AFFECTED),
			Map.entry("해결버전", Column.FIXED),
			Map.entry("해결방안", Column.FIXED),
			Map.entry("패치버전", Column.FIXED));

	/** 제품 칸 없는 버전 표의 칸을 항목 : 값 줄로 바꿀 때 쓰는 이름. */
	private static final Map<Column, String> COLUMN_LABELS = Map.of(Column.CVE, "취약점", Column.AFFECTED, "영향받는 버전",
			Column.FIXED, "해결 버전");

	/** 항목 : 값 줄에서만 쓰는 추가 이름("버전 : 1.0 ~ 2.0"은 영향 제품 절 안에서만 영향 버전으로 본다). */
	private static final Map<String, Column> KEY_VALUE_EXTRA = Map.of("버전", Column.AFFECTED);

	private static final Pattern SECTION = Pattern.compile("^\\s*□\\s*영향\\s*(?:을)?\\s*받는.*$");
	private static final Pattern SECTION_ANY = Pattern.compile("^\\s*□.*$");
	private static final Pattern KEY_VALUE = Pattern.compile("^\\s*[-o·*ㅇ○•▶]?\\s*([가-힣A-Za-z ]{2,15}?)\\s*[:：]\\s*(.+)$");
	/** 항목 이름만 있는 줄("o 제품명", "ㅇ 영향받는 버전 :"). 값은 다음 줄에 있다. */
	private static final Pattern LONE_LABEL = Pattern.compile("^\\s*(?:[-o·*ㅇ○•▶]\\s*)?([가-힣A-Za-z ]{2,15})\\s*[:：]?\\s*$");
	/** 줄 앞 글머리("- ", "o ", "· ") */
	private static final Pattern LEADING_BULLET = Pattern.compile("^\\s*[-o·*ㅇ○•▶]\\s+");
	/** 줄바꿈 없는 공백·전각 공백 등(Java \\s가 공백으로 보지 않는 문자) */
	private static final Pattern ODD_SPACE = Pattern.compile("[\\u00A0\\u2007\\u202F\\u3000]");
	private static final Pattern ZERO_WIDTH = Pattern.compile("[\\u200B\\u200C\\u200D\\uFEFF]");
	/** 머리글이 " / "(앞뒤 공백)로 나뉘면 값 줄도 공백 있는 슬래시로만 나눈다("N/A", "TCP/IP"는 한 칸). */
	private static final Pattern SPACED_SLASH = Pattern.compile("\\s+/\\s+");
	private static final Pattern SLASH = Pattern.compile("\\s*/\\s*");
	/** 슬래시 표의 값 줄 안에서 탭으로 나뉜 칸("영향 버전<탭>해결 버전")도 칸으로 본다. */
	private static final Pattern SPACED_SLASH_OR_TAB = Pattern.compile("\\s+/\\s+|\\t+");
	private static final Pattern SLASH_OR_TAB = Pattern.compile("\\s*/\\s*|\\t+");
	private static final Pattern BULLET = Pattern.compile("^[o·*ㅇ○•▶\\-]\\s+");
	private static final Pattern TAB = Pattern.compile("\\t+");
	/** "3.9 이상 5.10 미만 / 해결 버전 : 5.10 이상"처럼 한 줄에 해결 버전이 붙은 값 */
	private static final Pattern INLINE_FIXED = Pattern.compile("^(.*?)\\s*/\\s*해결\\s*버전\\s*[:：]\\s*(.+)$");

	private AffectedSectionParser() {
	}

	/**
	 * @param affectedSection 영향 제품 절을 찾았는지
	 * @param sectionText     절 본문(없으면 null)
	 * @param entries         영향 제품 줄(최대 {@link #MAX_ENTRIES})
	 * @param truncated       상한을 넘어 일부만 담았는지
	 */
	record Parsed(boolean affectedSection, String sectionText, List<AffectedEntry> entries, boolean truncated) {
	}

	static Parsed parse(String content) {
		if (content == null || content.isBlank()) {
			return new Parsed(false, null, List.of(), false);
		}
		String[] lines = content.split("\\r?\\n", -1);
		for (int i = 0; i < lines.length; i++) {
			lines[i] = cleanSpaces(lines[i]);
		}
		int[] section = findSection(lines);
		List<AffectedEntry> entries = new ArrayList<>();
		boolean truncated = readTables(lines, entries);
		int from = section == null ? 0 : section[0];
		int to = section == null ? lines.length : section[1];
		if (entries.isEmpty()) {
			truncated |= readKeyValues(lines, from, to, section != null, entries);
		}
		String sectionText = null;
		if (section != null) {
			StringBuilder text = new StringBuilder();
			for (int i = section[0]; i < section[1]; i++) {
				text.append(lines[i]).append('\n');
			}
			sectionText = text.toString();
		}
		return new Parsed(section != null, sectionText, List.copyOf(entries), truncated);
	}

	// ------------------------------------------------------------------ 절

	/** 영향 제품 절의 본문 줄 범위 [시작, 끝). 없으면 null. */
	private static int[] findSection(String[] lines) {
		for (int i = 0; i < lines.length; i++) {
			if (SECTION.matcher(lines[i]).matches()) {
				int end = i + 1;
				while (end < lines.length && !SECTION_ANY.matcher(lines[end]).matches()) {
					end++;
				}
				return new int[] { i + 1, end };
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ 표

	private static boolean readTables(String[] lines, List<AffectedEntry> entries) {
		for (int i = 0; i < lines.length; i++) {
			Header header = header(lines[i]);
			if (header == null) {
				continue;
			}
			int j = i + 1;
			for (; j < lines.length; j++) {
				String line = lines[j];
				if (line.isBlank()) {
					continue;
				}
				String trimmed = line.strip();
				if (trimmed.startsWith("※") || trimmed.startsWith("□") || header(line) != null) {
					break;
				}
				List<String> cells = split(line, header.rowSeparator());
				if (cells.size() < 2) {
					break;
				}
				if (entries.size() >= MAX_ENTRIES) {
					return true;
				}
				entries.add(tableEntry(header, cells, j + 1, trimmed));
			}
			i = j - 1;
		}
		return false;
	}

	private record Header(List<Column> columns, Pattern separator) {

		/** 값 줄 구분자: 슬래시 표는 탭도 칸 구분으로 본다. */
		Pattern rowSeparator() {
			if (separator == SPACED_SLASH) {
				return SPACED_SLASH_OR_TAB;
			}
			return separator == SLASH ? SLASH_OR_TAB : separator;
		}
	}

	private static Header header(String line) {
		Header header = anyHeader(line);
		return header != null && header.columns().contains(Column.PRODUCT) && header.columns().contains(Column.AFFECTED)
				? header : null;
	}

	/** 제품 칸 없이 영향 버전 칸이 있는 머리글("영향받는 버전 / 해결 버전"). 제품은 앞 항목 : 값에서 이어받는다. */
	private static Header versionHeader(String line) {
		Header header = anyHeader(line);
		return header != null && !header.columns().contains(Column.PRODUCT) && header.columns().contains(Column.AFFECTED)
				? header : null;
	}

	private static Header anyHeader(String line) {
		Pattern separator;
		if (line.indexOf('\t') >= 0) {
			separator = TAB;
		} else if (SPACED_SLASH.matcher(line).find()) {
			separator = SPACED_SLASH;
		} else if (line.indexOf('/') >= 0) {
			separator = SLASH;
		} else {
			return null;
		}
		List<String> cells = split(line, separator);
		if (cells.size() < 2) {
			return null;
		}
		List<Column> columns = new ArrayList<>(cells.size());
		for (String cell : cells) {
			columns.add(HEADER_KEYS.get(key(cell)));
		}
		return new Header(columns, separator);
	}

	private static AffectedEntry tableEntry(Header header, List<String> rawCells, int lineNo, String evidence) {
		List<String> cells = new ArrayList<>(rawCells);
		int productIndex = header.columns().indexOf(Column.PRODUCT);
		int extra = cells.size() - header.columns().size();
		if (extra > 0 && productIndex >= 0) {
			// 제품 칸 안의 슬래시: 오른쪽 칸(영향·해결 버전)을 기준으로 남는 칸을 제품에 합친다.
			String product = String.join(" / ", cells.subList(productIndex, productIndex + extra + 1));
			cells.subList(productIndex, productIndex + extra + 1).clear();
			cells.add(productIndex, product);
		}
		Map<Column, String> values = new EnumMap<>(Column.class);
		for (int k = 0; k < header.columns().size() && k < cells.size(); k++) {
			Column column = header.columns().get(k);
			if (column != null && !values.containsKey(column)) {
				values.put(column, cell(cells.get(k)));
			}
		}
		return entry(values, EntryForm.TABLE, lineNo, evidence);
	}

	private static List<String> split(String line, Pattern separator) {
		List<String> cells = new ArrayList<>();
		for (String cell : separator.split(line.strip(), -1)) {
			String value = cell.strip();
			if (!value.isEmpty()) {
				cells.add(value);
			}
		}
		return cells;
	}

	// ------------------------------------------------------------------ 항목 : 값

	/**
	 * 항목 : 값으로 읽을 줄.
	 *
	 * @param no       원문 줄 번호(1부터)
	 * @param text     "항목 : 값" 형식으로 바꾼 줄
	 * @param evidence 근거로 보일 원문 줄
	 */
	private record Line(int no, String text, String evidence) {
	}

	/** 항목 이름만 있는 줄·한 줄 여러 항목·제품 칸 없는 버전 표를 "항목 : 값" 줄로 바꾼다. 그 밖의 줄은 그대로 둔다. */
	private static List<Line> keyValueLines(String[] lines, int from, int to, boolean inSection) {
		List<Line> out = new ArrayList<>();
		for (int i = from; i < to; i++) {
			String line = lines[i];
			String label = loneLabel(line, inSection);
			if (label != null) {
				i = readLabelBlock(lines, i, to, inSection, label, out);
				continue;
			}
			Header versions = versionHeader(line);
			if (versions != null) {
				i = readVersionTable(lines, i, to, versions, out);
				continue;
			}
			List<String> segments = split(line, SPACED_SLASH);
			if (segments.size() >= 2 && segments.stream().allMatch(segment -> knownKeyValue(segment, inSection))) {
				for (String segment : segments) {
					out.add(new Line(i + 1, segment, line.strip()));
				}
				continue;
			}
			out.add(new Line(i + 1, line, line.strip()));
		}
		return out;
	}

	/** "o 제품명" 다음 줄의 값. 첫 값 줄은 글머리가 없어도 되고, 이어지는 값 줄은 글머리가 있어야 한다. @return 마지막으로 읽은 줄 */
	private static int readLabelBlock(String[] lines, int labelIndex, int to, boolean inSection, String label,
			List<Line> out) {
		int i = labelIndex + 1;
		while (i < to && lines[i].isBlank()) {
			i++;
		}
		List<String> values = new ArrayList<>();
		int first = i;
		while (i < to && !lines[i].isBlank() && !boundary(lines[i], inSection)
				&& (i == first || LEADING_BULLET.matcher(lines[i]).find())) {
			values.add(LEADING_BULLET.matcher(lines[i]).replaceFirst("").strip());
			i++;
		}
		if (values.isEmpty()) {
			return labelIndex;
		}
		// 값이 여러 줄이면 한 값으로 잇는다(영향 버전은 쉼표 나열로 해석해 조건 여러 개가 된다).
		StringBuilder evidence = new StringBuilder();
		for (int k = first; k < i; k++) {
			evidence.append(k == first ? "" : " ").append(lines[k].strip());
		}
		out.add(new Line(first + 1, label + " : " + String.join(", ", values), evidence.toString()));
		return i - 1;
	}

	/** 제품 칸 없는 버전 표의 값 줄을 "영향받는 버전 : …", "해결 버전 : …" 줄로 바꾼다. @return 마지막으로 읽은 줄 */
	private static int readVersionTable(String[] lines, int headerIndex, int to, Header header, List<Line> out) {
		int i = headerIndex + 1;
		for (; i < to; i++) {
			String line = lines[i];
			if (line.isBlank()) {
				break;
			}
			String trimmed = line.strip();
			if (trimmed.startsWith("※") || trimmed.startsWith("□") || header(line) != null || versionHeader(line) != null) {
				break;
			}
			List<String> cells = split(line, header.rowSeparator());
			if (cells.size() < 2 || KEY_VALUE.matcher(line).matches()) {
				break;
			}
			for (Column column : List.of(Column.CVE, Column.AFFECTED, Column.FIXED)) {
				int index = header.columns().indexOf(column);
				if (index >= 0 && index < cells.size()) {
					out.add(new Line(i + 1, COLUMN_LABELS.get(column) + " : " + cells.get(index), trimmed));
				}
			}
		}
		return i - 1;
	}

	/** 항목 이름만 있는 줄이면 그 이름, 아니면 null. */
	private static String loneLabel(String line, boolean inSection) {
		Matcher matcher = LONE_LABEL.matcher(line);
		if (!matcher.matches()) {
			return null;
		}
		String name = matcher.group(1).strip();
		return column(key(name), inSection) == null ? null : name;
	}

	private static boolean knownKeyValue(String text, boolean inSection) {
		Matcher matcher = KEY_VALUE.matcher(text);
		return matcher.matches() && column(key(matcher.group(1)), inSection) != null;
	}

	/** 값 줄이 끝나는 곳: 절 머리, 참고 표시, 다른 항목 이름·항목 : 값 줄. */
	private static boolean boundary(String line, boolean inSection) {
		String trimmed = line.strip();
		return trimmed.startsWith("□") || trimmed.startsWith("※") || loneLabel(line, inSection) != null
				|| knownKeyValue(line, inSection);
	}

	private static Column column(String name, boolean inSection) {
		Column column = HEADER_KEYS.get(name);
		return column == null && inSection ? KEY_VALUE_EXTRA.get(name) : column;
	}

	/** 특수 공백은 공백으로, 폭 없는 공백은 지운다(줄 수는 그대로). */
	static String cleanSpaces(String line) {
		return ZERO_WIDTH.matcher(ODD_SPACE.matcher(line).replaceAll(" ")).replaceAll("");
	}

	private static boolean readKeyValues(String[] lines, int from, int to, boolean inSection,
			List<AffectedEntry> entries) {
		Map<Column, String> current = new EnumMap<>(Column.class);
		int affectedLine = 0;
		String evidence = null;
		for (Line line : keyValueLines(lines, from, to, inSection)) {
			Matcher matcher = KEY_VALUE.matcher(line.text());
			if (!matcher.matches()) {
				continue;
			}
			Column column = column(key(matcher.group(1)), inSection);
			if (column == null) {
				continue;
			}
			String value = matcher.group(2).strip();
			// 새 묶음 시작: 이미 영향 버전까지 읽은 뒤 제품·제조사·취약점·영향 버전이 다시 나오면 앞 묶음을 닫는다.
			if (current.containsKey(Column.AFFECTED) && column != Column.FIXED) {
				if (!flush(current, affectedLine, evidence, entries)) {
					return true;
				}
				current = new EnumMap<>(Column.class);
			}
			if (column == Column.AFFECTED) {
				Matcher inline = INLINE_FIXED.matcher(value);
				if (inline.matches()) {
					value = inline.group(1).strip();
					current.put(Column.FIXED, cell(inline.group(2)));
				}
				affectedLine = line.no();
				evidence = line.evidence();
			}
			current.put(column, cell(value));
		}
		return !flush(current, affectedLine, evidence, entries);
	}

	/** @return 상한을 넘지 않았으면 true */
	private static boolean flush(Map<Column, String> current, int lineNo, String evidence,
			List<AffectedEntry> entries) {
		if (!current.containsKey(Column.AFFECTED)) {
			return true;
		}
		if (entries.size() >= MAX_ENTRIES) {
			return false;
		}
		// 제품명을 한 번만 적고 영향 버전 줄만 이어지는 형식: 앞 묶음의 제조사·제품·취약점을 이어받는다.
		if (!current.containsKey(Column.PRODUCT) && !entries.isEmpty()) {
			AffectedEntry previous = entries.get(entries.size() - 1);
			if (previous.form() == EntryForm.KEY_VALUE) {
				putIfPresent(current, Column.PRODUCT, previous.product());
				putIfPresent(current, Column.VENDOR, previous.vendor());
				if (!current.containsKey(Column.CVE)) {
					putIfPresent(current, Column.CVE, previous.cveId());
				}
			}
		}
		entries.add(entry(current, EntryForm.KEY_VALUE, lineNo, evidence));
		return true;
	}

	private static void putIfPresent(Map<Column, String> values, Column column, String value) {
		if (value != null && !values.containsKey(column)) {
			values.put(column, value);
		}
	}

	// ------------------------------------------------------------------ 공통

	private static AffectedEntry entry(Map<Column, String> values, EntryForm form, int lineNo, String evidence) {
		String cveText = values.get(Column.CVE);
		return new AffectedEntry(CveExtractor.first(cveText), values.get(Column.VENDOR), values.get(Column.PRODUCT),
				values.getOrDefault(Column.AFFECTED, ""), values.get(Column.FIXED), form, lineNo,
				truncate(evidence, MAX_EVIDENCE));
	}

	/** 머리글·항목 이름 비교값: NFKC, 공백·기호 제거, 소문자. */
	static String key(String text) {
		String value = BULLET.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC).strip()).replaceFirst("");
		return value.replaceAll("[\\s\\-_:：·*()]", "").toLowerCase(Locale.ROOT);
	}

	private static String cell(String value) {
		return truncate(value.strip(), MAX_CELL);
	}

	private static String truncate(String value, int max) {
		if (value == null) {
			return null;
		}
		return value.length() <= max ? value : value.substring(0, max);
	}

}
