package com.security.common.code;

/**
 * 탐지 상태(FR-008). 비교 상태, 신선도, 검토 상태와 독립이다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: latest_os.detection_state, latest_installation.detection_state
 */
public enum DetectionState {

	CONFIRMED,
	INFERRED,
	NOT_FOUND,
	UNVERIFIABLE,
	FAILED;
}
