package com.security.web.layout;

import java.util.EnumSet;
import java.util.Set;

import com.security.common.code.RoleCode;

/**
 * 좌측 메뉴 항목(설계서 v1.4 §1 메뉴 구성, 화면별 경로·권한).
 * <p>
 * 메뉴 표시는 편의 기능이며 접근 제어가 아니다. 실제 권한은 {@code SecurityConfiguration}과 각 컨트롤러가 검사한다.
 * {@code available}이 false인 항목은 아직 구현되지 않은 화면이다. 링크 없이 "준비 중"으로 표시하고
 * 해당 WP를 구현할 때 true로 바꾼다(미구현 화면을 동작하는 것처럼 보이지 않게 함).
 */
public enum NavItem {

	DASHBOARD(null, "대시보드", "/dashboard", false, RoleCode.VIEWER),
	ASSETS(null, "자산", "/assets", false, RoleCode.VIEWER),
	INVENTORY_OS("인벤토리", "OS 인벤토리", "/inventory/os", false, RoleCode.VIEWER),
	INVENTORY_SOFTWARE("인벤토리", "SW 인벤토리", "/inventory/software", false, RoleCode.VIEWER),
	RECONCILIATION(null, "정합성", "/reconciliation", false, RoleCode.VIEWER),
	SEARCH(null, "통합검색", "/search", false, RoleCode.VIEWER),
	ISSUES(null, "이슈", "/issues", false, RoleCode.VIEWER),
	COLLECTION_JOBS("수집", "수집 작업", "/collection/jobs", false, RoleCode.VIEWER),
	COLLECTION_SCHEDULES("수집", "수집 일정", "/collection/schedules", false, RoleCode.ADMIN),
	RULES(null, "탐지규칙", "/rules", false, RoleCode.VIEWER),
	PRODUCTS(null, "제품", "/products", false, RoleCode.VIEWER),
	HISTORY(null, "이력", "/history", false, RoleCode.VIEWER),
	REPORTS(null, "보고서", "/reports", false, RoleCode.VIEWER),
	AUDIT("관리", "감사 로그", "/admin/audit", false, RoleCode.ADMIN, RoleCode.AUDITOR),
	SETTINGS("관리", "시스템 설정", "/admin/settings", false, RoleCode.ADMIN);

	private final String group;
	private final String label;
	private final String path;
	private final boolean available;
	private final Set<RoleCode> allowedRoles;

	NavItem(String group, String label, String path, boolean available, RoleCode firstRole, RoleCode... moreRoles) {
		this.group = group;
		this.label = label;
		this.path = path;
		this.available = available;
		this.allowedRoles = EnumSet.of(firstRole, moreRoles);
	}

	/** 메뉴 묶음 이름. 단독 항목이면 null. */
	public String group() {
		return group;
	}

	public String label() {
		return label;
	}

	public String path() {
		return path;
	}

	public boolean available() {
		return available;
	}

	/** 역할 포함 관계를 반영한 사용자 역할(reachable roles) 중 하나라도 허용 역할이면 표시한다. */
	boolean visibleTo(Set<RoleCode> reachableRoles) {
		for (RoleCode role : allowedRoles) {
			if (reachableRoles.contains(role)) {
				return true;
			}
		}
		return false;
	}

}
