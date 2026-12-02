package com.security.web.controller;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import com.security.web.advisory.AdvisoryFileStore;

/**
 * 공지 파일 업로드(sub01 SCR-02, DEV-01-01)와 필드 매핑·적재(SCR-03, DEV-01-02) 화면. 작업자 이상.
 * <p>
 * 화면은 입력 양식만 내보내고 업로드·최근 이력은 스크립트가 /api/v1/advisory-imports로 처리한다.
 */
@Controller
public class AdvisoryImportPageController {

	@GetMapping("/vuln/advisories/import")
	@PreAuthorize("hasRole('OPERATOR')")
	public String importPage(Model model) {
		model.addAttribute("pageTitle", "공지 파일 업로드");
		model.addAttribute("maxUploadMb", AdvisoryFileStore.MAX_BYTES / (1024 * 1024));
		return "vuln/advisory/import";
	}

	/** SCR-03 필드 매핑·미리보기·확정 적재. 업로드 기록이 없으면 스크립트가 404 안내를 보인다. */
	@GetMapping("/vuln/advisories/import/{id}/mapping")
	@PreAuthorize("hasRole('OPERATOR')")
	public String mappingPage(@PathVariable("id") UUID id, Model model) {
		model.addAttribute("pageTitle", "공지 필드 매핑 및 적재");
		model.addAttribute("batchId", id.toString());
		return "vuln/advisory/mapping";
	}

}
