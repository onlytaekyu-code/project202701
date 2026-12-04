package com.security.web.api.advisory;

import java.util.List;
import java.util.UUID;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.security.common.api.PageResponse;
import com.security.web.advisory.ImportMappingAdminService;
import com.security.web.advisory.ImportMappingAdminService.RulesVersionView;
import com.security.web.advisory.ImportMappingAdminService.TemplateView;
import com.security.web.advisory.ImportMappingAdminService.VersionView;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * 설정 화면 헤더 매핑·추출 규칙 버전 API(sub01 SCR-17, DEV-02-04-02, D-052-8). /api/v1/admin/** 는 관리자만(URL 인가 +
 * 서비스 메서드 보안).
 */
@RestController
@Validated
public class ImportMappingAdminApiController {

	private final ImportMappingAdminService service;

	public ImportMappingAdminApiController(ImportMappingAdminService service) {
		this.service = service;
	}

	@GetMapping("/api/v1/admin/import-mappings")
	public PageResponse<TemplateView> templates(@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return service.templates(page, size);
	}

	@GetMapping("/api/v1/admin/import-mappings/versions")
	public List<VersionView> versions(
			@RequestParam(name = "headerFingerprint", required = false) @Size(max = 64) String headerFingerprint) {
		return service.versions(headerFingerprint);
	}

	public record RenameRequest(@Size(max = 200) String templateName) {
	}

	@PostMapping("/api/v1/admin/import-mappings/{id}/name")
	public VersionView rename(@PathVariable("id") UUID id, @Valid @RequestBody RenameRequest body,
			HttpServletRequest request) {
		return service.rename(id, body.templateName(), ActorContext.from(request));
	}

	@PostMapping("/api/v1/admin/import-mappings/{id}/activate")
	public VersionView activate(@PathVariable("id") UUID id, HttpServletRequest request) {
		return service.activate(id, ActorContext.from(request));
	}

	@PostMapping("/api/v1/admin/import-mappings/{id}/deactivate")
	public VersionView deactivate(@PathVariable("id") UUID id, HttpServletRequest request) {
		return service.deactivate(id, ActorContext.from(request));
	}

	@GetMapping("/api/v1/admin/extraction-rules-versions")
	public List<RulesVersionView> rulesVersions() {
		return service.rulesVersions();
	}

}
