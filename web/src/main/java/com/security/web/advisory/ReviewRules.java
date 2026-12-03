package com.security.web.advisory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.ReviewSearchCriteria;
import com.security.persistence.sql.LikePatterns;
import com.security.web.advisory.AdvisoryReviewModels.ReviewQuery;

/**
 * 추출 검토 목록 조건 검증(SCR-04). 상태 없는 판단이며 단위 테스트로 확인한다.
 * 검색어가 CVE 번호 형식이면 CVE 후보 정확히 일치, 아니면 제목 부분 일치로 찾는다.
 */
final class ReviewRules {

	static final String NOT_EXTRACTED = "NOT_EXTRACTED";
	/** LINKED: 재수신으로 다른 공지에 연결한 행(D-052-2). 나머지는 공지의 가장 최근 판 상태(연결 행 제외). */
	static final Set<String> STATUSES = Set.of(NOT_EXTRACTED, "DRAFT", "REVIEW_REQUIRED", "APPROVED", "DEFERRED",
			"SUPERSEDED", "LINKED");
	static final int MAX_TEXT_QUERY = 100;
	/** 엑셀 최대 행 번호. advisory_receipt.row_no 검사 제약(V004)과 같다. */
	static final int MAX_ROW_NUMBER = 1_048_576;

	private static final Pattern ROW_NUMBER = Pattern.compile("^[0-9]{1,7}$");
	private static final Pattern CVE_QUERY = Pattern.compile("^CVE-\\d{4}-\\d{4,19}$", Pattern.CASE_INSENSITIVE);
	private static final Pattern MONTH = Pattern.compile("^[0-9]{4}-(0[1-9]|1[0-2])$");

	private ReviewRules() {
	}

	/** 검증 결과. criteria와 errors 중 하나만 의미가 있다. */
	record Parsed(ReviewSearchCriteria criteria, int page, int size, List<FieldErrorItem> errors) {
	}

	static Parsed parse(ReviewQuery query) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String month = blankToNull(query.reportMonth());
		if (month != null && !MONTH.matcher(month).matches()) {
			errors.add(new FieldErrorItem("reportMonth", "FORMAT", "기준월은 YYYY-MM 형식입니다."));
		}
		String status = blankToNull(query.status());
		if (status != null && !STATUSES.contains(status)) {
			errors.add(new FieldErrorItem("status", "NOT_ALLOWED", "허용되지 않은 추출 상태입니다."));
		}
		String source = text(query.source(), "source", errors);
		String q = text(query.q(), "q", errors);
		Integer row = rowNumber(query.row(), errors);
		int page = HistoryRules.page(query.page(), errors);
		int size = HistoryRules.size(query.size(), errors);
		if (!errors.isEmpty()) {
			return new Parsed(null, page, size, errors);
		}
		boolean cve = q != null && CVE_QUERY.matcher(q).matches();
		ReviewSearchCriteria criteria = new ReviewSearchCriteria(query.batchId(), month,
				source == null ? null : LikePatterns.contains(source),
				NOT_EXTRACTED.equals(status),
				NOT_EXTRACTED.equals(status) ? null : status,
				q == null || cve ? null : LikePatterns.contains(q),
				cve ? q.toUpperCase(Locale.ROOT) : null,
				row,
				size, (long) page * size);
		return new Parsed(criteria, page, size, List.of());
	}

	/** 행 번호는 1부터 엑셀 최대 행까지의 정수만 받는다. 빈 값이면 조건 없음(null). */
	private static Integer rowNumber(String raw, List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value == null) {
			return null;
		}
		if (ROW_NUMBER.matcher(value).matches()) {
			int number = Integer.parseInt(value);
			if (number >= 1 && number <= MAX_ROW_NUMBER) {
				return number;
			}
		}
		errors.add(new FieldErrorItem("row", "FORMAT", "행은 1부터 1048576 사이의 숫자로 입력해 주세요."));
		return null;
	}

	private static String text(String raw, String field, List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value != null && value.length() > MAX_TEXT_QUERY) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", "검색어는 100자 이내로 입력해 주세요."));
			return null;
		}
		return value;
	}

	private static String blankToNull(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.strip();
		return value.isEmpty() ? null : value;
	}

}
