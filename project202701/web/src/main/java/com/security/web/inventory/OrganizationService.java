package com.security.web.inventory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.vuln.OrganizationStatus;
import com.security.common.code.vuln.SystemEnvironment;
import com.security.common.code.vuln.SystemStatus;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.inventory.InventoryRows.CompanyRow;
import com.security.persistence.inventory.InventoryRows.NameRow;
import com.security.persistence.inventory.InventoryRows.SystemRow;
import com.security.persistence.inventory.InventoryRows.TeamRow;
import com.security.persistence.inventory.InventoryWrites.SystemWrite;
import com.security.persistence.inventory.OrganizationMapper;
import com.security.persistence.sql.LikePatterns;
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
import com.security.web.inventory.InventoryModels.TreeSystem;
import com.security.web.inventory.InventoryModels.TreeView;
import com.security.web.inventory.OrganizationRules.SystemInput;
import com.security.web.security.ActorContext;
import com.security.web.support.PageRules;
import com.security.web.support.SortRules;
import com.security.web.support.SortRules.Sort;

/**
 * 회사·팀·시스템 관리(sub01 SCR-07, DEV-03-01, TC-07, D-063-2~6).
 * <ul>
 * <li>권한: 조회는 조회자·감사자, 등록·수정·상태 변경은 작업자 이상, 삭제는 관리자(D-063-5). 조직 범위 제한은 운영 적용 전 결정(D-063-6).</li>
 * <li>이름은 부모 범위 안에서 정규화 값 고유(409 DUPLICATE_RESOURCE). 공백·기호만 다른 이름은 경고만 한다.</li>
 * <li>시스템 이관(팀 변경)·이름 변경에도 ID·시스템 코드는 그대로다(TC-07). 미사용 회사·팀에는 새로 등록·이관하지 않는다.</li>
 * <li>삭제는 하위 항목이 없을 때만(D-063-3). 있으면 409 STATE_CONFLICT(HAS_CHILDREN).</li>
 * <li>변경마다 조직 이력(organization_history)과 감사를 같은 트랜잭션에 남긴다.</li>
 * </ul>
 */
@Service
public class OrganizationService {

	static final Set<String> SYSTEM_SORT_KEYS = Set.of("systemCode", "name", "environment", "status", "updatedAt");
	static final Set<String> ENVIRONMENTS = names(SystemEnvironment.values());
	static final Set<String> SYSTEM_STATUSES = names(SystemStatus.values());

	private static final String COMPANY = "COMPANY";
	private static final String TEAM = "TEAM";
	private static final String SYSTEM = "SYSTEM";

	private final OrganizationMapper organizationMapper;
	private final UploadBatchMapper uploadBatchMapper;
	private final InventorySupport support;

	public OrganizationService(OrganizationMapper organizationMapper, UploadBatchMapper uploadBatchMapper,
			InventorySupport support) {
		this.organizationMapper = organizationMapper;
		this.uploadBatchMapper = uploadBatchMapper;
		this.support = support;
	}

	// ------------------------------------------------------------------ 조회

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public TreeView tree() {
		List<CompanyView> companies = organizationMapper.selectCompanies().stream().map(OrganizationService::toView)
				.toList();
		List<TeamView> teams = organizationMapper.selectTeams().stream().map(OrganizationService::toView).toList();
		List<TreeSystem> systems = organizationMapper.selectSystemTree().stream()
				.map(s -> new TreeSystem(s.id, s.teamId, s.systemCode, s.name, s.environment, s.status))
				.toList();
		return new TreeView(companies, teams, systems);
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public CompanyDetail companyDetail(UUID id) {
		CompanyRow row = organizationMapper.selectCompany(id);
		if (row == null) {
			throw InventorySupport.notFound("company");
		}
		return new CompanyDetail(toView(row), InventorySupport
				.history(organizationMapper.selectHistory(COMPANY, id, InventorySupport.HISTORY_LIMIT)));
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public TeamDetail teamDetail(UUID id) {
		TeamRow row = organizationMapper.selectTeam(id);
		if (row == null) {
			throw InventorySupport.notFound("team");
		}
		return new TeamDetail(toView(row),
				InventorySupport.history(organizationMapper.selectHistory(TEAM, id, InventorySupport.HISTORY_LIMIT)));
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public PageResponse<SystemView> searchSystems(UUID companyId, UUID teamId, String q, String environment,
			String status, Boolean includeRetired, String sort, Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String text = PageRules.text(q, "q", errors);
		String env = PageRules.oneOf(environment, ENVIRONMENTS, "environment", errors);
		String state = PageRules.oneOf(status, SYSTEM_STATUSES, "status", errors);
		Sort order = SortRules.parse(sort, SYSTEM_SORT_KEYS, "updatedAt", errors);
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		InventorySupport.requireNoErrors(errors, "system query rejected");
		String pattern = text == null ? null : LikePatterns.contains(text);
		// 지정하지 않으면 폐기 포함(이전 동작). 화면은 트리 "미사용·폐기 포함" 체크 값을 보낸다(D-066).
		boolean retired = includeRetired == null || includeRetired;
		long total = organizationMapper.countSystems(companyId, teamId, pattern, env, state, retired);
		List<SystemView> items = organizationMapper.selectSystems(companyId, teamId, pattern, env, state, retired,
				order.key(), order.desc(), pageSize, (long) pageNo * pageSize).stream().map(OrganizationService::toView).toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public SystemDetail systemDetail(UUID id) {
		return new SystemDetail(toView(requireSystem(id)),
				InventorySupport.history(organizationMapper.selectHistory(SYSTEM, id, InventorySupport.HISTORY_LIMIT)));
	}

	// ------------------------------------------------------------------ 회사

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<CompanyView> createCompany(OrganizationCommand command, ActorContext actor) {
		String name = OrganizationRules.displayName(command.name());
		String note = OrganizationRules.strip(command.note());
		requireNameAndNote(name, note, "회사명");
		uploadBatchMapper.lockTransaction("org-company-names");
		List<NameRow> siblings = organizationMapper.selectCompanyNames();
		if (OrganizationRules.duplicated(name, siblings, null)) {
			throw InventorySupport.duplicate("name", "같은 이름의 회사가 이미 있습니다.");
		}
		requireSimilarConfirmed(name, siblings, null, command.confirmSimilar());
		UUID id = organizationMapper.insertCompany(name, OrganizationRules.normalizeName(name), note, actor.userId());
		organizationMapper.insertHistory(COMPANY, id, "CREATE", null, support.json(orgSnapshot(name, note, "ACTIVE")),
				null, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_CREATE, AuditObjectType.COMPANY, id, AuditDetail.empty());
		return new Saved<>(toView(organizationMapper.selectCompany(id)), List.of());
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<CompanyView> updateCompany(UUID id, OrganizationCommand command, ActorContext actor) {
		String name = OrganizationRules.displayName(command.name());
		String note = OrganizationRules.strip(command.note());
		requireNameAndNote(name, note, "회사명");
		uploadBatchMapper.lockTransaction("org-company-names");
		CompanyRow current = organizationMapper.selectCompanyForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("company");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		List<NameRow> siblings = organizationMapper.selectCompanyNames();
		if (OrganizationRules.duplicated(name, siblings, id)) {
			throw InventorySupport.duplicate("name", "같은 이름의 회사가 이미 있습니다.");
		}
		requireSimilarConfirmed(name, siblings, id, command.confirmSimilar());
		InventorySupport.requireUpdated(organizationMapper.updateCompany(id, command.expectedRowVersion(), name,
				OrganizationRules.normalizeName(name), note, actor.userId()), "company update lost");
		organizationMapper.insertHistory(COMPANY, id, "UPDATE",
				support.json(orgSnapshot(current.name, current.note, current.status)),
				support.json(orgSnapshot(name, note, current.status)), null, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_UPDATE, AuditObjectType.COMPANY, id, AuditDetail.empty());
		return new Saved<>(toView(organizationMapper.selectCompany(id)), List.of());
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public CompanyView changeCompanyStatus(UUID id, StatusCommand command, ActorContext actor) {
		InventorySupport.requireNoErrors(OrganizationRules.organizationStatusErrors(command.status()),
				"company status rejected");
		CompanyRow current = organizationMapper.selectCompanyForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("company");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (command.status().equals(current.status)) {
			throw InventorySupport.stateConflict("status", "UNCHANGED", "이미 그 상태입니다.");
		}
		InventorySupport.requireUpdated(organizationMapper.updateCompanyStatus(id, command.expectedRowVersion(),
				command.status(), actor.userId()), "company status lost");
		organizationMapper.insertHistory(COMPANY, id, "STATUS", support.json(Map.of("status", current.status)),
				support.json(Map.of("status", command.status())), OrganizationRules.strip(command.reason()),
				actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_STATUS_CHANGE, AuditObjectType.COMPANY, id,
				AuditDetail.builder().put("status", command.status()).build());
		return toView(organizationMapper.selectCompany(id));
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public void deleteCompany(UUID id, Integer expectedRowVersion, ActorContext actor) {
		CompanyRow current = organizationMapper.selectCompanyForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("company");
		}
		InventorySupport.requireRowVersion(expectedRowVersion, current.rowVersion);
		if (organizationMapper.countTeamsOfCompany(id) > 0) {
			throw hasChildren("팀이 있는 회사는 삭제할 수 없습니다. 팀을 먼저 정리하거나 미사용으로 바꾸세요.");
		}
		InventorySupport.requireUpdated(organizationMapper.deleteCompany(id, expectedRowVersion), "company delete lost");
		organizationMapper.insertHistory(COMPANY, id, "DELETE",
				support.json(orgSnapshot(current.name, current.note, current.status)), null, null, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_DELETE, AuditObjectType.COMPANY, id, AuditDetail.empty());
	}

	// ------------------------------------------------------------------ 팀

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<TeamView> createTeam(OrganizationCommand command, ActorContext actor) {
		String name = OrganizationRules.displayName(command.name());
		String note = OrganizationRules.strip(command.note());
		List<FieldErrorItem> errors = nameAndNoteErrors(name, note, "팀명");
		if (command.companyId() == null) {
			errors.add(new FieldErrorItem("companyId", "REQUIRED", "회사를 고르세요."));
		}
		InventorySupport.requireNoErrors(errors, "team rejected");
		CompanyRow company = organizationMapper.selectCompanyForUpdate(command.companyId());
		if (company == null) {
			throw InventorySupport.notFound("company");
		}
		if (!OrganizationStatus.ACTIVE.name().equals(company.status)) {
			throw InventorySupport.stateConflict("companyId", "PARENT_INACTIVE", "미사용 회사에는 팀을 등록할 수 없습니다.");
		}
		List<NameRow> siblings = organizationMapper.selectTeamNames(company.id);
		if (OrganizationRules.duplicated(name, siblings, null)) {
			throw InventorySupport.duplicate("name", "이 회사에 같은 이름의 팀이 이미 있습니다.");
		}
		requireSimilarConfirmed(name, siblings, null, command.confirmSimilar());
		UUID id = organizationMapper.insertTeam(company.id, name, OrganizationRules.normalizeName(name), note,
				actor.userId());
		Map<String, Object> after = orgSnapshot(name, note, "ACTIVE");
		after.put("companyId", company.id);
		organizationMapper.insertHistory(TEAM, id, "CREATE", null, support.json(after), null, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_CREATE, AuditObjectType.TEAM, id,
				AuditDetail.builder().put("companyId", company.id).build());
		return new Saved<>(toView(organizationMapper.selectTeam(id)), List.of());
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<TeamView> updateTeam(UUID id, OrganizationCommand command, ActorContext actor) {
		String name = OrganizationRules.displayName(command.name());
		String note = OrganizationRules.strip(command.note());
		requireNameAndNote(name, note, "팀명");
		TeamRow current = organizationMapper.selectTeamForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("team");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		// 같은 회사의 팀 이름 변경을 직렬화한다(유일 제약이 최종 확인).
		organizationMapper.selectCompanyForUpdate(current.companyId);
		List<NameRow> siblings = organizationMapper.selectTeamNames(current.companyId);
		if (OrganizationRules.duplicated(name, siblings, id)) {
			throw InventorySupport.duplicate("name", "이 회사에 같은 이름의 팀이 이미 있습니다.");
		}
		requireSimilarConfirmed(name, siblings, id, command.confirmSimilar());
		InventorySupport.requireUpdated(organizationMapper.updateTeam(id, command.expectedRowVersion(), name,
				OrganizationRules.normalizeName(name), note, actor.userId()), "team update lost");
		organizationMapper.insertHistory(TEAM, id, "UPDATE",
				support.json(orgSnapshot(current.name, current.note, current.status)),
				support.json(orgSnapshot(name, note, current.status)), null, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_UPDATE, AuditObjectType.TEAM, id, AuditDetail.empty());
		return new Saved<>(toView(organizationMapper.selectTeam(id)), List.of());
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public TeamView changeTeamStatus(UUID id, StatusCommand command, ActorContext actor) {
		InventorySupport.requireNoErrors(OrganizationRules.organizationStatusErrors(command.status()),
				"team status rejected");
		TeamRow current = organizationMapper.selectTeamForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("team");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (command.status().equals(current.status)) {
			throw InventorySupport.stateConflict("status", "UNCHANGED", "이미 그 상태입니다.");
		}
		InventorySupport.requireUpdated(organizationMapper.updateTeamStatus(id, command.expectedRowVersion(),
				command.status(), actor.userId()), "team status lost");
		organizationMapper.insertHistory(TEAM, id, "STATUS", support.json(Map.of("status", current.status)),
				support.json(Map.of("status", command.status())), OrganizationRules.strip(command.reason()),
				actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_STATUS_CHANGE, AuditObjectType.TEAM, id,
				AuditDetail.builder().put("status", command.status()).build());
		return toView(organizationMapper.selectTeam(id));
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public void deleteTeam(UUID id, Integer expectedRowVersion, ActorContext actor) {
		TeamRow current = organizationMapper.selectTeamForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("team");
		}
		InventorySupport.requireRowVersion(expectedRowVersion, current.rowVersion);
		if (organizationMapper.countSystemsOfTeam(id) > 0) {
			throw hasChildren("시스템이 있는 팀은 삭제할 수 없습니다. 시스템을 이관하거나 미사용으로 바꾸세요.");
		}
		InventorySupport.requireUpdated(organizationMapper.deleteTeam(id, expectedRowVersion), "team delete lost");
		Map<String, Object> before = orgSnapshot(current.name, current.note, current.status);
		before.put("companyId", current.companyId);
		organizationMapper.insertHistory(TEAM, id, "DELETE", support.json(before), null, null, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_DELETE, AuditObjectType.TEAM, id,
				AuditDetail.builder().put("companyId", current.companyId).build());
	}

	// ------------------------------------------------------------------ 시스템

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<SystemView> createSystem(SystemCommand command, ActorContext actor) {
		SystemInput input = OrganizationRules.clean(command.input());
		InventorySupport.requireNoErrors(OrganizationRules.systemErrors(input), "system rejected");
		TeamRow team = requireActiveTeam(input.teamId());
		List<NameRow> siblings = organizationMapper.selectSystemNames(team.id);
		if (OrganizationRules.duplicated(input.name(), siblings, null)) {
			throw InventorySupport.duplicate("name", "이 팀에 같은 이름의 시스템이 이미 있습니다.");
		}
		requireSimilarConfirmed(input.name(), siblings, null, command.confirmSimilar());
		UUID id = organizationMapper.insertSystem(toWrite(input), actor.userId());
		SystemRow created = organizationMapper.selectSystem(id);
		organizationMapper.insertHistory(SYSTEM, id, "CREATE", null, support.json(systemSnapshot(created)), null,
				actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_CREATE, AuditObjectType.SYSTEM, id, AuditDetail.builder()
				.put("systemCode", created.systemCode)
				.put("teamId", team.id)
				.build());
		return new Saved<>(toView(created), List.of());
	}

	/** 시스템 수정. teamId가 바뀌면 이관(MOVE)으로 기록하고 ID·코드는 그대로 둔다(TC-07). */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<SystemView> updateSystem(UUID id, SystemCommand command, ActorContext actor) {
		SystemInput input = OrganizationRules.clean(command.input());
		List<FieldErrorItem> errors = OrganizationRules.systemErrors(input);
		String reason = OrganizationRules.strip(command.reason());
		OrganizationRules.text(errors, "reason", reason, OrganizationRules.MAX_REASON);
		InventorySupport.requireNoErrors(errors, "system rejected");
		SystemRow current = organizationMapper.selectSystemForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("system");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		SystemRow before = organizationMapper.selectSystem(id);
		boolean moved = !current.teamId.equals(input.teamId());
		if (moved) {
			requireActiveTeam(input.teamId());
		} else {
			organizationMapper.selectTeamForUpdate(current.teamId);
		}
		List<NameRow> siblings = organizationMapper.selectSystemNames(input.teamId());
		if (OrganizationRules.duplicated(input.name(), siblings, id)) {
			throw InventorySupport.duplicate("name", "이 팀에 같은 이름의 시스템이 이미 있습니다.");
		}
		requireSimilarConfirmed(input.name(), siblings, id, command.confirmSimilar());
		InventorySupport.requireUpdated(
				organizationMapper.updateSystem(id, command.expectedRowVersion(), toWrite(input), actor.userId()),
				"system update lost");
		SystemRow after = organizationMapper.selectSystem(id);
		organizationMapper.insertHistory(SYSTEM, id, moved ? "MOVE" : "UPDATE", support.json(systemSnapshot(before)),
				support.json(systemSnapshot(after)), reason, actor.userId());
		AuditDetail.Builder detail = AuditDetail.builder().put("systemCode", after.systemCode);
		if (moved) {
			detail.put("fromTeamId", current.teamId).put("toTeamId", input.teamId());
		}
		support.audit(actor, moved ? AuditAction.ORGANIZATION_MOVE : AuditAction.ORGANIZATION_UPDATE,
				AuditObjectType.SYSTEM, id, detail.build());
		return new Saved<>(toView(after), List.of());
	}

	/** 운영·중지·폐기. 중지·폐기는 사유 필수, 소속 자산 상태는 바꾸지 않는다(D-063-4). */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public SystemView changeSystemStatus(UUID id, StatusCommand command, ActorContext actor) {
		String reason = OrganizationRules.strip(command.reason());
		InventorySupport.requireNoErrors(OrganizationRules.systemStatusErrors(command.status(), reason),
				"system status rejected");
		SystemRow current = organizationMapper.selectSystemForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("system");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (command.status().equals(current.status)) {
			throw InventorySupport.stateConflict("status", "UNCHANGED", "이미 그 상태입니다.");
		}
		long assets = organizationMapper.countAssetsOfSystem(id);
		long software = organizationMapper.countSoftwareOfSystem(id);
		InventorySupport.requireUpdated(organizationMapper.updateSystemStatus(id, command.expectedRowVersion(),
				command.status(), reason, actor.userId()), "system status lost");
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("status", command.status());
		after.put("assetCount", assets);
		after.put("softwareCount", software);
		organizationMapper.insertHistory(SYSTEM, id, "STATUS", support.json(Map.of("status", current.status)),
				support.json(after), reason, actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_STATUS_CHANGE, AuditObjectType.SYSTEM, id, AuditDetail.builder()
				.put("status", command.status())
				.put("assetCount", assets)
				.build());
		return toView(organizationMapper.selectSystem(id));
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public void deleteSystem(UUID id, Integer expectedRowVersion, ActorContext actor) {
		SystemRow current = organizationMapper.selectSystemForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("system");
		}
		InventorySupport.requireRowVersion(expectedRowVersion, current.rowVersion);
		if (organizationMapper.countAssetsOfSystem(id) > 0) {
			throw hasChildren("자산이 있는 시스템은 삭제할 수 없습니다. 상태를 중지·폐기로 바꾸세요.");
		}
		SystemRow before = organizationMapper.selectSystem(id);
		InventorySupport.requireUpdated(organizationMapper.deleteSystem(id, expectedRowVersion), "system delete lost");
		organizationMapper.insertHistory(SYSTEM, id, "DELETE", support.json(systemSnapshot(before)), null, null,
				actor.userId());
		support.audit(actor, AuditAction.ORGANIZATION_DELETE, AuditObjectType.SYSTEM, id,
				AuditDetail.builder().put("systemCode", before.systemCode).build());
	}

	/**
	 * 자산 등록·이관 대상 시스템 확인(InventoryService가 자기 트랜잭션 안에서 부른다). 없으면 404, 폐기면 409.
	 * 권한은 호출하는 서비스가 확인한다. 프록시를 거쳐도 대상 객체로 위임되도록 public으로 둔다.
	 */
	public SystemRow requireSystemForAssets(UUID systemId) {
		SystemRow system = organizationMapper.selectSystemForUpdate(systemId);
		if (system == null) {
			throw InventorySupport.notFound("system");
		}
		if (SystemStatus.RETIRED.name().equals(system.status)) {
			throw InventorySupport.stateConflict("systemId", "SYSTEM_RETIRED", "폐기한 시스템에는 자산을 등록하거나 옮길 수 없습니다.");
		}
		return system;
	}

	// ------------------------------------------------------------------ 내부

	private SystemRow requireSystem(UUID id) {
		SystemRow row = organizationMapper.selectSystem(id);
		if (row == null) {
			throw InventorySupport.notFound("system");
		}
		return row;
	}

	/** 사용 중인 팀(회사도 사용 중)인지 확인하고 잠근다. 새 시스템 등록·이관 대상. */
	private TeamRow requireActiveTeam(UUID teamId) {
		TeamRow team = organizationMapper.selectTeamForUpdate(teamId);
		if (team == null) {
			throw InventorySupport.notFound("team");
		}
		TeamRow full = organizationMapper.selectTeam(teamId);
		if (!OrganizationStatus.ACTIVE.name().equals(team.status)
				|| !OrganizationStatus.ACTIVE.name().equals(full.companyStatus)) {
			throw InventorySupport.stateConflict("teamId", "PARENT_INACTIVE", "미사용 회사·팀에는 시스템을 등록하거나 이관할 수 없습니다.");
		}
		return team;
	}

	private static void requireNameAndNote(String name, String note, String label) {
		InventorySupport.requireNoErrors(nameAndNoteErrors(name, note, label), "organization rejected");
	}

	private static List<FieldErrorItem> nameAndNoteErrors(String name, String note, String label) {
		List<FieldErrorItem> errors = new ArrayList<>();
		OrganizationRules.name(errors, "name", name, label);
		OrganizationRules.text(errors, "note", note, OrganizationRules.MAX_NOTE);
		return errors;
	}

	/**
	 * 기호만 다른 비슷한 이름이 있으면 확인을 받는다(409 CONFIRMATION_REQUIRED, D-065). 경고만 하고 저장하면
	 * 안내가 사라져 같은 대상이 둘로 등록되기 쉽다.
	 */
	private static void requireSimilarConfirmed(String name, List<NameRow> siblings, UUID selfId, boolean confirmed) {
		List<String> similar = OrganizationRules.similarNames(name, siblings, selfId);
		if (!similar.isEmpty() && !confirmed) {
			throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "similar organization name",
					List.of(new FieldErrorItem("name", "SIMILAR", "비슷한 이름이 있습니다: " + String.join(", ", similar)
							+ ". 같은 대상이면 기존 항목을 쓰세요.")));
		}
	}

	private static BusinessException hasChildren(String message) {
		return InventorySupport.stateConflict("id", "HAS_CHILDREN", message);
	}

	private static SystemWrite toWrite(SystemInput input) {
		return new SystemWrite(input.teamId(), input.name(), OrganizationRules.normalizeName(input.name()),
				input.environment(), input.criticality(), input.manager(), input.note());
	}

	private static Map<String, Object> orgSnapshot(String name, String note, String status) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("name", name);
		map.put("note", note);
		map.put("status", status);
		return map;
	}

	private static Map<String, Object> systemSnapshot(SystemRow row) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("systemCode", row.systemCode);
		map.put("companyId", row.companyId);
		map.put("companyName", row.companyName);
		map.put("teamId", row.teamId);
		map.put("teamName", row.teamName);
		map.put("name", row.name);
		map.put("environment", row.environment);
		map.put("status", row.status);
		map.put("criticality", row.criticality);
		map.put("manager", row.manager);
		map.put("note", row.note);
		return map;
	}

	static CompanyView toView(CompanyRow row) {
		return new CompanyView(row.id, row.name, row.status, row.note, row.rowVersion, row.updatedAt,
				row.updatedByLogin, row.teamCount);
	}

	static TeamView toView(TeamRow row) {
		return new TeamView(row.id, row.companyId, row.companyName, row.name, row.status, row.note, row.rowVersion,
				row.updatedAt, row.updatedByLogin, row.systemCount);
	}

	static SystemView toView(SystemRow row) {
		return new SystemView(row.id, row.teamId, row.teamName, row.companyId, row.companyName, row.systemCode,
				row.name, row.environment, row.status, row.criticality, row.manager, row.note, row.statusReason,
				row.rowVersion, row.createdAt, row.updatedAt, row.updatedByLogin, row.assetCount, row.softwareCount);
	}

	static Set<String> names(Enum<?>[] values) {
		Set<String> set = new HashSet<>();
		for (Enum<?> value : values) {
			set.add(value.name());
		}
		return Set.copyOf(set);
	}

}
