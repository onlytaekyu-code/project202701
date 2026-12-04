package com.security.web.layout;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.security.common.code.RoleCode;

/** 관리 > 요청 목록 메뉴(D-061)와 대상 메뉴(D-063). */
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

	@Test
	void targetMenusAreShownToViewersAndAuditors() {
		List<NavItem> targetGroup = List.of(NavItem.values()).stream()
				.filter(NavItem::shown)
				.filter(item -> "자산".equals(item.group()))
				.toList();
		assertThat(targetGroup).containsExactly(NavItem.SYSTEMS, NavItem.INVENTORY);
		assertThat(NavItem.SYSTEMS.path()).isEqualTo("/vuln/systems");
		assertThat(NavItem.INVENTORY.path()).isEqualTo("/vuln/inventory");
		for (NavItem item : targetGroup) {
			assertThat(item.available()).isTrue();
			assertThat(item.visibleTo(Set.of(RoleCode.VIEWER))).isTrue();
			assertThat(item.visibleTo(Set.of(RoleCode.AUDITOR))).isTrue();
		}
	}

}
