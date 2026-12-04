package com.security.web.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 취약점 설정 화면(sub01 SCR-17 일부, DEV-02-04, D-052-7·8·9). 관리자만.
 * 탭: 표준 제품 / 제품 별칭 / 헤더 매핑 / 추출 규칙 버전(읽기 전용) / 공통코드(DEV-03-03, D-063-12).
 */
@Controller
public class VulnSettingsPageController {

	@GetMapping("/vuln/settings")
	@PreAuthorize("hasRole('ADMIN')")
	public String settings(Model model) {
		model.addAttribute("pageTitle", "취약점 설정");
		return "vuln/settings/settings";
	}

}
