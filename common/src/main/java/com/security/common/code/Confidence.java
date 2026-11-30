package com.security.common.code;

/**
 * 관측 신뢰도.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: os_observations.confidence, observations.confidence, exposure_evidence.confidence
 */
public enum Confidence {

	CONFIRMED,
	INFERRED;
}
