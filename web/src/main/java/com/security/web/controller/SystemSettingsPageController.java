package com.security.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 시스템 설정 화면(sub01 시스템 관리, D-039-2). 관리자 전용(/admin/** URL 인가).
 * <p>
 * 지금은 파일 저장 위치만 있다. 다른 설정(세션·로그인 잠금 등)은 필요해질 때 이 화면에 추가한다.
 * 데이터는 스크립트가 /api/v1/admin/settings로 읽고 쓴다.
 */
@Controller
public class SystemSettingsPageController {

	@GetMapping("/admin/settings")
	public String settings(Model model) {
		model.addAttribute("pageTitle", "시스템 설정");
		return "admin/settings";
	}

}
