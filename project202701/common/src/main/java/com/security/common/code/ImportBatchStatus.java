package com.security.common.code;

/**
 * 엑셀 업로드 batch 상태.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: import_batches.status
 */
public enum ImportBatchStatus {

	UPLOADED,
	VALIDATED,
	VALIDATION_FAILED,
	COMMITTED,
	EXPIRED,
	CANCELLED,
	FAILED;
}
