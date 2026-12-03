package com.security.web.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 공지 추출 검토 화면(sub01 SCR-04, DEV-02-01). 작업자 이상(D-047-8).
 * 데이터는 스크립트가 /api/v1/advisory-reviews로 읽는다. 편집·승인(DEV-02-02)은 이 화면에 단계적으로 추가한다.
 */
@Controller
public class AdvisoryReviewPageController {

	@GetMapping("/vuln/advisories/review")
	@PreAuthorize("hasRole('OPERATOR')")
	public String review(Model model) {
		model.addAttribute("pageTitle", "공지 추출 검토");
		return "vuln/advisory/review";
	}

}
