package com.security.common.code;

/**
 * 후보 검색 기준값. 기본 BOTH는 자동값, 관리값 중 하나라도 조건을 만족하면 후보에 포함한다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: issue_search_runs.source_mode
 */
public enum SourceMode {

	BOTH,
	AUTO,
	EFFECTIVE;
}
