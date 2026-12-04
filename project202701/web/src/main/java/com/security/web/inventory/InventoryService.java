package com.security.web.inventory;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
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
import com.security.common.code.vuln.AssetStatus;
import com.security.common.code.vuln.CodeGroup;
import com.security.common.code.vuln.InventorySource;
import com.security.common.code.vuln.SoftwareMappingStatus;
import com.security.common.code.vuln.SoftwareStatus;
import com.security.common.code.vuln.VersionStatus;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.inventory.CodeMapper;
import com.security.persistence.inventory.InventoryMapper;
import com.security.persistence.inventory.InventoryRows.AssetRow;
import com.security.persistence.inventory.InventoryRows.CodeRow;
import com.security.persistence.inventory.InventoryRows.HostnameRow;
import com.security.persistence.inventory.InventoryRows.SoftwareRow;
import com.security.persistence.inventory.InventoryRows.SystemRow;
import com.security.persistence.inventory.InventoryWrites.AssetWrite;
import com.security.persistence.inventory.InventoryWrites.SoftwareWrite;
import com.security.persistence.product.ProductRows.ProductRow;
import com.security.persistence.sql.LikePatterns;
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
import com.security.web.inventory.SoftwareRules.SoftwareInput;
import com.security.web.product.ProductModels.MatchView;
import com.security.web.product.ProductNames;
import com.security.web.product.ProductService;
import com.security.web.security.ActorContext;
import com.security.web.support.PageRules;
import com.security.web.support.SortRules;
import com.security.web.support.SortRules.Sort;

/**
 * 자산·설치 제품 관리와 수동 입력(sub01 SCR-08, DEV-03-02, TC-07·TC-08, D-063-3·5·7~11).
 * <ul>
 * <li>권한: 조회는 조회자·감사자, 등록·수정·상태 변경·이동은 작업자 이상, 자산 삭제는 관리자.</li>
 * <li>자산: 같은 시스템 안에서 호스트명 고유(409), 다른 시스템의 같은 호스트명은 경고. 폐기한 시스템에는 등록·이관 불가.</li>
 * <li>설치 제품: 공통 입력(SoftwareInput, {@link #saveManual})으로 등록·수정한다. 표준 제품을 고르지 않으면 원문 이름으로 찾아
 * 하나만 맞으면 연결하고, 없으면 미매핑, 여럿이면 확인 필요로 둔다(D-063-9). 한 자산 안에서 설치 구분 키가 겹치면 409.</li>
 * <li>설치 제품은 삭제하지 않고 상태로만 관리한다. 논리 자산의 설치 제품은 같은 시스템의 실제 자산으로 옮긴다(D-063-8).</li>
 * <li>변경마다 자산·설치 제품 이력과 감사를 같은 트랜잭션에 남긴다. 값의 출처는 MANUAL로 기록한다(DEV-04/07이 XLSX/COLLECTOR).</li>
 * </ul>
 */
@Service
public class InventoryService {

	static final Set<String> ASSET_SORT_KEYS = Set.of("assetCode", "hostname", "assetType", "softwareCount",
			"lastVerifiedOn", "updatedAt");
	static final Set<String> ATTENTION_FILTERS = Set.of("UNMAPPED", "VERSION_UNKNOWN", "VERIFIED_UNKNOWN");
	static final Set<String> ASSET_STATUSES = OrganizationService.names(AssetStatus.values());
	/** 한 자산의 설치 제품 상한(상세 조회·화면 표시 범위). */
	static final int MAX_SOFTWARE_PER_ASSET = 1000;
	static final int HOSTNAME_WARNING_LIMIT = 5;
	static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	static final String OS_CATEGORY = "OS";

	private final InventoryMapper inventoryMapper;
	private final CodeMapper codeMapper;
	private final OrganizationService organizationService;
	private final ProductService productService;
	private final UploadBatchMapper uploadBatchMapper;
	private final InventorySupport support;

	public InventoryService(InventoryMapper inventoryMapper, CodeMapper codeMapper,
			OrganizationService organizationService, ProductService productService,
			UploadBatchMapper uploadBatchMapper, InventorySupport support) {
		this.inventoryMapper = inventoryMapper;
		this.codeMapper = codeMapper;
		this.organizationService = organizationService;
		this.productService = productService;
		this.uploadBatchMapper = uploadBatchMapper;
		this.support = support;
	}

	// ------------------------------------------------------------------ 조회

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public PageResponse<AssetView> searchAssets(UUID companyId, UUID teamId, UUID systemId, String q, String product,
			String assetType, String status, String attention, String sort, Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String text = PageRules.text(q, "q", errors);
		String productText = PageRules.text(product, "product", errors);
		String type = PageRules.oneOf(assetType, codeSet(CodeGroup.ASSET_TYPE, false, null), "assetType", errors);
		String state = PageRules.oneOf(status, ASSET_STATUSES, "status", errors);
		String check = PageRules.oneOf(attention, ATTENTION_FILTERS, "attention", errors);
		Sort order = SortRules.parse(sort, ASSET_SORT_KEYS, "updatedAt", errors);
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		InventorySupport.requireNoErrors(errors, "asset query rejected");
		String textPattern = text == null ? null : LikePatterns.contains(text);
		String productPattern = productText == null ? null : LikePatterns.contains(productText);
		long total = inventoryMapper.countAssets(companyId, teamId, systemId, textPattern, productPattern, type, state,
				check);
		List<AssetView> items = inventoryMapper.selectAssets(companyId, teamId, systemId, textPattern, productPattern,
				type, state, check, order.key(), order.desc(), pageSize, (long) pageNo * pageSize).stream()
				.map(InventoryService::toView).toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public AssetDetail assetDetail(UUID id) {
		AssetRow row = inventoryMapper.selectAsset(id);
		if (row == null) {
			throw InventorySupport.notFound("asset");
		}
		List<SoftwareView> software = inventoryMapper.selectSoftwareByAsset(id).stream()
				.map(InventoryService::toView).toList();
		return new AssetDetail(toView(row), software,
				InventorySupport.history(inventoryMapper.selectAssetHistory(id, InventorySupport.HISTORY_LIMIT)));
	}

	@PreAuthorize("hasAnyRole('VIEWER','AUDITOR')")
	@Transactional(readOnly = true)
	public SoftwareDetail softwareDetail(UUID id) {
		SoftwareRow row = inventoryMapper.selectSoftware(id);
		if (row == null) {
			throw InventorySupport.notFound("software");
		}
		return new SoftwareDetail(toView(row),
				InventorySupport.history(inventoryMapper.selectSoftwareHistory(id, InventorySupport.HISTORY_LIMIT)));
	}

	// ------------------------------------------------------------------ 자산

	/** 자산 등록. os가 있으면 분류 OS 설치 제품으로 함께 등록한다(D-063-7). */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<AssetView> createAsset(AssetCommand command, ActorContext actor) {
		AssetInput input = AssetRules.clean(command.input());
		List<FieldErrorItem> errors = new ArrayList<>(
				AssetRules.errors(input, codeSet(CodeGroup.ASSET_TYPE, true, null)));
		SoftwareInput os = command.os() == null ? null : osInput(command.os());
		if (os != null) {
			// OS 입력 오류는 화면의 OS 칸에 보이도록 필드 이름 앞에 "os."를 붙인다.
			for (FieldErrorItem error : SoftwareRules.errors(SoftwareRules.clean(os),
					codeSet(CodeGroup.PRODUCT_CATEGORY, true, null), today())) {
				errors.add(new FieldErrorItem("os." + error.field(), error.code(), error.message()));
			}
		}
		InventorySupport.requireNoErrors(errors, "asset rejected");
		SystemRow system = organizationService.requireSystemForAssets(input.systemId());
		String hostnameNorm = ProductNames.normalize(input.hostname());
		if (inventoryMapper.selectAssetByHostname(system.id, hostnameNorm, null) != null) {
			throw InventorySupport.duplicate("hostname", "이 시스템에 같은 호스트명(식별명)의 자산이 이미 있습니다.");
		}
		UUID id = inventoryMapper.insertAsset(toWrite(input, hostnameNorm), actor.userId());
		AssetRow created = inventoryMapper.selectAsset(id);
		inventoryMapper.insertAssetHistory(id, "CREATE", null, support.json(assetSnapshot(created)), null,
				actor.userId());
		support.audit(actor, AuditAction.ASSET_CREATE, AuditObjectType.ASSET, id, AuditDetail.builder()
				.put("assetCode", created.assetCode)
				.put("systemId", system.id)
				.build());
		List<String> warnings = new ArrayList<>(hostnameWarnings(system.id, hostnameNorm));
		if (os != null) {
			warnings.addAll(insertSoftware(created, os, actor).warnings());
		}
		return new Saved<>(toView(inventoryMapper.selectAsset(id)), warnings);
	}

	/** 자산 수정. 시스템이 바뀌면 이관(MOVE)으로 기록하며 ID·자산 코드는 그대로다. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<AssetView> updateAsset(UUID id, AssetCommand command, ActorContext actor) {
		AssetInput input = AssetRules.clean(command.input());
		AssetRow current = inventoryMapper.selectAssetForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("asset");
		}
		List<FieldErrorItem> errors = AssetRules.errors(input, codeSet(CodeGroup.ASSET_TYPE, true, current.assetType));
		String reason = OrganizationRules.strip(command.reason());
		OrganizationRules.text(errors, "reason", reason, OrganizationRules.MAX_REASON);
		InventorySupport.requireNoErrors(errors, "asset rejected");
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		boolean moved = !current.systemId.equals(input.systemId());
		if (moved) {
			organizationService.requireSystemForAssets(input.systemId());
		}
		if (AssetRules.LOGICAL.equals(input.assetType()) && !AssetRules.LOGICAL.equals(current.assetType)
				&& inventoryMapper.countSoftwareOfAsset(id) > 0) {
			throw InventorySupport.stateConflict("assetType", "LOGICAL_WITH_SOFTWARE",
					"설치 제품이 있는 실제 자산을 임시 논리 자산으로 바꿀 수 없습니다.");
		}
		String hostnameNorm = ProductNames.normalize(input.hostname());
		if (inventoryMapper.selectAssetByHostname(input.systemId(), hostnameNorm, id) != null) {
			throw InventorySupport.duplicate("hostname", "이 시스템에 같은 호스트명(식별명)의 자산이 이미 있습니다.");
		}
		AssetRow before = inventoryMapper.selectAsset(id);
		InventorySupport.requireUpdated(inventoryMapper.updateAsset(id, command.expectedRowVersion(),
				toWrite(input, hostnameNorm), actor.userId()), "asset update lost");
		AssetRow after = inventoryMapper.selectAsset(id);
		inventoryMapper.insertAssetHistory(id, moved ? "MOVE" : "UPDATE", support.json(assetSnapshot(before)),
				support.json(assetSnapshot(after)), reason, actor.userId());
		AuditDetail.Builder detail = AuditDetail.builder().put("assetCode", after.assetCode);
		if (moved) {
			detail.put("fromSystemId", current.systemId).put("toSystemId", input.systemId());
		}
		support.audit(actor, AuditAction.ASSET_UPDATE, AuditObjectType.ASSET, id, detail.build());
		return new Saved<>(toView(after), hostnameWarnings(input.systemId(), hostnameNorm));
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public AssetView changeAssetStatus(UUID id, StatusCommand command, ActorContext actor) {
		String reason = OrganizationRules.strip(command.reason());
		InventorySupport.requireNoErrors(AssetRules.statusErrors(command.status(), reason), "asset status rejected");
		AssetRow current = inventoryMapper.selectAssetForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("asset");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (command.status().equals(current.status)) {
			throw InventorySupport.stateConflict("status", "UNCHANGED", "이미 그 상태입니다.");
		}
		InventorySupport.requireUpdated(inventoryMapper.updateAssetStatus(id, command.expectedRowVersion(),
				command.status(), reason, actor.userId()), "asset status lost");
		inventoryMapper.insertAssetHistory(id, "STATUS", support.json(Map.of("status", current.status)),
				support.json(Map.of("status", command.status())), reason, actor.userId());
		support.audit(actor, AuditAction.ASSET_STATUS_CHANGE, AuditObjectType.ASSET, id,
				AuditDetail.builder().put("status", command.status()).build());
		return toView(inventoryMapper.selectAsset(id));
	}

	/**
	 * 자산 삭제(관리자). 설치 제품이 없으면 상태와 관계없이 삭제한다. 설치 제품이 있으면 자산이 폐기(RETIRED)일 때만
	 * 설치 제품과 함께 삭제하고, 아니면 409로 먼저 폐기하라고 안내한다(D-066). 설치 제품마다 DELETE 이력과
	 * 자산 DELETE 이력을 같은 트랜잭션에서 남긴다(이력 테이블은 FK가 없어 삭제 후에도 남는다, V014).
	 */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public void deleteAsset(UUID id, Integer expectedRowVersion, ActorContext actor) {
		AssetRow current = inventoryMapper.selectAssetForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("asset");
		}
		InventorySupport.requireRowVersion(expectedRowVersion, current.rowVersion);
		// 설치 제품 등록·수정과 겹치지 않게 같은 잠금을 잡는다(등록은 사용 중 자산만 받으므로 폐기 확인 후에는 늘지 않는다).
		uploadBatchMapper.lockTransaction("asset-software:" + id);
		List<SoftwareRow> software = inventoryMapper.selectSoftwareByAsset(id);
		if (!software.isEmpty() && !AssetStatus.RETIRED.name().equals(current.status)) {
			throw InventorySupport.stateConflict("id", "HAS_CHILDREN", "설치 제품이 " + software.size()
					+ "건 있는 자산입니다. 자산 상태를 먼저 폐기로 바꾼 뒤 삭제하세요(설치 제품도 함께 삭제되고 이력은 남습니다).");
		}
		AssetRow before = inventoryMapper.selectAsset(id);
		for (SoftwareRow row : software) {
			inventoryMapper.insertSoftwareHistory(row.id, "DELETE", support.json(softwareSnapshot(row)), null,
					"자산 삭제", InventorySource.MANUAL.name(), actor.userId());
		}
		if (!software.isEmpty()) {
			InventorySupport.requireUpdated(inventoryMapper.deleteSoftwareOfAsset(id) == software.size() ? 1 : 0,
					"asset software delete lost");
		}
		InventorySupport.requireUpdated(inventoryMapper.deleteAsset(id, expectedRowVersion), "asset delete lost");
		Map<String, Object> snapshot = assetSnapshot(before);
		snapshot.put("deletedSoftwareCount", software.size());
		inventoryMapper.insertAssetHistory(id, "DELETE", support.json(snapshot), null, null, actor.userId());
		support.audit(actor, AuditAction.ASSET_DELETE, AuditObjectType.ASSET, id, AuditDetail.builder()
				.put("assetCode", before.assetCode)
				.put("deletedSoftwareCount", software.size())
				.build());
	}

	// ------------------------------------------------------------------ 설치 제품

	/**
	 * 설치 제품 수동 입력(공통 입력, POST /api/v1/inventory/manual). softwareId가 없으면 등록, 있으면 수정한다.
	 * 수동으로 고친 값은 출처 MANUAL로 남고, 이후 파일·수집 반영(DEV-04/07)은 이 값을 덮어쓰지 않고 비교로 보인다.
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public Saved<SoftwareView> saveManual(ManualCommand command, ActorContext actor) {
		if (command.input() == null) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED,
					"software input missing", List.of(new FieldErrorItem("productRaw", "REQUIRED", "설치 제품 정보를 입력해 주세요.")));
		}
		if (command.softwareId() == null) {
			if (command.assetId() == null) {
				throw new BusinessException(ErrorCode.VALIDATION_FAILED, "asset missing",
						List.of(new FieldErrorItem("assetId", "REQUIRED", "자산을 고르세요.")));
			}
			AssetRow asset = requireActiveAsset(command.assetId());
			Inserted inserted = insertSoftware(asset, command.input(), actor);
			return new Saved<>(toView(inventoryMapper.selectSoftware(inserted.id())), inserted.warnings());
		}
		return updateSoftware(command, actor);
	}

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public SoftwareView changeSoftwareStatus(UUID id, SoftwareStatusCommand command, ActorContext actor) {
		boolean checkEnabled = command.checkEnabled() == null || command.checkEnabled();
		String excludeReason = checkEnabled ? null : OrganizationRules.strip(command.excludeReason());
		String evidence = OrganizationRules.strip(command.evidence());
		String reason = OrganizationRules.strip(command.reason());
		List<FieldErrorItem> errors = new ArrayList<>();
		SoftwareRules.statusErrors(errors, OrganizationRules.strip(command.status()), checkEnabled, excludeReason,
				evidence);
		OrganizationRules.text(errors, "reason", reason, OrganizationRules.MAX_REASON);
		InventorySupport.requireNoErrors(errors, "software status rejected");
		SoftwareRow current = inventoryMapper.selectSoftwareForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("software");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		String status = command.status().strip();
		if (status.equals(current.status) && checkEnabled == current.checkEnabled
				&& same(excludeReason, current.excludeReason) && same(evidence, current.evidence)) {
			throw InventorySupport.stateConflict("status", "UNCHANGED", "바뀐 내용이 없습니다.");
		}
		InventorySupport.requireUpdated(inventoryMapper.updateSoftwareStatus(id, command.expectedRowVersion(), status,
				checkEnabled, excludeReason, evidence, actor.userId()), "software status lost");
		inventoryMapper.insertSoftwareHistory(id, "STATUS",
				support.json(statusSnapshot(current.status, current.checkEnabled, current.excludeReason,
						current.evidence)),
				support.json(statusSnapshot(status, checkEnabled, excludeReason, evidence)), reason,
				InventorySource.MANUAL.name(), actor.userId());
		support.audit(actor, AuditAction.SOFTWARE_STATUS_CHANGE, AuditObjectType.ASSET_SOFTWARE, id,
				AuditDetail.builder().put("status", status).put("checkEnabled", checkEnabled).build());
		return toView(inventoryMapper.selectSoftware(id));
	}

	/** 논리 자산의 설치 제품을 같은 시스템의 실제 자산으로 옮긴다(D-063-8). ID는 그대로이며 이동을 이력에 남긴다. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public SoftwareView moveSoftware(UUID id, MoveCommand command, ActorContext actor) {
		String reason = OrganizationRules.strip(command.reason());
		List<FieldErrorItem> errors = new ArrayList<>();
		if (command.targetAssetId() == null) {
			errors.add(new FieldErrorItem("targetAssetId", "REQUIRED", "옮길 자산을 고르세요."));
		}
		OrganizationRules.text(errors, "reason", reason, OrganizationRules.MAX_REASON);
		InventorySupport.requireNoErrors(errors, "software move rejected");
		SoftwareRow current = inventoryMapper.selectSoftwareForUpdate(id);
		if (current == null) {
			throw InventorySupport.notFound("software");
		}
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		AssetRow source = inventoryMapper.selectAsset(current.assetId);
		if (!AssetRules.LOGICAL.equals(source.assetType)) {
			throw InventorySupport.stateConflict("id", "NOT_LOGICAL", "임시 논리 자산의 설치 제품만 옮길 수 있습니다.");
		}
		AssetRow target = requireActiveAsset(command.targetAssetId());
		if (!target.systemId.equals(source.systemId) || AssetRules.LOGICAL.equals(target.assetType)) {
			throw InventorySupport.stateConflict("targetAssetId", "TARGET_NOT_ALLOWED",
					"같은 시스템의 실제 자산(임시 논리 자산 제외)으로만 옮길 수 있습니다.");
		}
		uploadBatchMapper.lockTransaction("asset-software:" + target.id);
		if (inventoryMapper.selectSoftwareByInstanceKey(target.id, current.instanceKey, id) != null) {
			throw InventorySupport.duplicate("targetAssetId", "옮길 자산에 같은 설치(제품·설치 경로·패키지)가 이미 있습니다.");
		}
		requireSoftwareCapacity(target.id);
		InventorySupport.requireUpdated(
				inventoryMapper.moveSoftware(id, command.expectedRowVersion(), target.id, actor.userId()),
				"software move lost");
		inventoryMapper.insertSoftwareHistory(id, "MOVE",
				support.json(Map.of("assetId", source.id, "assetCode", source.assetCode)),
				support.json(Map.of("assetId", target.id, "assetCode", target.assetCode)), reason,
				InventorySource.MANUAL.name(), actor.userId());
		support.audit(actor, AuditAction.SOFTWARE_MOVE, AuditObjectType.ASSET_SOFTWARE, id, AuditDetail.builder()
				.put("fromAssetId", source.id)
				.put("toAssetId", target.id)
				.build());
		return toView(inventoryMapper.selectSoftware(id));
	}

	// ------------------------------------------------------------------ 내부: 설치 제품 저장

	/** 등록한 설치 제품 ID와 경고(자동 연결·확인 필요·비교 불가). */
	record Inserted(UUID id, List<String> warnings) {
	}

	private Inserted insertSoftware(AssetRow asset, SoftwareInput raw, ActorContext actor) {
		SoftwareInput input = SoftwareRules.clean(raw);
		InventorySupport.requireNoErrors(
				SoftwareRules.errors(input, codeSet(CodeGroup.PRODUCT_CATEGORY, true, null), today()),
				"software rejected");
		Mapping mapping = resolveMapping(input, null);
		String instanceKey = SoftwareRules.instanceKey(mapping.productId(), input.vendorRaw(), input.productRaw(),
				input.installPath(), input.packageName());
		uploadBatchMapper.lockTransaction("asset-software:" + asset.id);
		if (inventoryMapper.selectSoftwareByInstanceKey(asset.id, instanceKey, null) != null) {
			throw duplicateInstance();
		}
		requireSoftwareCapacity(asset.id);
		SoftwareWrite write = toWrite(asset.id, input, mapping, instanceKey);
		UUID id = inventoryMapper.insertSoftware(write, actor.userId());
		inventoryMapper.insertSoftwareHistory(id, "CREATE", null, support.json(softwareSnapshot(write)), null,
				InventorySource.MANUAL.name(), actor.userId());
		support.audit(actor, AuditAction.SOFTWARE_CREATE, AuditObjectType.ASSET_SOFTWARE, id, AuditDetail.builder()
				.put("assetId", asset.id)
				.put("mappingStatus", mapping.status())
				.put("source", InventorySource.MANUAL.name())
				.build());
		return new Inserted(id, mapping.warnings(write.versionRaw()));
	}

	private Saved<SoftwareView> updateSoftware(ManualCommand command, ActorContext actor) {
		SoftwareRow current = inventoryMapper.selectSoftwareForUpdate(command.softwareId());
		if (current == null) {
			throw InventorySupport.notFound("software");
		}
		SoftwareInput input = SoftwareRules.clean(command.input());
		List<FieldErrorItem> errors = SoftwareRules.errors(input,
				codeSet(CodeGroup.PRODUCT_CATEGORY, true, current.categoryCode), today());
		String reason = OrganizationRules.strip(command.reason());
		OrganizationRules.text(errors, "reason", reason, OrganizationRules.MAX_REASON);
		InventorySupport.requireNoErrors(errors, "software rejected");
		InventorySupport.requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (command.assetId() != null && !command.assetId().equals(current.assetId)) {
			throw InventorySupport.stateConflict("assetId", "ASSET_CHANGED", "자산은 수정에서 바꿀 수 없습니다. 이동 기능을 쓰세요.");
		}
		Mapping mapping = resolveMapping(input, current.productId);
		String instanceKey = SoftwareRules.instanceKey(mapping.productId(), input.vendorRaw(), input.productRaw(),
				input.installPath(), input.packageName());
		uploadBatchMapper.lockTransaction("asset-software:" + current.assetId);
		if (inventoryMapper.selectSoftwareByInstanceKey(current.assetId, instanceKey, current.id) != null) {
			throw duplicateInstance();
		}
		SoftwareRow beforeRow = inventoryMapper.selectSoftware(current.id);
		SoftwareWrite write = toWrite(current.assetId, input, mapping, instanceKey);
		InventorySupport.requireUpdated(
				inventoryMapper.updateSoftware(current.id, command.expectedRowVersion(), write, actor.userId()),
				"software update lost");
		inventoryMapper.insertSoftwareHistory(current.id, "UPDATE", support.json(softwareSnapshot(beforeRow)),
				support.json(softwareSnapshot(write)), reason, InventorySource.MANUAL.name(), actor.userId());
		support.audit(actor, AuditAction.SOFTWARE_UPDATE, AuditObjectType.ASSET_SOFTWARE, current.id,
				AuditDetail.builder()
						.put("mappingStatus", mapping.status())
						.put("source", InventorySource.MANUAL.name())
						.build());
		return new Saved<>(toView(inventoryMapper.selectSoftware(current.id)), mapping.warnings(write.versionRaw()));
	}

	/**
	 * 표준 제품 연결 결과.
	 *
	 * @param autoLabel 원문 이름으로 자동 연결한 표준 제품 이름(경고 문구용)
	 * @param scheme    연결한 표준 제품의 버전 비교 방식
	 */
	record Mapping(UUID productId, String status, String autoLabel, String scheme) {

		List<String> warnings(String versionRaw) {
			List<String> warnings = new ArrayList<>();
			if (autoLabel != null) {
				warnings.add("원문 이름과 맞는 표준 제품 '" + autoLabel + "'에 연결했습니다.");
			}
			if (SoftwareMappingStatus.AMBIGUOUS.name().equals(status)) {
				warnings.add("원문 이름이 여러 표준 제품에 맞아 연결하지 않았습니다(확인 필요). 표준 제품을 골라 주세요.");
			} else if (SoftwareMappingStatus.UNMAPPED.name().equals(status)) {
				warnings.add("맞는 표준 제품이 없어 미매핑으로 저장했습니다. 점검에서는 확인 필요로 판별합니다. 필요하면 제품 등록 요청을 남기세요.");
			}
			if (SoftwareRules.versionMismatch(scheme, versionRaw)) {
				warnings.add("버전이 표준 제품의 버전 비교 방식(숫자 점)과 맞지 않습니다. 점검에서는 비교 불가(확인 필요)로 판별합니다.");
			}
			return warnings;
		}
	}

	/**
	 * 표준 제품 연결(D-063-9). 고른 제품은 사용 중이어야 한다(수정 때 이미 연결된 제품은 사용 중지여도 유지 가능).
	 * 고르지 않으면 원문 이름으로 사용 중 표준 제품을 찾아 하나면 연결, 없으면 미매핑, 여럿이면 확인 필요.
	 */
	private Mapping resolveMapping(SoftwareInput input, UUID currentProductId) {
		if (input.productId() != null) {
			ProductRow product = productService.productsByIds(List.of(input.productId())).get(input.productId());
			if (product == null || (!"ACTIVE".equals(product.status) && !input.productId().equals(currentProductId))) {
				throw new BusinessException(ErrorCode.VALIDATION_FAILED, "product not active",
						List.of(new FieldErrorItem("productId", "INACTIVE", "사용 중인 표준 제품을 고르세요.")));
			}
			return new Mapping(product.id, SoftwareMappingStatus.LINKED.name(), null, product.versionScheme);
		}
		List<MatchView> active = productService.matches(input.vendorRaw(), input.productRaw()).stream()
				.filter(m -> "ACTIVE".equals(m.status()))
				.toList();
		if (active.size() == 1) {
			MatchView match = active.get(0);
			ProductRow product = productService.productsByIds(List.of(match.id())).get(match.id());
			return new Mapping(match.id(), SoftwareMappingStatus.LINKED.name(),
					match.vendorName() + " " + match.productName(), product == null ? null : product.versionScheme);
		}
		return new Mapping(null, active.isEmpty() ? SoftwareMappingStatus.UNMAPPED.name()
				: SoftwareMappingStatus.AMBIGUOUS.name(), null, null);
	}

	private static SoftwareWrite toWrite(UUID assetId, SoftwareInput input, Mapping mapping, String instanceKey) {
		boolean unknown = input.versionUnknown();
		return new SoftwareWrite(assetId, mapping.productId(), mapping.status(), input.vendorRaw(), input.productRaw(),
				input.categoryCode(), unknown ? null : input.versionRaw(),
				unknown ? VersionStatus.UNKNOWN.name() : VersionStatus.KNOWN.name(), input.edition(), input.build(),
				input.patch(), input.architecture(), input.packageName(), input.installPath(),
				SoftwareRules.portsText(input.ports()), input.cpe(), input.purl(), instanceKey, input.status(),
				Boolean.TRUE.equals(input.checkEnabled()), input.excludeReason(), input.evidence(),
				input.verifiedUnknown() ? null : SoftwareRules.verifiedDate(input.verifiedOn()),
				input.verifiedUnknown(), InventorySource.MANUAL.name(), input.note());
	}

	/** 자산 OS 입력: 분류를 OS로 고정하고 사용·점검 포함으로 둔다(D-063-7). */
	private static SoftwareInput osInput(SoftwareInput os) {
		return new SoftwareInput(os.productId(), os.vendorRaw(), os.productRaw(), OS_CATEGORY, os.versionRaw(),
				os.versionUnknown(), os.edition(), os.build(), os.patch(), os.architecture(), null, null, null, null,
				null, SoftwareStatus.IN_USE.name(), Boolean.TRUE, null, null, os.verifiedOn(), os.verifiedUnknown(),
				os.note());
	}

	// ------------------------------------------------------------------ 내부: 공통

	private AssetRow requireActiveAsset(UUID assetId) {
		AssetRow asset = inventoryMapper.selectAssetForUpdate(assetId);
		if (asset == null) {
			throw InventorySupport.notFound("asset");
		}
		if (!AssetStatus.ACTIVE.name().equals(asset.status)) {
			throw InventorySupport.stateConflict("assetId", "ASSET_RETIRED", "폐기한 자산에는 설치 제품을 등록할 수 없습니다.");
		}
		return asset;
	}

	private void requireSoftwareCapacity(UUID assetId) {
		if (inventoryMapper.countSoftwareOfAsset(assetId) >= MAX_SOFTWARE_PER_ASSET) {
			throw InventorySupport.stateConflict("assetId", "TOO_MANY_SOFTWARE",
					"한 자산의 설치 제품은 " + MAX_SOFTWARE_PER_ASSET + "건까지 등록할 수 있습니다.");
		}
	}

	private List<String> hostnameWarnings(UUID systemId, String hostnameNorm) {
		List<HostnameRow> others = inventoryMapper.selectHostnameElsewhere(systemId, hostnameNorm,
				HOSTNAME_WARNING_LIMIT);
		if (others.isEmpty()) {
			return List.of();
		}
		List<String> labels = others.stream().map(o -> o.assetCode + "(" + o.systemCode + " " + o.systemName + ")")
				.toList();
		return List.of("다른 시스템에 같은 호스트명의 자산이 있습니다: " + String.join(", ", labels)
				+ ". 같은 서버면 한 시스템에만 두는지 확인하세요.");
	}

	/**
	 * 공통코드 값 집합.
	 *
	 * @param activeOnly 사용 중만
	 * @param keep       사용 중지여도 허용할 현재 값(수정 때 기존 값 유지)
	 */
	private Set<String> codeSet(CodeGroup group, boolean activeOnly, String keep) {
		Set<String> codes = new HashSet<>();
		for (CodeRow row : codeMapper.selectCodes(group.name())) {
			if (!activeOnly || row.active || row.code.equals(keep)) {
				codes.add(row.code);
			}
		}
		return codes;
	}

	private static LocalDate today() {
		return LocalDate.now(ZONE);
	}

	private static BusinessException duplicateInstance() {
		return InventorySupport.duplicate("installPath",
				"이 자산에 같은 제품의 같은 설치(설치 경로·패키지명)가 이미 있습니다. 여러 설치면 설치 경로나 패키지명으로 구분해 주세요.");
	}

	private static boolean same(String a, String b) {
		return a == null ? b == null : a.equals(b);
	}

	private static AssetWrite toWrite(AssetInput input, String hostnameNorm) {
		return new AssetWrite(input.systemId(), input.hostname(), hostnameNorm, input.assetType(), input.role(),
				String.join(",", AssetRules.normalizeIps(input.ipAddresses())), input.note());
	}

	private static Map<String, Object> assetSnapshot(AssetRow row) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("assetCode", row.assetCode);
		map.put("systemId", row.systemId);
		map.put("systemCode", row.systemCode);
		map.put("hostname", row.hostname);
		map.put("assetType", row.assetType);
		map.put("role", row.role);
		map.put("ipAddresses", splitText(row.ipText));
		map.put("status", row.status);
		map.put("note", row.note);
		return map;
	}

	private static Map<String, Object> statusSnapshot(String status, boolean checkEnabled, String excludeReason,
			String evidence) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("status", status);
		map.put("checkEnabled", checkEnabled);
		map.put("excludeReason", excludeReason);
		map.put("evidence", evidence);
		return map;
	}

	private static Map<String, Object> softwareSnapshot(SoftwareWrite w) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("productId", w.productId());
		map.put("mappingStatus", w.mappingStatus());
		map.put("vendorRaw", w.vendorRaw());
		map.put("productRaw", w.productRaw());
		map.put("categoryCode", w.categoryCode());
		map.put("versionRaw", w.versionRaw());
		map.put("versionStatus", w.versionStatus());
		map.put("edition", w.edition());
		map.put("build", w.build());
		map.put("patch", w.patch());
		map.put("architecture", w.architecture());
		map.put("packageName", w.packageName());
		map.put("installPath", w.installPath());
		map.put("ports", w.portsText());
		map.put("cpe", w.cpe());
		map.put("purl", w.purl());
		map.put("status", w.status());
		map.put("checkEnabled", w.checkEnabled());
		map.put("excludeReason", w.excludeReason());
		map.put("evidence", w.evidence());
		map.put("verifiedOn", w.verifiedOn() == null ? null : w.verifiedOn().toString());
		map.put("verifiedUnknown", w.verifiedUnknown());
		map.put("source", w.effectiveSource());
		map.put("note", w.note());
		return map;
	}

	private static Map<String, Object> softwareSnapshot(SoftwareRow r) {
		return softwareSnapshot(new SoftwareWrite(r.assetId, r.productId, r.mappingStatus, r.vendorRaw, r.productRaw,
				r.categoryCode, r.versionRaw, r.versionStatus, r.edition, r.build, r.patch, r.architecture,
				r.packageName, r.installPath, r.portsText, r.cpe, r.purl, r.instanceKey, r.status, r.checkEnabled,
				r.excludeReason, r.evidence, r.verifiedOn, r.verifiedUnknown, r.effectiveSource, r.note));
	}

	static List<String> splitText(String text) {
		if (text == null || text.isEmpty()) {
			return List.of();
		}
		return Arrays.asList(text.split(","));
	}

	static List<Integer> splitPorts(String text) {
		return splitText(text).stream().map(Integer::valueOf).toList();
	}

	static AssetView toView(AssetRow row) {
		return new AssetView(row.id, row.systemId, row.systemCode, row.systemName, row.systemStatus, row.teamId,
				row.teamName, row.companyId, row.companyName, row.assetCode, row.hostname, row.assetType,
				row.assetTypeLabel, row.role, splitText(row.ipText), row.status, row.statusReason, row.note,
				row.rowVersion, row.updatedAt, row.updatedByLogin, row.softwareCount, row.osLabel, row.lastVerifiedOn,
				row.attentionCount);
	}

	static SoftwareView toView(SoftwareRow row) {
		String productLabel = row.productId == null ? null : row.productVendorName + " " + row.productName;
		return new SoftwareView(row.id, row.assetId, row.assetCode, row.productId, productLabel, row.productStatus,
				row.productScheme, row.mappingStatus, row.vendorRaw, row.productRaw, row.categoryCode,
				row.categoryLabel, row.versionRaw, row.versionStatus,
				SoftwareRules.versionMismatch(row.productScheme, row.versionRaw), row.edition, row.build, row.patch,
				row.architecture, row.packageName, row.installPath, splitPorts(row.portsText), row.cpe, row.purl,
				row.status, row.checkEnabled, row.excludeReason, row.evidence, row.verifiedOn, row.verifiedUnknown,
				row.effectiveSource, row.note, row.rowVersion, row.updatedAt, row.updatedByLogin);
	}

}
