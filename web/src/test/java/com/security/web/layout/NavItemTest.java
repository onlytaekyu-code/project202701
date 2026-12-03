package com.security.web.layout;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.security.common.code.RoleCode;

/** 관리 > 요청 목록 메뉴(D-056): 관리자에게만 보이고 관리 묶음의 첫 항목이다. */
class NavItemTest {

	@Test
	void requestsMenuIsShownOnlyToAdmins() {
		assertThat(NavItem.REQUESTS.shown()).isTrue();
		assertThat(NavItem.REQUESTS.available()).isTrue();
		assertThat(NavItem.REQUESTS.path()).isEqualTo("/vuln/requests");
		assertThat(NavItem.REQUESTS.group()).isEqualTo("관리");
		assertThat(NavItem.REQUESTS.visibleTo(EnumSet.of(RoleCode.ADMIN, RoleCode.OPERATOR, RoleCode.VIEWER))).isTrue();
		assertThat(NavItem.REQUESTS.visibleTo(EnumSet.of(RoleCode.OPERATOR, RoleCode.VIEWER))).isFalse();
		assertThat(NavItem.REQUESTS.visibleTo(Set.of(RoleCode.VIEWER))).isFalse();
	}

	@Test
	void requestsMenuComesFirstInAdminGroup() {
		List<NavItem> adminGroup = List.of(NavItem.values()).stream()
				.filter(NavItem::shown)
				.filter(item -> "관리".equals(item.group()))
				.toList();
		assertThat(adminGroup).containsExactly(NavItem.REQUESTS, NavItem.VULN_SETTINGS, NavItem.SETTINGS);
	}

}
