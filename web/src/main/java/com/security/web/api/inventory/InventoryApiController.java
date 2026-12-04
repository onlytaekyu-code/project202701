package com.security.web.api.inventory;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.security.common.api.PageResponse;
import com.security.web.inventory.AssetRules.AssetInput;
import com.security.web.inventory.InventoryModels.AssetCommand;
import com.security.web.inventory.InventoryModels.AssetDetail;
import com.security.web.inventory.InventoryModels.AssetView;
import com.security.web.inventory.InventoryModels.ManualCommand;
import com.security.web.inventory.InventoryModels.MoveCommand;
import com.security.web.inventory.InventoryModels.Saved;
import com.security.web.inventory.InventoryModels.SoftwareDetail;
import com.security.web.inventory.InventoryModels.SoftwareStatusCommand;
import com.security.web.inventory.InventoryModels.SoftwareView;
import com.security.web.inventory.InventoryModels.StatusCommand;
import com.security.web.inventory.InventoryService;
import com.security.web.inventory.SoftwareRules.SoftwareInput;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 자산·설치 제품 API(sub01 SCR-08, §6.3 "POST /assets; /inventory/manual", DEV-03-02, D-063).
 * 이전 계획의 /api/v1/assets(legacy-assets 프로필)와 겹치지 않도록 /api/v1/inventory 아래에 둔다(D-063 AI-1).
 * <ul>
 * <li>조회(조회자·감사자): GET /api/v1/inventory/assets(목록), /assets/{id}(상세·설치 제품·이력), /software/{id}</li>
 * <li>자산 등록·수정·상태(작업자 이상): POST·PUT /assets, PATCH /assets/{id}/status. 삭제(관리자): DELETE /assets/{id}</li>
 * <li>설치 제품(작업자 이상): POST /manual(등록·수정 공통 입력), PATCH /software/{id}/status, POST /software/{id}/move</li>
 * </ul>
 * 목록 길이·문자열 길이의 1차 상한은 여기서, 업무 규칙 검사는 서비스(AssetRules·SoftwareRules)에서 한다.
 */
@RestController
@Validated
public class InventoryApiController {

	private final InventoryService inventoryService;

	public InventoryApiController(InventoryService inventoryService) {
		this.inventoryService = inventoryService;
	}

	public record SoftwareRequest(UUID productId, @Size(max = 400) String vendorRaw, @Size(max = 400) String productRaw,
			@Size(max = 40) String categoryCode, @Size(max = 200) String versionRaw, boolean versionUnknown,
			@Size(max = 200) String edition, @Size(max = 200) String build, @Size(max = 200) String patch,
			@Size(max = 60) String architecture, @Size(max = 400) String packageName,
			@Size(max = 1000) String installPath, @Size(max = 32) List<Integer> ports, @Size(max = 600) String cpe,
			@Size(max = 600) String purl, @Size(max = 20) String status, Boolean checkEnabled,
			@Size(max = 2000) String excludeReason, @Size(max = 2000) String evidence,
			@Size(max = 20) String verifiedOn, boolean verifiedUnknown, @Size(max = 2000) String note) {

		SoftwareInput toInput() {
			return new SoftwareInput(productId, vendorRaw, productRaw, categoryCode, versionRaw, versionUnknown,
					edition, build, patch, architecture, packageName, installPath, ports, cpe, purl, status,
					checkEnabled, excludeReason, evidence, verifiedOn, verifiedUnknown, note);
		}
	}

	public record AssetRequest(UUID systemId, @Size(max = 400) String hostname, @Size(max = 40) String assetType,
			@Size(max = 200) String role, @Size(max = 32) List<@Size(max = 100) String> ipAddresses,
			@Size(max = 2000) String note, @Valid SoftwareRequest os, @Size(max = 2000) String reason,
			@PositiveOrZero Integer expectedRowVersion) {

		AssetCommand toCommand() {
			return new AssetCommand(new AssetInput(systemId, hostname, assetType, role, ipAddresses, note),
					os == null ? null : os.toInput(), reason, expectedRowVersion);
		}
	}

	public record ManualRequest(UUID softwareId, UUID assetId, @Valid SoftwareRequest software,
			@Size(max = 2000) String reason, @PositiveOrZero Integer expectedRowVersion) {

		ManualCommand toCommand() {
			return new ManualCommand(softwareId, assetId, software == null ? null : software.toInput(), reason,
					expectedRowVersion);
		}
	}

	public record StatusRequest(@Size(max = 20) String status, @Size(max = 2000) String reason,
			@PositiveOrZero Integer expectedRowVersion) {
	}

	public record SoftwareStatusRequest(@Size(max = 20) String status, Boolean checkEnabled,
			@Size(max = 2000) String excludeReason, @Size(max = 2000) String evidence,
			@Size(max = 2000) String reason, @PositiveOrZero Integer expectedRowVersion) {
	}

	public record MoveRequest(UUID targetAssetId, @Size(max = 2000) String reason,
			@PositiveOrZero Integer expectedRowVersion) {
	}

	// ------------------------------------------------------------------ 자산

	@GetMapping("/api/v1/inventory/assets")
	public PageResponse<AssetView> assets(@RequestParam(name = "companyId", required = false) UUID companyId,
			@RequestParam(name = "teamId", required = false) UUID teamId,
			@RequestParam(name = "systemId", required = false) UUID systemId,
			@RequestParam(name = "q", required = false) @Size(max = 200) String q,
			@RequestParam(name = "product", required = false) @Size(max = 200) String product,
			@RequestParam(name = "assetType", required = false) @Size(max = 40) String assetType,
			@RequestParam(name = "status", required = false) @Size(max = 20) String status,
			@RequestParam(name = "attention", required = false) @Size(max = 30) String attention,
			@RequestParam(name = "sort", required = false) @Size(max = 60) String sort,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return inventoryService.searchAssets(companyId, teamId, systemId, q, product, assetType, status, attention,
				sort, page, size);
	}

	@GetMapping("/api/v1/inventory/assets/{id}")
	public AssetDetail asset(@PathVariable("id") UUID id) {
		return inventoryService.assetDetail(id);
	}

	@PostMapping("/api/v1/inventory/assets")
	@ResponseStatus(HttpStatus.CREATED)
	public Saved<AssetView> createAsset(@Valid @RequestBody AssetRequest body, HttpServletRequest request) {
		return inventoryService.createAsset(body.toCommand(), ActorContext.from(request));
	}

	@PutMapping("/api/v1/inventory/assets/{id}")
	public Saved<AssetView> updateAsset(@PathVariable("id") UUID id, @Valid @RequestBody AssetRequest body,
			HttpServletRequest request) {
		// 수정에서는 OS 블록을 받지 않는다(OS는 설치 제품으로 따로 고친다).
		AssetCommand command = body.toCommand();
		return inventoryService.updateAsset(id,
				new AssetCommand(command.input(), null, command.reason(), command.expectedRowVersion()),
				ActorContext.from(request));
	}

	@PatchMapping("/api/v1/inventory/assets/{id}/status")
	public AssetView assetStatus(@PathVariable("id") UUID id, @Valid @RequestBody StatusRequest body,
			HttpServletRequest request) {
		return inventoryService.changeAssetStatus(id,
				new StatusCommand(body.status(), body.reason(), body.expectedRowVersion()), ActorContext.from(request));
	}

	@DeleteMapping("/api/v1/inventory/assets/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteAsset(@PathVariable("id") UUID id,
			@RequestParam(name = "expectedRowVersion", required = false) @PositiveOrZero Integer expectedRowVersion,
			HttpServletRequest request) {
		inventoryService.deleteAsset(id, expectedRowVersion, ActorContext.from(request));
	}

	// ------------------------------------------------------------------ 설치 제품

	@GetMapping("/api/v1/inventory/software/{id}")
	public SoftwareDetail software(@PathVariable("id") UUID id) {
		return inventoryService.softwareDetail(id);
	}

	@PostMapping("/api/v1/inventory/manual")
	public Saved<SoftwareView> manual(@Valid @RequestBody ManualRequest body, HttpServletRequest request) {
		return inventoryService.saveManual(body.toCommand(), ActorContext.from(request));
	}

	@PatchMapping("/api/v1/inventory/software/{id}/status")
	public SoftwareView softwareStatus(@PathVariable("id") UUID id, @Valid @RequestBody SoftwareStatusRequest body,
			HttpServletRequest request) {
		return inventoryService.changeSoftwareStatus(id,
				new SoftwareStatusCommand(body.status(), body.checkEnabled(), body.excludeReason(), body.evidence(),
						body.reason(), body.expectedRowVersion()),
				ActorContext.from(request));
	}

	@PostMapping("/api/v1/inventory/software/{id}/move")
	public SoftwareView moveSoftware(@PathVariable("id") UUID id, @Valid @RequestBody MoveRequest body,
			HttpServletRequest request) {
		return inventoryService.moveSoftware(id,
				new MoveCommand(body.targetAssetId(), body.reason(), body.expectedRowVersion()),
				ActorContext.from(request));
	}

}
