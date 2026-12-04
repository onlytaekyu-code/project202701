package com.security.web.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 관리자 요청 목록(DEV-02, 2026-12-03 사용자 지시). 관리자만.
 * 탭: 검토 요청(공지 판 승인·반려) / 등록 요청(표준 제품 등록 요청 처리). 관리자 승인은 이 화면에서 한다.
 */
@Controller
public class AdminRequestPageController {

	@GetMapping("/vuln/requests")
	@PreAuthorize("hasRole('ADMIN')")
	public String requests(Model model) {
		model.addAttribute("pageTitle", "요청 목록");
		return "vuln/requests/requests";
	}

}
