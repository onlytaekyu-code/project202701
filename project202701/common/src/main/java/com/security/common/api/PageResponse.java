package com.security.common.api;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 목록 조회 공통 응답(설계서 v1.4 §4.3: items, total, page, size, asOf).
 * <p>
 * total은 현재 필터 조건의 전체 건수이고 asOf는 조회 기준 시각(DB 시각)이다.
 * 집계(facets)가 필요한 화면은 해당 기능의 응답 DTO에서 별도로 정의한다.
 *
 * @param items 현재 페이지 항목
 * @param total 필터 조건 전체 건수
 * @param page  0부터 시작하는 페이지 번호
 * @param size  요청한 페이지 크기
 * @param asOf  조회 기준 시각
 */
public record PageResponse<T>(List<T> items, long total, int page, int size, OffsetDateTime asOf) {

	public PageResponse {
		items = List.copyOf(Objects.requireNonNull(items, "items"));
		Objects.requireNonNull(asOf, "asOf");
		if (total < 0 || page < 0 || size < 1) {
			throw new IllegalArgumentException("invalid page: total=" + total + ", page=" + page + ", size=" + size);
		}
	}

}
