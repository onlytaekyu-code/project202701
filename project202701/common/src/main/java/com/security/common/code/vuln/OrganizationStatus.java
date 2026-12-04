package com.security.common.code.vuln;

/**
 * 회사·팀 사용 상태(D-063). 미사용이면 그 아래에 새 팀·시스템을 등록하거나 이관해 올 수 없다.
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: company.status, organization_team.status
 */
public enum OrganizationStatus {
	ACTIVE,
	INACTIVE;
}
