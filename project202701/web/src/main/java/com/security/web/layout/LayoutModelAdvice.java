package com.security.web.layout;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.security.common.code.RoleCode;
import com.security.web.controller.HomeController;
import com.security.web.error.AppErrorController;
import com.security.web.layout.LayoutModel.NavGroup;
import com.security.web.layout.LayoutModel.NavLink;
import com.security.web.security.AppUserPrincipal;
import com.security.web.support.RequestPaths;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 화면 컨트롤러(JSP)에 공통 레이아웃 값(layout)을 넣는다. JSON API 컨트롤러에는 적용하지 않는다.
 * <p>
 * 메뉴는 역할 포함 관계(D-023)를 반영한 역할로 거른다. 메뉴 표시 여부는 접근 제어가 아니다.
 */
@ControllerAdvice(basePackageClasses = { HomeController.class, AppErrorController.class })
@EnableConfigurationProperties(AppDisplayProperties.class)
public class LayoutModelAdvice {

	private static final Map<RoleCode, String> ROLE_LABELS = Map.of(
			RoleCode.VIEWER, "조회자",
			RoleCode.OPERATOR, "작업자",
			RoleCode.ADMIN, "관리자",
			RoleCode.AUDITOR, "감사자");

	private static final String ROLE_PREFIX = "ROLE_";

	private final AppDisplayProperties display;
	private final RoleHierarchy roleHierarchy;

	public LayoutModelAdvice(AppDisplayProperties display, RoleHierarchy roleHierarchy) {
		this.display = display;
		this.roleHierarchy = roleHierarchy;
	}

	@ModelAttribute("layout")
	public LayoutModel layout(HttpServletRequest request) {
		String modeCode = (display.dataMode() == null) ? "UNSET" : display.dataMode().name();
		String modeLabel = (display.dataMode() == null) ? "모드 미설정" : display.dataMode().name() + " 데이터";
		String environment = display.environment().label();

		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof AppUserPrincipal principal)) {
			return new LayoutModel(environment, modeCode, modeLabel, null, null, null, List.of());
		}
		Set<RoleCode> reachable = reachableRoles(authentication);
		String roleLabels = principal.getRoles().stream()
				.map(ROLE_LABELS::get)
				.filter(Objects::nonNull)
				.collect(Collectors.joining(", "));
		return new LayoutModel(environment, modeCode, modeLabel, principal.getDisplayName(), principal.getLoginId(),
				roleLabels.isEmpty() ? "역할 없음" : roleLabels, buildMenu(reachable, RequestPaths.applicationPath(request)));
	}

	private Set<RoleCode> reachableRoles(Authentication authentication) {
		Set<RoleCode> roles = EnumSet.noneOf(RoleCode.class);
		for (GrantedAuthority authority : roleHierarchy.getReachableGrantedAuthorities(authentication.getAuthorities())) {
			String name = authority.getAuthority();
			if (name != null && name.startsWith(ROLE_PREFIX)) {
				try {
					roles.add(RoleCode.valueOf(name.substring(ROLE_PREFIX.length())));
				} catch (IllegalArgumentException ignored) {
					// 정의되지 않은 권한은 메뉴 계산에서 제외한다.
				}
			}
		}
		return roles;
	}

	/**
	 * 같은 묶음 이름이 연속된 항목을 하나의 묶음으로 만든다(NavItem 선언 순서 유지).
	 * 보류 계획의 항목(D-033)은 넣지 않는다.
	 */
	private static List<NavGroup> buildMenu(Set<RoleCode> reachable, String currentPath) {
		List<NavGroup> groups = new ArrayList<>();
		String groupLabel = null;
		List<NavLink> links = new ArrayList<>();
		for (NavItem item : NavItem.values()) {
			if (!item.shown() || !item.visibleTo(reachable)) {
				continue;
			}
			if (!links.isEmpty() && (item.group() == null || !item.group().equals(groupLabel))) {
				groups.add(new NavGroup(groupLabel, links));
				links = new ArrayList<>();
			}
			groupLabel = item.group();
			links.add(new NavLink(item.label(), item.path(), item.available(), isActive(item.path(), currentPath)));
		}
		if (!links.isEmpty()) {
			groups.add(new NavGroup(groupLabel, links));
		}
		return groups;
	}

	private static boolean isActive(String itemPath, String currentPath) {
		return currentPath != null && (currentPath.equals(itemPath) || currentPath.startsWith(itemPath + "/"));
	}

}
