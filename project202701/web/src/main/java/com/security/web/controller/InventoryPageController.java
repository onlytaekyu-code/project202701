package com.security.web.controller;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.security.common.code.RoleCode;
import com.security.web.security.ActorContext;

/**
 * 대상 화면(sub01 SCR-07 회사·팀·시스템, SCR-08 자산·제품, DEV-03, D-063). 조회자·감사자(경로 인가).
 * {@code canOperate}(등록·수정·상태 변경)·{@code canAdmin}(삭제)은 버튼 표시용이며 실제 권한은 API(서비스 메서드 보안)가 검사한다.
 */
@Controller
public class InventoryPageController {

	private final RoleHierarchy roleHierarchy;

	public InventoryPageController(RoleHierarchy roleHierarchy) {
		this.roleHierarchy = roleHierarchy;
	}

	@GetMapping("/vuln/systems")
	public String systems(Model model) {
		model.addAttribute("pageTitle", "회사·팀·시스템");
		addFlags(model);
		return "vuln/inventory/systems";
	}

	@GetMapping("/vuln/inventory")
	public String inventory(Model model) {
		model.addAttribute("pageTitle", "자산·제품");
		addFlags(model);
		return "vuln/inventory/inventory";
	}

	private void addFlags(Model model) {
		model.addAttribute("canOperate", ActorContext.currentUserHasRole(roleHierarchy, RoleCode.OPERATOR));
		model.addAttribute("canAdmin", ActorContext.currentUserHasRole(roleHierarchy, RoleCode.ADMIN));
	}

}
