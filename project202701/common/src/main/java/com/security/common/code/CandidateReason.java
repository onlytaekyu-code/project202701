package com.security.common.code;

/**
 * 영향 후보 사유.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: issue_candidates.reasons
 */
public enum CandidateReason {

	AUTO_MATCH,
	EFFECTIVE_MATCH,
	SOURCE_CONFLICT,
	NOT_COMPARABLE,
	BACKPORT_CHECK,
	STALE,
	UNVERIFIABLE;
}
