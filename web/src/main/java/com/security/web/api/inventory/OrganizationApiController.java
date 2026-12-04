package com.security.web.api.inventory;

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
import com.security.web.inventory.InventoryModels.CompanyDetail;
import com.security.web.inventory.InventoryModels.CompanyView;
import com.security.web.inventory.InventoryModels.OrganizationCommand;
import com.security.web.inventory.InventoryModels.Saved;
import com.security.web.inventory.InventoryModels.StatusCommand;
import com.security.web.inventory.InventoryModels.SystemCommand;
import com.security.web.inventory.InventoryModels.SystemDetail;
import com.security.web.inventory.InventoryModels.SystemView;
import com.security.web.inventory.InventoryModels.TeamDetail;
import com.security.web.inventory.InventoryModels.TeamView;
import com.security.web.inventory.InventoryModels.TreeView;
import com.security.web.inventory.OrganizationRules.SystemInput;
import com.security.web.inventory.OrganizationService;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 회사·팀·시스템 API(sub01 SCR-07, §6.3 "POST /companies; /teams; /systems", DEV-03-01, D-063).
 * <ul>
 * <li>조회(조회자·감사자): GET /api/v1/org/tree, /api/v1/companies/{id}, /api/v1/teams/{id}, /api/v1/systems(목록), /api/v1/systems/{id}</li>
 * <li>등록·수정·상태(작업자 이상): POST·PUT, PATCH .../status. 시스템 PUT에서 teamId가 바뀌면 이관(ID·코드 불변)</li>
 * <li>삭제(관리자): DELETE ...?expectedRowVersion=. 하위 항목이 있으면 409</li>
 * </ul>
 * 권한은 서비스 메서드 보안이 최종 확인한다. 동시 수정은 expectedRowVersion으로 막는다(409).
 */
@RestController
@Validated
public class OrganizationApiController {

	private final OrganizationService organizationService;

	public OrganizationApiController(OrganizationService organizationService) {
		this.organizationService = organizationService;
	}

	public record OrganizationRequest(UUID companyId, @Size(max = 200) String name, @Size(max = 2000) String note,
			boolean confirmSimilar, @PositiveOrZero Integer expectedRowVersion) {

		OrganizationCommand toCommand() {
			return new OrganizationCommand(companyId, name, note, confirmSimilar, expectedRowVersion);
		}
	}

	public record StatusRequest(@Size(max = 20) String status, @Size(max = 2000) String reason,
			@PositiveOrZero Integer expectedRowVersion) {

		StatusCommand toCommand() {
			return new StatusCommand(status, reason, expectedRowVersion);
		}
	}

	public record SystemRequest(UUID teamId, @Size(max = 200) String name, @Size(max = 20) String environment,
			@Size(max = 20) String criticality, @Size(max = 200) String manager, @Size(max = 2000) String note,
			@Size(max = 2000) String reason, boolean confirmSimilar, @PositiveOrZero Integer expectedRowVersion) {

		SystemCommand toCommand() {
			return new SystemCommand(new SystemInput(teamId, name, environment, criticality, manager, note), reason,
					confirmSimilar, expectedRowVersion);
		}
	}

	// ------------------------------------------------------------------ 조회

	@GetMapping("/api/v1/org/tree")
	public TreeView tree() {
		return organizationService.tree();
	}

	@GetMapping("/api/v1/companies/{id}")
	public CompanyDetail company(@PathVariable("id") UUID id) {
		return organizationService.companyDetail(id);
	}

	@GetMapping("/api/v1/teams/{id}")
	public TeamDetail team(@PathVariable("id") UUID id) {
		return organizationService.teamDetail(id);
	}

	@GetMapping("/api/v1/systems")
	public PageResponse<SystemView> systems(@RequestParam(name = "companyId", required = false) UUID companyId,
			@RequestParam(name = "teamId", required = false) UUID teamId,
			@RequestParam(name = "q", required = false) @Size(max = 200) String q,
			@RequestParam(name = "environment", required = false) @Size(max = 20) String environment,
			@RequestParam(name = "status", required = false) @Size(max = 20) String status,
			@RequestParam(name = "includeRetired", required = false) Boolean includeRetired,
			@RequestParam(name = "sort", required = false) @Size(max = 60) String sort,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return organizationService.searchSystems(companyId, teamId, q, environment, status, includeRetired, sort, page,
				size);
	}

	@GetMapping("/api/v1/systems/{id}")
	public SystemDetail system(@PathVariable("id") UUID id) {
		return organizationService.systemDetail(id);
	}

	// ------------------------------------------------------------------ 회사

	@PostMapping("/api/v1/companies")
	@ResponseStatus(HttpStatus.CREATED)
	public Saved<CompanyView> createCompany(@Valid @RequestBody OrganizationRequest body, HttpServletRequest request) {
		return organizationService.createCompany(body.toCommand(), ActorContext.from(request));
	}

	@PutMapping("/api/v1/companies/{id}")
	public Saved<CompanyView> updateCompany(@PathVariable("id") UUID id, @Valid @RequestBody OrganizationRequest body,
			HttpServletRequest request) {
		return organizationService.updateCompany(id, body.toCommand(), ActorContext.from(request));
	}

	@PatchMapping("/api/v1/companies/{id}/status")
	public CompanyView companyStatus(@PathVariable("id") UUID id, @Valid @RequestBody StatusRequest body,
			HttpServletRequest request) {
		return organizationService.changeCompanyStatus(id, body.toCommand(), ActorContext.from(request));
	}

	@DeleteMapping("/api/v1/companies/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteCompany(@PathVariable("id") UUID id,
			@RequestParam(name = "expectedRowVersion", required = false) @PositiveOrZero Integer expectedRowVersion,
			HttpServletRequest request) {
		organizationService.deleteCompany(id, expectedRowVersion, ActorContext.from(request));
	}

	// ------------------------------------------------------------------ 팀

	@PostMapping("/api/v1/teams")
	@ResponseStatus(HttpStatus.CREATED)
	public Saved<TeamView> createTeam(@Valid @RequestBody OrganizationRequest body, HttpServletRequest request) {
		return organizationService.createTeam(body.toCommand(), ActorContext.from(request));
	}

	@PutMapping("/api/v1/teams/{id}")
	public Saved<TeamView> updateTeam(@PathVariable("id") UUID id, @Valid @RequestBody OrganizationRequest body,
			HttpServletRequest request) {
		return organizationService.updateTeam(id, body.toCommand(), ActorContext.from(request));
	}

	@PatchMapping("/api/v1/teams/{id}/status")
	public TeamView teamStatus(@PathVariable("id") UUID id, @Valid @RequestBody StatusRequest body,
			HttpServletRequest request) {
		return organizationService.changeTeamStatus(id, body.toCommand(), ActorContext.from(request));
	}

	@DeleteMapping("/api/v1/teams/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteTeam(@PathVariable("id") UUID id,
			@RequestParam(name = "expectedRowVersion", required = false) @PositiveOrZero Integer expectedRowVersion,
			HttpServletRequest request) {
		organizationService.deleteTeam(id, expectedRowVersion, ActorContext.from(request));
	}

	// ------------------------------------------------------------------ 시스템

	@PostMapping("/api/v1/systems")
	@ResponseStatus(HttpStatus.CREATED)
	public Saved<SystemView> createSystem(@Valid @RequestBody SystemRequest body, HttpServletRequest request) {
		return organizationService.createSystem(body.toCommand(), ActorContext.from(request));
	}

	@PutMapping("/api/v1/systems/{id}")
	public Saved<SystemView> updateSystem(@PathVariable("id") UUID id, @Valid @RequestBody SystemRequest body,
			HttpServletRequest request) {
		return organizationService.updateSystem(id, body.toCommand(), ActorContext.from(request));
	}

	@PatchMapping("/api/v1/systems/{id}/status")
	public SystemView systemStatus(@PathVariable("id") UUID id, @Valid @RequestBody StatusRequest body,
			HttpServletRequest request) {
		return organizationService.changeSystemStatus(id, body.toCommand(), ActorContext.from(request));
	}

	@DeleteMapping("/api/v1/systems/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteSystem(@PathVariable("id") UUID id,
			@RequestParam(name = "expectedRowVersion", required = false) @PositiveOrZero Integer expectedRowVersion,
			HttpServletRequest request) {
		organizationService.deleteSystem(id, expectedRowVersion, ActorContext.from(request));
	}

}
