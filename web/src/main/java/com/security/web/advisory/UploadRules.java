package com.security.web.advisory;

import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 업로드 입력 규칙(SCR-02, D-039-3). 상태 없는 판단만 모아 단위 테스트로 확인한다.
 */
final class UploadRules {

	static final YearMonth MIN_REPORT_MONTH = YearMonth.of(2000, 1);
	static final int MAX_FILENAME = 255;
	static final int MAX_NOTE = 500;

	private static final Pattern REPORT_MONTH = Pattern.compile("^[0-9]{4}-(0[1-9]|1[0-2])$");

	private UploadRules() {
	}

	/** 기준월: YYYY-MM, 2000-01부터 다음 달까지(다음 달 공지를 미리 받는 경우 허용). */
	static boolean isValidReportMonth(String value, YearMonth current) {
		if (value == null || !REPORT_MONTH.matcher(value).matches()) {
			return false;
		}
		YearMonth month = YearMonth.parse(value);
		return !month.isBefore(MIN_REPORT_MONTH) && !month.isAfter(current.plusMonths(1));
	}

	/**
	 * 표시용 원본 파일명. 경로 부분을 버리고 앞뒤 공백을 지운다. 확장자가 .xlsx가 아니거나, 비었거나, 너무 길거나,
	 * 제어문자가 있으면 null. 이 값은 표시에만 쓰고 파일 접근에 쓰지 않는다.
	 */
	static String displayFilename(String original) {
		if (original == null) {
			return null;
		}
		String name = original;
		int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
		if (slash >= 0) {
			name = name.substring(slash + 1);
		}
		name = name.strip();
		if (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_FILENAME
				|| name.chars().anyMatch(Character::isISOControl)) {
			return null;
		}
		if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx") || name.length() <= ".xlsx".length()) {
			return null;
		}
		return name;
	}

	/** 비고: 앞뒤 공백 제거, 빈 값은 null. 500자 초과나 줄바꿈·탭 외 제어문자는 형식 오류(INVALID). */
	static String note(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip();
		if (value.isEmpty()) {
			return null;
		}
		if (value.codePointCount(0, value.length()) > MAX_NOTE
				|| value.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) {
			return INVALID;
		}
		return value;
	}

	/** 형식 오류 표시용 값(항상 같은 참조). */
	static final String INVALID = "\u0000invalid";

	/** 같은 파일(SHA-256)의 기존 적재 대상 업로드. */
	record Existing(UUID id, String reportMonth) {
	}

	enum DecisionKind {
		/** 새 업로드로 받는다. */
		NEW,
		/** 같은 파일·같은 기준월이 있다. 다시 적재하지 않고 DUPLICATE로 기록한다. */
		DUPLICATE,
		/** 같은 파일이 다른 기준월로만 있다. 사용자 확인이 필요하다. */
		CONFIRM_OTHER_MONTH
	}

	/**
	 * @param duplicateOf DUPLICATE일 때 원래 업로드
	 * @param otherMonths CONFIRM_OTHER_MONTH일 때 기존 기준월(정렬, 중복 제거)
	 */
	record Decision(DecisionKind kind, UUID duplicateOf, List<String> otherMonths) {
	}

	/**
	 * 중복 업로드 판단(D-039-3): 같은 파일·같은 기준월이면 파일명과 관계없이 DUPLICATE,
	 * 같은 파일이 다른 기준월로만 있으면 확인을 받은 경우에만 NEW.
	 *
	 * @param existing          같은 파일의 적재 대상 업로드(오래된 순)
	 * @param confirmOtherMonth 사용자가 다른 기준월 경고를 확인했는지
	 */
	static Decision decide(List<Existing> existing, String reportMonth, boolean confirmOtherMonth) {
		for (Existing item : existing) {
			if (item.reportMonth().equals(reportMonth)) {
				return new Decision(DecisionKind.DUPLICATE, item.id(), List.of());
			}
		}
		List<String> otherMonths = existing.stream().map(Existing::reportMonth).distinct().sorted().toList();
		if (!otherMonths.isEmpty() && !confirmOtherMonth) {
			return new Decision(DecisionKind.CONFIRM_OTHER_MONTH, null, otherMonths);
		}
		return new Decision(DecisionKind.NEW, null, List.of());
	}

}
