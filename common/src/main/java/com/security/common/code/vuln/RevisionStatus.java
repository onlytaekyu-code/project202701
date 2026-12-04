package com.security.common.code.vuln;

/**
 * 공지 판 상태(sub01 §4.4 추출: DRAFT→REVIEW_REQUIRED→APPROVED, DEFERRED/SUPERSEDED, D-047-7).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: advisory_revision.status
 */
public enum RevisionStatus {
	DRAFT,
	REVIEW_REQUIRED,
	APPROVED,
	DEFERRED,
	SUPERSEDED;

	/** 진행 중인 판(공지마다 하나, V008 uq_advisory_revision_open). */
	public boolean open() {
		return this == DRAFT || this == REVIEW_REQUIRED || this == DEFERRED;
	}
}
