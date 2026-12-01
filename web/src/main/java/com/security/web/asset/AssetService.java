package com.security.web.asset;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AssetEnvironment;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.code.Criticality;
import com.security.common.code.EndpointProtocol;
import com.security.common.code.OsFamily;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.asset.AssetMapper;
import com.security.persistence.asset.AssetRow;
import com.security.persistence.asset.AssetSearchCriteria;
import com.security.persistence.asset.AssetWrite;
import com.security.persistence.asset.EndpointRow;
import com.security.persistence.asset.ExposureRow;
import com.security.persistence.asset.RequestKeyOwner;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.sql.LikePatterns;
import com.security.web.asset.AssetModels.AssetDetail;
import com.security.web.asset.AssetModels.AssetFields;
import com.security.web.asset.AssetModels.AssetQuery;
import com.security.web.asset.AssetModels.AssetSummary;
import com.security.web.asset.AssetModels.ExposureInput;
import com.security.web.asset.AssetModels.ExposureView;
import com.security.web.asset.AssetModels.SaveOutcome;
import com.security.web.security.ActorContext;

/**
 * 자산 등록·조회·수정·비활성화와 노출 근거 기록(UI-02, UI-03, WP-02-02, FR-001, FR-017).
 * <p>
 * 권한(D-023): 조회는 VIEWER 이상, 변경은 OPERATOR 이상. 서비스 메서드마다 {@code @PreAuthorize}로 검사한다.
 * <p>
 * 업무 규칙:
 * <ul>
 * <li>중복: 활성 자산 중 환경·구역·정규화 주소·포트가 같으면 409(DUPLICATE_RESOURCE). IP 하나만으로 병합하지 않는다(기획안 §5.1).</li>
 * <li>등록 요청 키: 같은 사용자의 같은 키 재요청은 처음 만든 자산을 돌려준다. 다른 사용자면 409(D-027).</li>
 * <li>수정: expectedRevision이 현재 값과 다르면 409(REVISION_CONFLICT). 변경과 감사 기록은 같은 트랜잭션이다.</li>
 * <li>접속 정보(수집 방식·포트·구역)는 같은 endpoint 행을 고치고, 변경 전후 값을 감사 로그에 남긴다(D-032-5).</li>
 * <li>진행 중 작업이 있으면 비활성화와 주소·수집 방식·포트·OS군 변경을 거부한다(409). 웹은 작업 취소 권한이 없어 취소 요청은 DEV-03에서 추가한다(D-032-7).</li>
 * <li>활성 여부는 등록 때 정하고 상세에서 바꾼다. 비활성은 사유가 필요하다. 활성 여부는 실제 연결 허가와 별개다(UI-03-F06).</li>
 * </ul>
 * 409 거부는 별도 트랜잭션으로 FAILURE 감사를 남긴다(T-34 감사 일관). 입력 형식 오류(400)는 감사에 남기지 않는다.
 */
@Service
public class AssetService {

	private static final Logger log = LoggerFactory.getLogger(AssetService.class);

	static final int EXPOSURE_HISTORY_LIMIT = 20;
	static final int SEARCH_TEXT_MAX = 100;
	static final int MAX_PAGE = 100_000;
	static final Set<Integer> PAGE_SIZES = Set.of(20, 50, 100);
	static final int DEFAULT_PAGE_SIZE = 50;
	static final int EXPOSURE_NOTE_MAX = 1000;

	/** 업무 날짜 기준 시간대(화면 표시와 같음, 기획안 v0.3 §7). */
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDate MIN_CHECKED_ON = LocalDate.of(2000, 1, 1);

	private static final String LOCK_ASSET_CREATE = "p27:asset-create:";
	private static final String LOCK_ASSET_DUPLICATE = "p27:asset-dup:";
	private static final String LOCK_EXPOSURE = "p27:exposure:";

	private final AssetMapper assetMapper;
	private final AuditService auditService;

	public AssetService(AssetMapper assetMapper, AuditService auditService) {
		this.assetMapper = assetMapper;
		this.auditService = auditService;
	}

	// ------------------------------------------------------------------ 조회

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public PageResponse<AssetSummary> search(AssetQuery query) {
		AssetSearchCriteria criteria = toCriteria(query);
		long total = assetMapper.countAssets(criteria);
		List<AssetSummary> items = total == 0 ? List.of()
				: assetMapper.selectAssets(criteria).stream().map(AssetService::toSummary).toList();
		int page = (int) (criteria.getOffset() / criteria.getLimit());
		return new PageResponse<>(items, total, page, criteria.getLimit(), assetMapper.selectNow());
	}

	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public AssetDetail get(UUID id) {
		return loadDetail(id);
	}

	/** 화면 경로(/assets/{id}) 존재 확인. */
	@PreAuthorize("hasRole('VIEWER')")
	@Transactional(readOnly = true)
	public boolean exists(UUID id) {
		return assetMapper.selectAssetDetail(id) != null;
	}

	// ------------------------------------------------------------------ 등록

	/**
	 * 등록(UI-03-A01). 활성 여부(F06)를 등록 때 정한다. 비활성으로 등록하면 사유가 필요하고 중복 확인을 하지 않는다
	 * (중복 기준은 활성 자산끼리 비교, 다시 활성화할 때 확인).
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public SaveOutcome create(AssetFields fields, boolean active, String deactivationReason, String requestKey,
			ActorContext actor) {
		List<FieldErrorItem> extraErrors = new ArrayList<>();
		String reason = active ? null : requiredReason(deactivationReason, "deactivationReason", extraErrors);
		Normalized input = normalize(fields, extraErrors);
		assetMapper.lockTransaction(LOCK_ASSET_CREATE + requestKey);
		RequestKeyOwner existing = assetMapper.selectAssetByCreateRequestKey(requestKey);
		if (existing != null) {
			if (!actor.userId().equals(existing.getOwnerId())) {
				throw reject(actor, AuditAction.ASSET_CREATE, AuditObjectType.ASSET, null, requestKey,
						ErrorCode.DUPLICATE_REQUEST, "create request key used by another user");
			}
			return new SaveOutcome(loadDetail(existing.getId()), true);
		}
		if (active) {
			lockAndCheckDuplicate(input, null, actor, AuditAction.ASSET_CREATE, requestKey);
		}

		AssetWrite asset = new AssetWrite();
		asset.setName(input.name());
		asset.setAddress(input.address());
		asset.setOsFamily(input.osFamily().name());
		asset.setEnv(input.env().name());
		asset.setOwnerName(input.ownerName());
		asset.setCriticality(input.criticality() == null ? null : input.criticality().name());
		asset.setDescription(input.description());
		asset.setActive(active);
		asset.setDeactivatedReason(reason);
		asset.setCreateRequestKey(requestKey);
		asset.setActorId(actor.userId());
		expectOne(assetMapper.insertAsset(asset), "insert asset");
		EndpointRow endpoint = insertEndpoint(asset.getId(), input, actor);

		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ASSET_CREATE, AuditObjectType.ASSET,
				AuditOutcome.SUCCESS))
				.objectId(asset.getId())
				.requestKey(requestKey)
				.detail(AuditDetail.builder()
						.put("name", input.name())
						.put("address", input.address())
						.put("osFamily", input.osFamily().name())
						.put("env", input.env().name())
						.put("active", active)
						.put("reason", reason)
						.build())
				.build());
		auditEndpointCreated(actor, asset.getId(), endpoint, requestKey);
		return new SaveOutcome(loadDetail(asset.getId()), false);
	}

	// ------------------------------------------------------------------ 수정

	/**
	 * 전체 수정(UI-03-A01). 활성 여부(F06)와 접속 정보(수집 방식·포트·구역)도 함께 고친다. 비활성이면 사유가 필요하다.
	 * 접속 정보는 같은 endpoint 행을 고치고, 변경 전후 값을 감사 로그(ENDPOINT_UPDATE)에 남긴다(D-032-5).
	 * 바뀐 값이 없으면 revision을 올리지 않고 현재 상세를 돌려준다.
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public AssetDetail update(UUID id, long expectedRevision, AssetFields fields, boolean active,
			String deactivationReason, String requestKey, ActorContext actor) {
		List<FieldErrorItem> extraErrors = new ArrayList<>();
		String reason = active ? null : requiredReason(deactivationReason, "deactivationReason", extraErrors);
		Normalized input = normalize(fields, extraErrors);

		AssetRow current = lockAsset(id);
		checkRevision(current, expectedRevision, actor, AuditAction.ASSET_UPDATE, requestKey);
		EndpointRow endpoint = assetMapper.selectEnabledEndpointForUpdate(id);

		boolean osChanged = !current.getOsFamily().equals(input.osFamily().name());
		// 수집 방식·포트·OS군 변경은 수집 접속 대상이 바뀌는 변경이다(진행 중 작업 확인 대상).
		boolean connectionChanged = endpoint == null || osChanged
				|| !endpoint.getProtocol().equals(input.protocol().name())
				|| endpoint.getPort() != input.port();
		boolean zoneChanged = endpoint != null && !Objects.equals(endpoint.getNetworkZone(), input.networkZone());
		List<String> changed = changedFields(current, input, active, reason);
		if (changed.isEmpty() && !connectionChanged && !zoneChanged) {
			return loadDetail(id);
		}
		boolean deactivating = current.isActive() && !active;
		// 진행 중 작업이 있으면 수집 대상이 바뀌는 변경(주소·수집 방식·포트·OS군)과 비활성화를 거부한다.
		// 실행 중에 주소가 바뀌면 이전 호스트의 결과가 새 주소의 자산으로 기록될 수 있다(D-032-7).
		boolean targetChanged = connectionChanged || changed.contains("address");
		if ((targetChanged || deactivating) && assetMapper.countActiveJobs(id) > 0) {
			throw reject(actor, AuditAction.ASSET_UPDATE, AuditObjectType.ASSET, id, requestKey,
					ErrorCode.STATE_CONFLICT, "active collection job exists");
		}
		boolean duplicateRelevant = active && (!current.isActive() || connectionChanged || zoneChanged
				|| changed.contains("env") || changed.contains("address"));
		if (duplicateRelevant) {
			lockAndCheckDuplicate(input, id, actor, AuditAction.ASSET_UPDATE, requestKey);
		}

		// OS군이 바뀌면: endpoint 잠시 비활성(같은 트랜잭션) -> 자산 갱신(OS군이 FK로 endpoint에 전파) -> endpoint 수정·활성.
		// 활성 endpoint의 OS군·프로토콜 호환 제약(ck_asset_endpoints_protocol_compat)이 문장마다 검사되기 때문이다.
		if (endpoint != null && osChanged) {
			expectOne(assetMapper.suspendEndpointForOsChange(endpoint.getId()), "suspend endpoint");
		}
		AssetWrite asset = toWrite(id, input, active, reason, expectedRevision, actor);
		if (assetMapper.updateAsset(asset) != 1) {
			// 행을 잠근 뒤 revision을 확인했으므로 도달하지 않는다. 도달하면 동시성 처리 오류다.
			throw new IllegalStateException("asset update affected no rows after revision check");
		}
		EndpointRow createdEndpoint = null;
		if (endpoint == null) {
			createdEndpoint = insertEndpoint(id, input, actor);
		} else if (connectionChanged || zoneChanged) {
			EndpointRow change = new EndpointRow();
			change.setId(endpoint.getId());
			change.setProtocol(input.protocol().name());
			change.setPort(input.port());
			change.setNetworkZone(input.networkZone());
			change.setActorId(actor.userId());
			expectOne(assetMapper.updateEndpoint(change), "update endpoint");
		}

		AuditDetail.Builder detail = AuditDetail.builder()
				.put("changedFields", String.join(",", changed))
				.put("revisionBefore", current.getRevision())
				.put("revisionAfter", current.getRevision() + 1);
		if (changed.contains("address")) {
			// 주소 변경 이력(FR-001)
			detail.put("addressBefore", current.getAddress()).put("address", input.address());
		}
		if (osChanged) {
			detail.put("osFamilyBefore", current.getOsFamily()).put("osFamily", input.osFamily().name());
		}
		if (!current.isActive() && active) {
			detail.put("reactivated", true);
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ASSET_UPDATE, AuditObjectType.ASSET,
				AuditOutcome.SUCCESS))
				.objectId(id)
				.requestKey(requestKey)
				.detail(detail.build())
				.build());
		if (deactivating) {
			auditDeactivated(actor, id, reason, requestKey);
		}
		if (createdEndpoint != null) {
			auditEndpointCreated(actor, id, createdEndpoint, requestKey);
		} else if (connectionChanged || zoneChanged) {
			// 접속 정보 변경 이력: 같은 행을 고치므로 변경 전후 값을 감사 로그에 남긴다.
			auditService.record(actor.audit(AuditEntry.builder(AuditAction.ENDPOINT_UPDATE, AuditObjectType.ENDPOINT,
					AuditOutcome.SUCCESS))
					.objectId(endpoint.getId())
					.requestKey(requestKey)
					.detail(AuditDetail.builder()
							.put("assetId", id)
							.put("protocolBefore", endpoint.getProtocol())
							.put("protocol", input.protocol().name())
							.put("portBefore", endpoint.getPort())
							.put("port", input.port())
							.put("networkZoneBefore", endpoint.getNetworkZone())
							.put("networkZone", input.networkZone())
							.put("revisionBefore", endpoint.getRevision())
							.put("revisionAfter", endpoint.getRevision() + 1)
							.build())
					.build());
		}
		return loadDetail(id);
	}

	// ------------------------------------------------------------------ 비활성화

	/** 비활성화(UI-02-A06, UI-03-A05). 이력과 관측은 그대로 둔다. */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public AssetDetail deactivate(UUID id, long expectedRevision, String reason, String requestKey, ActorContext actor) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String normalizedReason = requiredReason(reason, "reason", errors);
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "deactivation reason", errors);
		}
		AssetRow current = lockAsset(id);
		checkRevision(current, expectedRevision, actor, AuditAction.ASSET_DEACTIVATE, requestKey);
		if (!current.isActive()) {
			throw reject(actor, AuditAction.ASSET_DEACTIVATE, AuditObjectType.ASSET, id, requestKey,
					ErrorCode.STATE_CONFLICT, "asset already inactive");
		}
		if (assetMapper.countActiveJobs(id) > 0) {
			throw reject(actor, AuditAction.ASSET_DEACTIVATE, AuditObjectType.ASSET, id, requestKey,
					ErrorCode.STATE_CONFLICT, "active collection job exists");
		}
		AssetWrite asset = new AssetWrite();
		asset.setId(id);
		asset.setName(current.getName());
		asset.setAddress(current.getAddress());
		asset.setOsFamily(current.getOsFamily());
		asset.setEnv(current.getEnv());
		asset.setOwnerName(current.getOwnerName());
		asset.setCriticality(current.getCriticality());
		asset.setDescription(current.getDescription());
		asset.setActive(false);
		asset.setDeactivatedReason(normalizedReason);
		asset.setExpectedRevision(expectedRevision);
		asset.setActorId(actor.userId());
		if (assetMapper.updateAsset(asset) != 1) {
			throw new IllegalStateException("asset deactivation affected no rows after revision check");
		}
		auditDeactivated(actor, id, normalizedReason, requestKey);
		return loadDetail(id);
	}

	// ------------------------------------------------------------------ 노출 근거

	/**
	 * 노출 근거 기록(UI-03-F14, append-only). 같은 사용자의 같은 요청 키 재요청은 새로 기록하지 않는다.
	 *
	 * @return 기록 후 자산 상세와 재요청 여부
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public SaveOutcome recordExposure(UUID assetId, ExposureInput input, String requestKey, ActorContext actor) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (input.exposureType() == null) {
			errors.add(required("exposureType"));
		}
		if (input.claim() == null) {
			errors.add(required("claim"));
		}
		if (input.confidence() == null) {
			errors.add(required("confidence"));
		}
		LocalDate today = LocalDate.now(BUSINESS_ZONE);
		if (input.checkedOn() == null) {
			errors.add(required("checkedOn"));
		} else if (input.checkedOn().isAfter(today) || input.checkedOn().isBefore(MIN_CHECKED_ON)) {
			errors.add(new FieldErrorItem("checkedOn", "Range", "확인일은 2000-01-01부터 오늘까지 입력할 수 있습니다."));
		}
		String note = AssetValues.multiLine(input.note(), EXPOSURE_NOTE_MAX);
		if (AssetValues.isInvalid(note)) {
			errors.add(new FieldErrorItem("note", "Format", "근거는 1000자 이하로 입력하고 제어문자를 넣지 마세요."));
		}
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "exposure input", errors);
		}

		assetMapper.lockTransaction(LOCK_EXPOSURE + requestKey);
		RequestKeyOwner existing = assetMapper.selectExposureByRequestKey(requestKey);
		if (existing != null) {
			if (!actor.userId().equals(existing.getOwnerId()) || !assetId.equals(existing.getAssetId())) {
				throw reject(actor, AuditAction.EXPOSURE_RECORD, AuditObjectType.EXPOSURE, assetId, requestKey,
						ErrorCode.DUPLICATE_REQUEST, "exposure request key reused");
			}
			return new SaveOutcome(loadDetail(assetId), true);
		}
		if (assetMapper.selectAssetDetail(assetId) == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "asset");
		}

		ExposureRow row = new ExposureRow();
		row.setAssetId(assetId);
		row.setExposureType(input.exposureType().name());
		row.setClaim(input.claim().name());
		row.setConfidence(input.confidence().name());
		row.setEvidenceNote(note);
		row.setCheckedAt(input.checkedOn().atStartOfDay(BUSINESS_ZONE).toOffsetDateTime());
		row.setRecordedBy(actor.userId());
		row.setRequestKey(requestKey);
		expectOne(assetMapper.insertExposure(row), "insert exposure");

		auditService.record(actor.audit(AuditEntry.builder(AuditAction.EXPOSURE_RECORD, AuditObjectType.EXPOSURE,
				AuditOutcome.SUCCESS))
				.objectId(row.getId())
				.requestKey(requestKey)
				.detail(AuditDetail.builder()
						.put("assetId", assetId)
						.put("exposureType", row.getExposureType())
						.put("claim", row.getClaim())
						.put("confidence", row.getConfidence())
						.put("checkedOn", input.checkedOn())
						.build())
				.build());
		return new SaveOutcome(loadDetail(assetId), false);
	}

	// ------------------------------------------------------------------ 내부

	/** 정규화된 입력. */
	private record Normalized(String name, String address, OsFamily osFamily, AssetEnvironment env,
			EndpointProtocol protocol, int port, String networkZone, String ownerName, Criticality criticality,
			String description) {
	}

	/**
	 * 입력을 정규화하고 형식을 검사한다. 오류가 있으면 {@code extraErrors}와 합쳐 400(VALIDATION_FAILED)으로 거부한다.
	 */
	private static Normalized normalize(AssetFields fields, List<FieldErrorItem> extraErrors) {
		List<FieldErrorItem> errors = new ArrayList<>(extraErrors);
		String name = AssetValues.singleLine(fields.name(), AssetValues.NAME_MAX);
		if (name == null) {
			errors.add(required("name"));
		} else if (AssetValues.isInvalid(name)) {
			errors.add(new FieldErrorItem("name", "Format", "자산명은 100자 이하로 입력하고 제어문자를 넣지 마세요."));
		}
		String address = null;
		if (fields.address() == null || fields.address().isBlank()) {
			errors.add(required("address"));
		} else {
			address = AssetValues.normalizeAddress(fields.address());
			if (address == null) {
				errors.add(new FieldErrorItem("address", "Format",
						"IPv4, IPv6 또는 호스트 이름(FQDN) 형식으로 입력하세요. 포트·경로는 넣지 않습니다."));
			}
		}
		if (fields.osFamily() == null) {
			errors.add(required("osFamily"));
		}
		if (fields.env() == null) {
			errors.add(required("env"));
		}
		if (fields.protocol() == null) {
			errors.add(required("protocol"));
		} else if (fields.osFamily() != null && !fields.osFamily().supports(fields.protocol())) {
			errors.add(new FieldErrorItem("protocol", "Compatibility",
					"OS군과 맞지 않는 수집 방식입니다. Linux·Unix는 SSH, Windows는 WinRM HTTPS를 선택하세요."));
		}
		int port = 0;
		if (fields.port() == null) {
			port = fields.protocol() == null ? 0 : defaultPort(fields.protocol());
		} else if (fields.port() < 1 || fields.port() > 65535) {
			errors.add(new FieldErrorItem("port", "Range", "포트는 1~65535 사이로 입력하세요."));
		} else {
			port = fields.port();
		}
		String zone = AssetValues.normalizeZone(fields.networkZone());
		if (AssetValues.isInvalid(zone)) {
			errors.add(new FieldErrorItem("networkZone", "Format",
					"구역은 영문 대문자·숫자로 시작하고 영문·숫자·'-'·'_'만 써서 32자 이하로 입력하세요."));
		}
		String owner = AssetValues.singleLine(fields.ownerName(), AssetValues.OWNER_MAX);
		if (AssetValues.isInvalid(owner)) {
			errors.add(new FieldErrorItem("ownerName", "Format", "담당자는 100자 이하로 입력하고 제어문자를 넣지 마세요."));
		}
		String description = AssetValues.multiLine(fields.description(), AssetValues.DESCRIPTION_MAX);
		if (AssetValues.isInvalid(description)) {
			errors.add(new FieldErrorItem("description", "Format", "설명은 1000자 이하로 입력하고 제어문자를 넣지 마세요."));
		}
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "asset input", errors);
		}
		return new Normalized(name, address, fields.osFamily(), fields.env(), fields.protocol(), port, zone, owner,
				fields.criticality(), description);
	}

	static int defaultPort(EndpointProtocol protocol) {
		return switch (protocol) {
			case SSH -> 22;
			case WINRM_HTTPS -> 5986;
		};
	}

	private static String requiredReason(String raw, String field, List<FieldErrorItem> errors) {
		String reason = AssetValues.multiLine(raw, AssetValues.REASON_MAX);
		if (reason == null) {
			errors.add(new FieldErrorItem(field, "Required", "비활성 사유를 입력하세요."));
			return null;
		}
		if (AssetValues.isInvalid(reason)) {
			errors.add(new FieldErrorItem(field, "Format", "사유는 500자 이하로 입력하고 제어문자를 넣지 마세요."));
			return null;
		}
		return reason;
	}

	private static FieldErrorItem required(String field) {
		return new FieldErrorItem(field, "Required", "필수 값입니다.");
	}

	private static List<String> changedFields(AssetRow current, Normalized input, boolean active, String reason) {
		List<String> changed = new ArrayList<>();
		addIfChanged(changed, "name", current.getName(), input.name());
		addIfChanged(changed, "address", current.getAddress(), input.address());
		addIfChanged(changed, "osFamily", current.getOsFamily(), input.osFamily().name());
		addIfChanged(changed, "env", current.getEnv(), input.env().name());
		addIfChanged(changed, "ownerName", current.getOwnerName(), input.ownerName());
		addIfChanged(changed, "criticality", current.getCriticality(),
				input.criticality() == null ? null : input.criticality().name());
		addIfChanged(changed, "description", current.getDescription(), input.description());
		if (current.isActive() != active) {
			changed.add("active");
		} else if (!active) {
			addIfChanged(changed, "deactivatedReason", current.getDeactivatedReason(), reason);
		}
		return changed;
	}

	private static void addIfChanged(List<String> changed, String field, String before, String after) {
		if (!Objects.equals(before, after)) {
			changed.add(field);
		}
	}

	private AssetRow lockAsset(UUID id) {
		AssetRow current = assetMapper.selectAssetForUpdate(id);
		if (current == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "asset");
		}
		return current;
	}

	private void checkRevision(AssetRow current, long expectedRevision, ActorContext actor, AuditAction action,
			String requestKey) {
		if (current.getRevision() != expectedRevision) {
			throw reject(actor, action, AuditObjectType.ASSET, current.getId(), requestKey, ErrorCode.REVISION_CONFLICT,
					"expected revision " + expectedRevision + ", current " + current.getRevision());
		}
	}

	/**
	 * 중복 기준 키를 트랜잭션 잠금으로 직렬화한 뒤 중복을 확인한다. 같은 기준의 동시 등록·수정이 모두 통과하지 못하게 한다.
	 * 키 값은 정규화·형식 검사를 마친 코드와 주소다.
	 */
	private void lockAndCheckDuplicate(Normalized input, UUID excludeAssetId, ActorContext actor, AuditAction action,
			String requestKey) {
		String key = LOCK_ASSET_DUPLICATE + input.env().name() + "|"
				+ (input.networkZone() == null ? "" : input.networkZone()) + "|" + input.address() + "|" + input.port();
		assetMapper.lockTransaction(key);
		if (assetMapper.existsActiveDuplicate(input.env().name(), input.networkZone(), input.address(), input.port(),
				excludeAssetId)) {
			throw reject(actor, action, AuditObjectType.ASSET, excludeAssetId, requestKey, ErrorCode.DUPLICATE_RESOURCE,
					"active asset with same env/zone/address/port exists");
		}
	}

	private EndpointRow insertEndpoint(UUID assetId, Normalized input, ActorContext actor) {
		EndpointRow endpoint = new EndpointRow();
		endpoint.setAssetId(assetId);
		endpoint.setOsFamily(input.osFamily().name());
		endpoint.setProtocol(input.protocol().name());
		endpoint.setPort(input.port());
		endpoint.setNetworkZone(input.networkZone());
		endpoint.setActorId(actor.userId());
		expectOne(assetMapper.insertEndpoint(endpoint), "insert endpoint");
		return endpoint;
	}

	private static AssetWrite toWrite(UUID id, Normalized input, boolean active, String reason, long expectedRevision,
			ActorContext actor) {
		AssetWrite asset = new AssetWrite();
		asset.setId(id);
		asset.setName(input.name());
		asset.setAddress(input.address());
		asset.setOsFamily(input.osFamily().name());
		asset.setEnv(input.env().name());
		asset.setOwnerName(input.ownerName());
		asset.setCriticality(input.criticality() == null ? null : input.criticality().name());
		asset.setDescription(input.description());
		asset.setActive(active);
		asset.setDeactivatedReason(reason);
		asset.setExpectedRevision(expectedRevision);
		asset.setActorId(actor.userId());
		return asset;
	}

	private void auditEndpointCreated(ActorContext actor, UUID assetId, EndpointRow endpoint, String requestKey) {
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ENDPOINT_CREATE, AuditObjectType.ENDPOINT,
				AuditOutcome.SUCCESS))
				.objectId(endpoint.getId())
				.requestKey(requestKey)
				.detail(AuditDetail.builder()
						.put("assetId", assetId)
						.put("protocol", endpoint.getProtocol())
						.put("port", endpoint.getPort())
						.put("networkZone", endpoint.getNetworkZone())
						.build())
				.build());
	}

	private void auditDeactivated(ActorContext actor, UUID assetId, String reason, String requestKey) {
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.ASSET_DEACTIVATE, AuditObjectType.ASSET,
				AuditOutcome.SUCCESS))
				.objectId(assetId)
				.requestKey(requestKey)
				.detail(AuditDetail.builder().put("reason", reason).build())
				.build());
	}

	/**
	 * 409 거부: FAILURE 감사를 별도 트랜잭션으로 남기고 예외를 만든다. 감사 기록 실패는 거부 응답을 바꾸지 않는다(오류 로그만).
	 */
	private BusinessException reject(ActorContext actor, AuditAction action, AuditObjectType objectType, UUID objectId,
			String requestKey, ErrorCode code, String logDetail) {
		try {
			auditService.recordIndependently(actor.audit(AuditEntry.builder(action, objectType, AuditOutcome.FAILURE))
					.objectId(objectId)
					.requestKey(requestKey)
					.detail(AuditDetail.builder().put("code", code.name()).build())
					.build());
		} catch (RuntimeException e) {
			log.error("Rejected {} could not be recorded", action, e);
		}
		return new BusinessException(code, logDetail);
	}

	private static void expectOne(int affected, String operation) {
		if (affected != 1) {
			throw new IllegalStateException(operation + " affected " + affected + " rows");
		}
	}

	private AssetDetail loadDetail(UUID id) {
		AssetRow row = assetMapper.selectAssetDetail(id);
		if (row == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "asset");
		}
		// 이력은 상한보다 1건 더 읽어 잘렸는지 판단한다. 현재 상태는 유형별 최신 1건을 따로 읽는다.
		List<ExposureRow> history = assetMapper.selectExposures(id, EXPOSURE_HISTORY_LIMIT + 1);
		boolean truncated = history.size() > EXPOSURE_HISTORY_LIMIT;
		List<ExposureView> exposures = history.stream().limit(EXPOSURE_HISTORY_LIMIT).map(AssetService::toView).toList();
		List<ExposureView> currentExposures = assetMapper.selectCurrentExposures(id).stream()
				.map(AssetService::toView).toList();
		return new AssetDetail(row.getId(), row.getName(), row.getAddress(), row.getOsFamily(), row.getEnv(),
				row.getOwnerName(), row.getCriticality(), row.getDescription(), row.isActive(), row.getDeactivatedAt(),
				row.getDeactivatedReason(), row.getRevision(), row.getProtocol(), row.getPort(), row.getNetworkZone(),
				row.getCollectionStatus(), row.getLastSuccessAt(), row.getLastAttemptAt(), row.getActiveJobCount(),
				row.getCreatedAt(), row.getCreatedByLoginId(), row.getUpdatedAt(), row.getUpdatedByLoginId(), exposures,
				currentExposures, truncated);
	}

	private static ExposureView toView(ExposureRow x) {
		return new ExposureView(x.getId(), x.getExposureType(), x.getClaim(), x.getSource(), x.getConfidence(),
				x.getEvidenceNote(), x.getCheckedAt(), x.getRecordedByLoginId(), x.getCreatedAt());
	}

	private static AssetSummary toSummary(AssetRow row) {
		return new AssetSummary(row.getId(), row.getName(), row.getAddress(), row.getOsFamily(), row.getEnv(),
				row.getOwnerName(), row.getCriticality(), row.isActive(), row.getRevision(), row.getProtocol(),
				row.getPort(), row.getNetworkZone(), row.getCollectionStatus(), row.getLastSuccessAt(),
				row.getActiveJobCount());
	}

	// ------------------------------------------------------------------ 목록 조건

	private static AssetSearchCriteria toCriteria(AssetQuery query) {
		List<FieldErrorItem> errors = new ArrayList<>();
		AssetSearchCriteria criteria = new AssetSearchCriteria();

		String text = AssetValues.singleLine(query.q(), SEARCH_TEXT_MAX);
		if (AssetValues.isInvalid(text)) {
			errors.add(new FieldErrorItem("q", "Format", "검색어는 100자 이하로 입력하세요."));
		} else if (text != null) {
			criteria.setTextPattern(LikePatterns.contains(text));
		}
		String owner = AssetValues.singleLine(query.owner(), AssetValues.OWNER_MAX);
		if (AssetValues.isInvalid(owner)) {
			errors.add(new FieldErrorItem("owner", "Format", "담당자는 100자 이하로 입력하세요."));
		} else if (owner != null) {
			criteria.setOwnerPattern(LikePatterns.contains(owner));
		}
		criteria.setOsFamily(enumCode(query.osFamily(), OsFamily.class, "osFamily", errors));
		criteria.setEnv(enumCode(query.env(), AssetEnvironment.class, "env", errors));
		criteria.setCriticality(enumCode(query.criticality(), Criticality.class, "criticality", errors));
		criteria.setCollectionStatus(allowed(query.collectionStatus(), AssetSearchCriteria.COLLECTION_STATUSES,
				"collectionStatus", errors));
		criteria.setLastSuccess(allowed(query.lastSuccess(), AssetSearchCriteria.LAST_SUCCESS_RANGES, "lastSuccess",
				errors));

		String active = blankToNull(query.active());
		if ("true".equals(active)) {
			criteria.setActive(Boolean.TRUE);
		} else if ("false".equals(active)) {
			criteria.setActive(Boolean.FALSE);
		} else if (active != null) {
			errors.add(invalidCode("active"));
		}

		String sort = blankToNull(query.sort());
		if (sort != null) {
			String key = sort.toUpperCase(Locale.ROOT);
			if (AssetSearchCriteria.SORT_KEYS.contains(key)) {
				criteria.setSort(key);
			} else {
				errors.add(invalidCode("sort"));
			}
		}
		String direction = blankToNull(query.direction());
		if ("desc".equals(direction)) {
			criteria.setDescending(true);
		} else if (direction != null && !"asc".equals(direction)) {
			errors.add(invalidCode("direction"));
		}

		int size = query.size() == null ? DEFAULT_PAGE_SIZE : query.size();
		if (!PAGE_SIZES.contains(size)) {
			errors.add(new FieldErrorItem("size", "Range", "페이지 크기는 20, 50, 100 중 하나입니다."));
		}
		int page = query.page() == null ? 0 : query.page();
		if (page < 0 || page > MAX_PAGE) {
			errors.add(new FieldErrorItem("page", "Range", "페이지 번호가 범위를 벗어났습니다."));
		}
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "asset search", errors);
		}
		criteria.setLimit(size);
		criteria.setOffset((long) page * size);
		return criteria;
	}

	private static <E extends Enum<E>> String enumCode(String raw, Class<E> type, String field,
			List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value == null) {
			return null;
		}
		for (E constant : type.getEnumConstants()) {
			if (constant.name().equals(value)) {
				return value;
			}
		}
		errors.add(invalidCode(field));
		return null;
	}

	private static String allowed(String raw, Set<String> allowedValues, String field, List<FieldErrorItem> errors) {
		String value = blankToNull(raw);
		if (value == null) {
			return null;
		}
		if (allowedValues.contains(value)) {
			return value;
		}
		errors.add(invalidCode(field));
		return null;
	}

	private static FieldErrorItem invalidCode(String field) {
		return new FieldErrorItem(field, "AllowedValue", "허용되지 않은 값입니다.");
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

}
