package com.security.web.api.inventory;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.security.web.inventory.CodeService;
import com.security.web.inventory.InventoryModels.CodeCommand;
import com.security.web.inventory.InventoryModels.CodeDetail;
import com.security.web.inventory.InventoryModels.CodeView;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 공통코드 API(sub01 SCR-17 공통코드 탭, DEV-03-03, D-063-12). group은 product-category 또는 asset-type.
 * <ul>
 * <li>선택 목록(조회자·감사자): GET /api/v1/codes/{group} (사용 중지 포함, 화면이 active로 거른다)</li>
 * <li>관리(관리자): GET /api/v1/admin/codes/{group}/{code}(이력), POST /api/v1/admin/codes/{group},
 * PUT .../{code}(라벨·순서), PATCH .../{code}/status(사용 여부)</li>
 * </ul>
 */
@RestController
@Validated
public class CodeApiController {

	private final CodeService codeService;

	public CodeApiController(CodeService codeService) {
		this.codeService = codeService;
	}

	public record CodeRequest(@Size(max = 40) String code, @Size(max = 200) String label,
			@Min(1) @Max(9999) Integer sortOrder, Boolean active, boolean confirmInUse,
			@PositiveOrZero Integer expectedRowVersion) {

		CodeCommand toCommand() {
			return new CodeCommand(code, label, sortOrder, active, confirmInUse, expectedRowVersion);
		}
	}

	@GetMapping("/api/v1/codes/{group}")
	public List<CodeView> codes(@PathVariable("group") @Size(max = 40) String group) {
		return codeService.codes(group);
	}

	@GetMapping("/api/v1/admin/codes/{group}/{code}")
	public CodeDetail detail(@PathVariable("group") @Size(max = 40) String group,
			@PathVariable("code") @Size(max = 40) String code) {
		return codeService.detail(group, code);
	}

	@PostMapping("/api/v1/admin/codes/{group}")
	@ResponseStatus(HttpStatus.CREATED)
	public CodeView create(@PathVariable("group") @Size(max = 40) String group, @Valid @RequestBody CodeRequest body,
			HttpServletRequest request) {
		return codeService.create(group, body.toCommand(), ActorContext.from(request));
	}

	@PutMapping("/api/v1/admin/codes/{group}/{code}")
	public CodeView update(@PathVariable("group") @Size(max = 40) String group,
			@PathVariable("code") @Size(max = 40) String code, @Valid @RequestBody CodeRequest body,
			HttpServletRequest request) {
		return codeService.update(group, code, body.toCommand(), ActorContext.from(request));
	}

	@PatchMapping("/api/v1/admin/codes/{group}/{code}/status")
	public CodeView status(@PathVariable("group") @Size(max = 40) String group,
			@PathVariable("code") @Size(max = 40) String code, @Valid @RequestBody CodeRequest body,
			HttpServletRequest request) {
		return codeService.changeStatus(group, code, body.toCommand(), ActorContext.from(request));
	}

}
