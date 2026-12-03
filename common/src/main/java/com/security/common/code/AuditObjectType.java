package com.security.common.code;

/**
 * 감사 대상 유형. DB는 형식(^[A-Z][A-Z0-9_]{2,63}$)만 검사하고 값 목록은 이 enum으로 관리한다(D-012).
 * <p>
 * 기능을 구현할 때 필요한 값을 추가한다. 이미 기록된 값은 이름을 바꾸거나 삭제하지 않는다.
 */
public enum AuditObjectType {

	SESSION,
	USER,
	SETTING,
	ASSET,
	ENDPOINT,
	EXPOSURE,
	PRODUCT,
	PRODUCT_ALIAS,
	INSTALLATION,
	OS_OVERRIDE,
	INSTALLATION_OVERRIDE,
	RECONCILIATION,
	SCAN_JOB,
	SCHEDULE,
	DETECTION_RULE,
	RULE_VERSION,
	RULE_SET,
	SECURITY_ISSUE,
	ASSESSMENT,
	IMPORT_BATCH,
	EXPORT,
	AUDIT_LOG,
	// sub01 업로드 기록(upload_batch)
	UPLOAD_BATCH,
	// sub01 공지 판(advisory_revision)
	ADVISORY_REVISION,
	// sub01 공지(advisory), 승인 규칙 영향 제품 행(affected_product), 제품 등록 요청, 저장한 양식(import_mapping)
	ADVISORY,
	AFFECTED_PRODUCT,
	PRODUCT_REQUEST,
	IMPORT_MAPPING,
	API;
}
