package com.security.web.layout;

import java.util.EnumSet;
import java.util.Set;

import com.security.common.code.RoleCode;

/**
 * 좌측 메뉴 항목.
 * <p>
 * 메뉴 표시는 편의 기능이며 접근 제어가 아니다. 실제 권한은 {@code SecurityConfiguration}과 각 컨트롤러가 검사한다.
 * <ul>
 * <li>{@link MenuSet#VULN}: 침해예방 취약점 관리(sub01 설계서 §2.3). 단계별로 구현된 화면만 추가한다
 * (sub01 §1.2·§2.4 빈 메뉴 금지). DEV-01-01에서 공지 업로드와 시스템 설정(D-039-2), DEV-01-03에서 업로드 이력, DEV-02-01에서 추출 검토, DEV-02(D-052)에서 취약점 목록·취약점 설정, 이어서 요청 목록(관리자 승인, D-061), DEV-03(D-063)에서 자산 > 회사·팀·시스템·자산·제품(조회자·감사자, 묶음 이름은 D-065에서 "대상"→"자산")을 추가했다.</li>
 * <li>{@link MenuSet#ON_HOLD}: 보류된 이전 계획(설계서 v1.4 §1)의 메뉴. 화면에 표시하지 않는다(D-033).
 * 항목은 보류 계획 재개 시 참고하도록 남긴다.</li>
 * </ul>
 * {@code available}이 false인 항목은 링크 없이 "준비 중"으로 표시된다. VULN 항목은 구현된 화면만 추가하므로 항상 true로 둔다.
 */
public enum NavItem {

	// 침해예방 취약점 관리(sub01): 구현된 화면만
	ADVISORY_IMPORT(MenuSet.VULN, "공지", "공지 업로드", "/vuln/advisories/import", true, RoleCode.OPERATOR),
	ADVISORY_REVIEW(MenuSet.VULN, "공지", "추출 검토", "/vuln/advisories/review", true, RoleCode.OPERATOR),
	ADVISORY_HISTORY(MenuSet.VULN, "공지", "업로드 이력", "/vuln/advisories/history", true, RoleCode.VIEWER),
	VULNERABILITIES(MenuSet.VULN, "공지", "취약점 목록", "/vuln/vulnerabilities", true, RoleCode.VIEWER),
	SYSTEMS(MenuSet.VULN, "자산", "회사·팀·시스템", "/vuln/systems", true, RoleCode.VIEWER, RoleCode.AUDITOR),
	INVENTORY(MenuSet.VULN, "자산", "자산·제품", "/vuln/inventory", true, RoleCode.VIEWER, RoleCode.AUDITOR),

	// 보류된 이전 계획(v1.4) 메뉴: 표시하지 않음(D-033). SETTINGS는 sub01 시스템 관리로 사용(D-039-2)
	DASHBOARD(MenuSet.ON_HOLD, null, "대시보드", "/dashboard", false, RoleCode.VIEWER),
	ASSETS(MenuSet.ON_HOLD, null, "자산", "/assets", true, RoleCode.VIEWER),
	INVENTORY_OS(MenuSet.ON_HOLD, "인벤토리", "OS 인벤토리", "/inventory/os", false, RoleCode.VIEWER),
	INVENTORY_SOFTWARE(MenuSet.ON_HOLD, "인벤토리", "SW 인벤토리", "/inventory/software", false, RoleCode.VIEWER),
	RECONCILIATION(MenuSet.ON_HOLD, null, "정합성", "/reconciliation", false, RoleCode.VIEWER),
	SEARCH(MenuSet.ON_HOLD, null, "통합검색", "/search", false, RoleCode.VIEWER),
	ISSUES(MenuSet.ON_HOLD, null, "이슈", "/issues", false, RoleCode.VIEWER),
	COLLECTION_JOBS(MenuSet.ON_HOLD, "수집", "수집 작업", "/collection/jobs", false, RoleCode.VIEWER),
	COLLECTION_SCHEDULES(MenuSet.ON_HOLD, "수집", "수집 일정", "/collection/schedules", false, RoleCode.ADMIN),
	RULES(MenuSet.ON_HOLD, null, "탐지규칙", "/rules", false, RoleCode.VIEWER),
	PRODUCTS(MenuSet.ON_HOLD, null, "제품", "/products", false, RoleCode.VIEWER),
	HISTORY(MenuSet.ON_HOLD, null, "이력", "/history", false, RoleCode.VIEWER),
	REPORTS(MenuSet.ON_HOLD, null, "보고서", "/reports", false, RoleCode.VIEWER),
	AUDIT(MenuSet.ON_HOLD, "관리", "감사 로그", "/admin/audit", false, RoleCode.ADMIN, RoleCode.AUDITOR),
	REQUESTS(MenuSet.VULN, "관리", "요청 목록", "/vuln/requests", true, RoleCode.ADMIN),
	VULN_SETTINGS(MenuSet.VULN, "관리", "취약점 설정", "/vuln/settings", true, RoleCode.ADMIN),
	SETTINGS(MenuSet.VULN, "관리", "시스템 설정", "/admin/settings", true, RoleCode.ADMIN);

	/** 메뉴가 속한 계획. */
	public enum MenuSet {
		/** 침해예방 취약점 관리(sub01). 표시한다. */
		VULN,
		/** 보류된 이전 계획. 표시하지 않는다. */
		ON_HOLD
	}

	private final MenuSet menuSet;
	private final String group;
	private final String label;
	private final String path;
	private final boolean available;
	private final Set<RoleCode> allowedRoles;

	NavItem(MenuSet menuSet, String group, String label, String path, boolean available, RoleCode firstRole,
			RoleCode... moreRoles) {
		this.menuSet = menuSet;
		this.group = group;
		this.label = label;
		this.path = path;
		this.available = available;
		this.allowedRoles = EnumSet.of(firstRole, moreRoles);
	}

	/** 메뉴에 표시하는 항목인지(보류 계획 항목은 false). */
	boolean shown() {
		return menuSet == MenuSet.VULN;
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
