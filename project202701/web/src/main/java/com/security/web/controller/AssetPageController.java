package com.security.web.controller;

import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import com.security.common.code.RoleCode;
import com.security.web.asset.AssetLabels;
import com.security.web.asset.AssetService;
import com.security.web.security.ActorContext;

/**
 * 자산 화면(UI-02 목록, UI-03 등록·상세). 화면은 골격과 코드 표시 이름만 내보내고 데이터는 스크립트가 API로 읽는다.
 * <p>
 * 권한: 목록·상세 조회는 VIEWER 이상(경로 인가), 등록 화면은 OPERATOR 이상. {@code canOperate}는 버튼 표시용이며
 * 실제 변경 권한은 API의 서비스 메서드 보안이 검사한다.
 * <p>
 * 보류(D-033): 이전 계획(v1.4)의 화면이다. 침해예방 취약점 관리(sub01)가 같은 경로({@code /api/v1/assets})를 쓰므로
 * {@code legacy-assets} 프로필에서만 등록한다(기본 실행에서는 경로가 없어 404). 코드는 보류 계획 재개 시 참고용으로 남긴다.
 * sub01 자산 API를 만든 뒤에는 이 프로필을 켜면 경로가 겹쳐 기동이 실패하므로, 재개할 때 경로를 먼저 바꾼다.
 */
@Controller
@Profile("legacy-assets")
public class AssetPageController {

	private final AssetService assetService;
	private final RoleHierarchy roleHierarchy;

	public AssetPageController(AssetService assetService, RoleHierarchy roleHierarchy) {
		this.assetService = assetService;
		this.roleHierarchy = roleHierarchy;
	}

	@GetMapping("/assets")
	public String list(Model model) {
		model.addAttribute("pageTitle", "자산");
		addCommon(model);
		return "assets/list";
	}

	@GetMapping("/assets/new")
	@PreAuthorize("hasRole('OPERATOR')")
	public String createForm(Model model) {
		model.addAttribute("pageTitle", "자산 등록");
		model.addAttribute("formMode", "create");
		addCommon(model);
		return "assets/form";
	}

	@GetMapping("/assets/{id}")
	public String detail(@PathVariable("id") UUID id, Model model) {
		if (!assetService.exists(id)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		model.addAttribute("pageTitle", "자산 상세");
		model.addAttribute("formMode", "detail");
		model.addAttribute("assetId", id.toString());
		addCommon(model);
		return "assets/form";
	}

	private void addCommon(Model model) {
		model.addAttribute("canOperate", ActorContext.currentUserHasRole(roleHierarchy, RoleCode.OPERATOR));
		model.addAttribute("codeLabels", AssetLabels.groups());
	}

}
