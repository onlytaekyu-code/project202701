package com.security.common.code;

/**
 * 보정, 정합성, 변경 이벤트의 대상 유형. OS와 설치를 섞지 않는다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: override_events.subject_type, reconciliation.subject_type, reconciliation_events.subject_type, change_events.subject_type
 */
public enum SubjectType {

	OS,
	INSTALLATION;
}
