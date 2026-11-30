package com.security.common.code;

/**
 * 사용자 역할(설계서 v1.4 §1).
 * <p>
 * 상수 이름이 DB 저장 값이다(D-012, text + CHECK). 값을 바꾸면 새 migration으로 CHECK를 함께 바꾼다.
 * <p>
 * 대상 컬럼: roles.code, user_roles.role_code
 */
public enum RoleCode {

	VIEWER,
	OPERATOR,
	ADMIN,
	AUDITOR;
}
