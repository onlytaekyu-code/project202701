package com.security.web.advisory;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadHistoryCriteria;
import com.security.persistence.sql.LikePatterns;

/**
 * 업로드 이력·수신 행 목록의 조회 조건 검증(SCR-06). 상태 없는 판단이며 단위 테스트로 확인한다.
 * 허용 값만 받고, 날짜는 화면 기준 시간대(Asia/Seoul)의 하루 범위를 DB 시각 범위로 바꾼다.
 */
final class HistoryRules {

	static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Seoul");
	static final Set<Integer> PAGE_SIZES = Set.of(20, 50, 100);
	static final int DEFAULT_PAGE_SIZE = 50;
	static final int MAX_TEXT_QUERY = 100;
	static final int MAX_PAGE = 10_000;
	static final Set<String> BATCH_STATUSES = Set.of("RECEIVED", "MAPPED", "PREVIEWED", "COMMITTED", "FAILED",
			"DUPLICATE");
	static final Set<String> RECEIPT_FILTERS = Set.of("RECEIVED", "CANDIDATE", "EXCLUDED", "WARNING");
	/** 정렬 필드(요청 값) -> 조회 조건의 정렬 코드. 매퍼는 코드별 고정 SQL만 쓴다. */
	static final Map<String, String> SORT_FIELDS = Map.of("createdAt", "CREATED_AT", "reportMonth", "REPORT_MONTH",
			"filename", "FILENAME", "committedAt", "COMMITTED_AT");
	static final String DEFAULT_SORT = "createdAt,desc";

	private HistoryRules() {
	}

	/** 검증 결과. criteria와 errors 중 하나만 의미가 있다. */
	record Parsed(UploadHistoryCriteria criteria, int page, int size, List<FieldErrorItem> errors) {
	}

	static Parsed parse(String kind, AdvisoryHistoryModels.HistoryQuery query) {
		List<FieldErrorItem> errors = new ArrayList<>();
		LocalDate from = date(query.from(), "from", errors);
		LocalDate to = date(query.to(), "to", errors);
		if (from != null && to != null && from.isAfter(to)) {
			errors.add(new FieldErrorItem("to", "RANGE", "끝 날짜는 시작 날짜보다 같거나 뒤여야 합니다."));
		}
		String reportMonth = blankToNull(query.reportMonth());
		if (reportMonth != null && !reportMonth.matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) {
			errors.add(new FieldErrorItem("reportMonth", "FORMAT", "기준월은 YYYY-MM 형식입니다."));
		}
		String status = blankToNull(query.status());
		if (status != null && !BATCH_STATUSES.contains(status)) {
			errors.add(new FieldErrorItem("status", "NOT_ALLOWED", "허용되지 않은 상태입니다."));
		}
		String q = text(query.q(), "q", errors);
		String source = text(query.source(), "source", errors);
		int page = page(query.page(), errors);
		int size = size(query.size(), errors);
		String[] sort = sort(query.sort(), errors);
		if (!errors.isEmpty()) {
			return new Parsed(null, page, size, errors);
		}
		OffsetDateTime createdFrom = from == null ? null : from.atStartOfDay(DISPLAY_ZONE).toOffsetDateTime();
		OffsetDateTime createdTo = to == null ? null : to.plusDays(1).atStartOfDay(DISPLAY_ZONE).toOffsetDateTime();
		UploadHistoryCriteria criteria = new UploadHistoryCriteria(kind, createdFrom, createdTo, reportMonth, status,
				q == null ? null : LikePatterns.contains(q), source == null ? null : LikePatterns.contains(source),
				SORT_FIELDS.get(sort[0]), "desc".equals(sort[1]), size, (long) page * size);
		return new Parsed(criteria, page, size, List.of());
	}

	/** 정렬: "필드,asc|desc". 비면 등록일 내림차순. 결과는 [필드, 방향]. */
	static String[] sort(String raw, List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value == null) {
			value = DEFAULT_SORT;
		}
		String[] parts = value.split(",", -1);
		if (parts.length != 2 || !SORT_FIELDS.containsKey(parts[0])
				|| !("asc".equals(parts[1]) || "desc".equals(parts[1]))) {
			errors.add(new FieldErrorItem("sort", "NOT_ALLOWED", "허용되지 않은 정렬입니다."));
			return DEFAULT_SORT.split(",");
		}
		return parts;
	}

	/** 수신 행 목록 필터: 상태(RECEIVED/CANDIDATE/EXCLUDED) 또는 WARNING(경고 있는 행). null이면 전체. */
	static String receiptFilter(String raw, List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value != null && !RECEIPT_FILTERS.contains(value)) {
			errors.add(new FieldErrorItem("filter", "NOT_ALLOWED", "허용되지 않은 필터입니다."));
			return null;
		}
		return value;
	}

	static int page(Integer raw, List<FieldErrorItem> errors) {
		if (raw == null) {
			return 0;
		}
		if (raw < 0 || raw > MAX_PAGE) {
			errors.add(new FieldErrorItem("page", "RANGE", "페이지 번호가 범위를 벗어났습니다."));
			return 0;
		}
		return raw;
	}

	static int size(Integer raw, List<FieldErrorItem> errors) {
		if (raw == null) {
			return DEFAULT_PAGE_SIZE;
		}
		if (!PAGE_SIZES.contains(raw)) {
			errors.add(new FieldErrorItem("size", "NOT_ALLOWED", "페이지 크기는 20, 50, 100 중 하나입니다."));
			return DEFAULT_PAGE_SIZE;
		}
		return raw;
	}

	private static LocalDate date(String raw, String field, List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value == null) {
			return null;
		}
		try {
			if (!value.matches("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")) {
				throw new DateTimeException("format");
			}
			return LocalDate.parse(value);
		} catch (DateTimeException e) {
			errors.add(new FieldErrorItem(field, "FORMAT", "날짜는 YYYY-MM-DD 형식입니다."));
			return null;
		}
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

	/** 내려받기 파일명: 표시용 원본 파일명. 비었거나 형식이 다르면 기본 이름. */
	static String downloadFilename(String original, String reportMonth) {
		String name = UploadRules.displayFilename(original);
		return name != null ? name : "advisory-" + reportMonth + ".xlsx";
	}

}
