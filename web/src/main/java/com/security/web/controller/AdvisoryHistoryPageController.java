package com.security.web.controller;

import java.util.UUID;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import com.security.common.code.RoleCode;
import com.security.web.security.ActorContext;

/**
 * 공지 업로드 이력 화면(sub01 SCR-06, DEV-01-03). 조회자 이상(경로 인가).
 * <p>
 * {@code canOperate}는 원본 내려받기·매핑 이동 버튼 표시용이며 실제 권한은 API의 서비스 메서드 보안이 검사한다.
 * 데이터는 스크립트가 /api/v1/advisory-imports로 읽는다.
 */
@Controller
public class AdvisoryHistoryPageController {

	private final RoleHierarchy roleHierarchy;

	public AdvisoryHistoryPageController(RoleHierarchy roleHierarchy) {
		this.roleHierarchy = roleHierarchy;
	}

	@GetMapping("/vuln/advisories/history")
	public String list(Model model) {
		model.addAttribute("pageTitle", "공지 업로드 이력");
		return "vuln/advisory/history";
	}

	@GetMapping("/vuln/advisories/history/{id}")
	public String detail(@PathVariable("id") UUID id, Model model) {
		model.addAttribute("pageTitle", "공지 업로드 상세");
		model.addAttribute("batchId", id.toString());
		model.addAttribute("canOperate", ActorContext.currentUserHasRole(roleHierarchy, RoleCode.OPERATOR));
		return "vuln/advisory/history-detail";
	}

}
