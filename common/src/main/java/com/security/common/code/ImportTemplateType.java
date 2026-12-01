package com.security.common.code;

/**
 * 엑셀 양식 유형(XLS-01~07). 읽기 전용 조회 양식(XLS-08)은 업로드 대상이 아니다.
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: import_batches.template_type
 */
public enum ImportTemplateType {

	ASSET,
	OS_OVERRIDE,
	SOFTWARE,
	RULE,
	PRODUCT,
	ISSUE,
	ASSESSMENT;
}
