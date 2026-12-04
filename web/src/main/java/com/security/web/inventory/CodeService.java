package com.security.web.inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.vuln.CodeGroup;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.inventory.CodeMapper;
import com.security.persistence.inventory.InventoryRows.CodeRow;
import com.security.web.inventory.InventoryModels.CodeCommand;
import com.security.web.inventory.InventoryModels.CodeDetail;
import com.security.web.inventory.InventoryModels.CodeView;
import com.security.web.security.ActorContext;

/**
 * 공통코드 관리(sub01 SCR-17 공통코드 탭, DEV-03-03, D-063-12): 제품 분류와 자산 유형.
 * <ul>
 * <li>조회는 조회자·감사자(화면 선택 목록), 등록·수정·사용 여부 변경은 관리자.</li>
 * <li>코드 값은 등록 후 바꾸지 않고 라벨·순서만 고친다. 삭제는 없다.</li>
 * <li>비활성: 예약 코드(제품 분류 OS, 자산 유형 LOGICAL)는 불가(409). 사용 중이면 건수를 알리고 확인을 받는다(409 CONFIRMATION_REQUIRED).
 * 기존 데이터는 그대로 두고 신규 선택 목록에서만 뺀다.</li>
 * <li>변경마다 code_history와 감사를 같은 트랜잭션에 남긴다.</li>
 * </ul>
 */
@Service
public class CodeService {

	private final CodeMapper codeMapper;
	private final UploadBatchMapper uploadBatchMapper;
	private final InventorySupport support;

	public CodeService(CodeMapper codeMapper, UploadBatchMapper uploadBatchMapper, InventorySupport support) {
		this.codeMapper = codeMapper;
		this.uploadBatchMapper = uploadBatchMapper;
		this.support = support;
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public List<CodeView> codes(String groupRaw) {
		return codeMapper.selectCodes(requireGroup(groupRaw).name()).stream().map(CodeService::toView).toList();
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public CodeDetail detail(String groupRaw, String code) {
		CodeGroup group = requireGroup(groupRaw);
		CodeRow row = codeMapper.selectCodes(group.name()).stream().filter(r -> r.code.equals(code)).findFirst()
				.orElseThrow(() -> InventorySupport.notFound("code"));
		return new CodeDetail(toView(row),
				InventorySupport.history(codeMapper.selectHistory(group.name(), code, InventorySupport.HISTORY_LIMIT)));
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public CodeView create(String groupRaw, CodeCommand command, ActorContext actor) {
		CodeGroup group = requireGroup(groupRaw);
		String code = command.code() == null ? null : command.code().strip();
		String label = CodeRules.label(command.label());
		InventorySupport.requireNoErrors(CodeRules.errors(code, true, label, command.sortOrder()), "code rejected");
		uploadBatchMapper.lockTransaction("code:" + group.name() + ":" + code);
		if (codeMapper.selectCodeForUpdate(group.name(), code) != null) {
			throw InventorySupport.duplicate("code", "같은 코드가 이미 있습니다(사용 중지 포함).");
		}
		codeMapper.insertCode(group.name(), code, label, command.sortOrder(), actor.userId());
		codeMapper.insertHistory(group.name(), code, "CREATE", null,
				support.json(snapshot(label, command.sortOrder(), true)), actor.userId());
		support.audit(actor, AuditAction.CODE_CREATE, AuditObjectType.COMMON_CODE, group.name() + ":" + code,
				AuditDetail.builder().put("group", group.name()).put("code", code).build());
		return find(group, code);
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public CodeView update(String groupRaw, String code, CodeCommand command, ActorContext actor) {
		CodeGroup group = requireGroup(groupRaw);
		String label = CodeRules.label(command.label());
		InventorySupport.requireNoErrors(CodeRules.errors(code, false, label, command.sortOrder()), "code rejected");
		CodeRow current = requireCode(group, code);
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		InventorySupport.requireUpdated(codeMapper.updateCode(group.name(), code, command.expectedRowVersion(), label,
				command.sortOrder(), actor.userId()), "code update lost");
		codeMapper.insertHistory(group.name(), code, "UPDATE",
				support.json(snapshot(current.label, current.sortOrder, current.active)),
				support.json(snapshot(label, command.sortOrder(), current.active)), actor.userId());
		support.audit(actor, AuditAction.CODE_UPDATE, AuditObjectType.COMMON_CODE, group.name() + ":" + code,
				AuditDetail.builder().put("group", group.name()).put("code", code).build());
		return find(group, code);
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public CodeView changeStatus(String groupRaw, String code, CodeCommand command, ActorContext actor) {
		CodeGroup group = requireGroup(groupRaw);
		if (command.active() == null) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "code status missing",
					List.of(new FieldErrorItem("active", "REQUIRED", "사용 여부를 고르세요.")));
		}
		boolean active = command.active();
		CodeRow current = requireCode(group, code);
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (active == current.active) {
			throw InventorySupport.stateConflict("active", "UNCHANGED", "이미 그 상태입니다.");
		}
		if (!active && current.reserved) {
			throw InventorySupport.stateConflict("active", "RESERVED", "업무 규칙이 쓰는 예약 코드는 사용 중지할 수 없습니다.");
		}
		long usage = codeMapper.countUsage(group.name(), code);
		if (!active && usage > 0 && !command.confirmInUse()) {
			throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "code in use",
					List.of(new FieldErrorItem("active", "IN_USE", "이 코드를 쓰는 항목이 " + usage
							+ "건 있습니다. 사용 중지해도 기존 항목은 그대로이며 새로 고르는 목록에서만 빠집니다.")));
		}
		InventorySupport.requireUpdated(codeMapper.updateCodeStatus(group.name(), code, command.expectedRowVersion(),
				active, actor.userId()), "code status lost");
		Map<String, Object> after = snapshot(current.label, current.sortOrder, active);
		after.put("usageCount", usage);
		codeMapper.insertHistory(group.name(), code, "STATUS",
				support.json(snapshot(current.label, current.sortOrder, current.active)), support.json(after),
				actor.userId());
		support.audit(actor, AuditAction.CODE_STATUS_CHANGE, AuditObjectType.COMMON_CODE, group.name() + ":" + code,
				AuditDetail.builder().put("group", group.name()).put("code", code).put("active", active)
						.put("usageCount", usage).build());
		return find(group, code);
	}

	private CodeRow requireCode(CodeGroup group, String code) {
		CodeRow row = code == null ? null : codeMapper.selectCodeForUpdate(group.name(), code);
		if (row == null) {
			throw InventorySupport.notFound("code");
		}
		return row;
	}

	private CodeView find(CodeGroup group, String code) {
		return codeMapper.selectCodes(group.name()).stream().filter(r -> r.code.equals(code)).findFirst()
				.map(CodeService::toView).orElseThrow(() -> InventorySupport.notFound("code"));
	}

	private static CodeGroup requireGroup(String raw) {
		CodeGroup group = CodeRules.group(raw);
		if (group == null) {
			throw InventorySupport.notFound("code group");
		}
		return group;
	}

	private static Map<String, Object> snapshot(String label, Integer sortOrder, boolean active) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("label", label);
		map.put("sortOrder", sortOrder);
		map.put("active", active);
		return map;
	}

	static CodeView toView(CodeRow row) {
		return new CodeView(row.code, row.label, row.active, row.sortOrder, row.reserved, row.rowVersion,
				row.updatedAt, row.updatedByLogin, row.usageCount);
	}

}
