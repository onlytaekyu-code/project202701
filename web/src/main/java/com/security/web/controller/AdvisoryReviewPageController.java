package com.security.web.controller;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.security.common.code.RoleCode;
import com.security.web.security.ActorContext;

/**
 * 공지 추출 검토 화면(sub01 SCR-04, DEV-02-01·02·03). 작업자 이상(D-047-8).
 * 데이터는 스크립트가 /api/v1/advisory-reviews, /api/v1/advisory-revisions로 읽는다.
 * {@code canApprove}는 승인·반려 버튼 표시용이며 실제 권한은 API의 서비스 메서드 보안이 검사한다.
 */
@Controller
public class AdvisoryReviewPageController {

	private final RoleHierarchy roleHierarchy;

	public AdvisoryReviewPageController(RoleHierarchy roleHierarchy) {
		this.roleHierarchy = roleHierarchy;
	}

	@GetMapping("/vuln/advisories/review")
	@PreAuthorize("hasRole('OPERATOR')")
	public String review(Model model) {
		model.addAttribute("pageTitle", "공지 추출 검토");
		model.addAttribute("canApprove", ActorContext.currentUserHasRole(roleHierarchy, RoleCode.ADMIN));
		return "vuln/advisory/review";
	}

}
