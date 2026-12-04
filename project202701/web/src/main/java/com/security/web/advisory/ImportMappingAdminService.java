package com.security.web.advisory;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.ImportMappingMapper;
import com.security.persistence.advisory.ImportMappingRow;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.type.JsonbValue;
import com.security.web.security.ActorContext;
import com.security.web.support.PageRules;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 설정 화면 헤더 매핑 탭·추출 규칙 버전 탭(sub01 SCR-17, DEV-02-04-02, D-052-8). 관리자만.
 * <ul>
 * <li>매핑 내용 수정은 업로드 매핑 화면에서 하고 저장하면 새 버전이 생긴다. 여기서는 이름 붙이기, 사용 중지, 이전 버전 다시 사용만 한다.</li>
 * <li>헤더 지문마다 사용 중 버전은 하나다(uq_import_mapping_active). 바꿀 때는 업로드 매핑 저장과 같은 잠금 키로 직렬화한다.</li>
 * <li>추출 규칙 버전은 코드 상수이며 읽기만 한다(버전별 추출한 판 수).</li>
 * </ul>
 */
@Service
public class ImportMappingAdminService {

	static final int MAX_NAME = 100;
	private static final Pattern FINGERPRINT = Pattern.compile("^[0-9a-f]{64}$");
	private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
	};
	private static final TypeReference<LinkedHashMap<String, Integer>> FIELD_MAP = new TypeReference<>() {
	};

	private final ImportMappingMapper importMappingMapper;
	private final UploadBatchMapper uploadBatchMapper;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public ImportMappingAdminService(ImportMappingMapper importMappingMapper, UploadBatchMapper uploadBatchMapper,
			AuditService auditService, JsonMapper jsonMapper) {
		this.importMappingMapper = importMappingMapper;
		this.uploadBatchMapper = uploadBatchMapper;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	public record TemplateView(String headerFingerprint, UUID id, int version, String templateName, boolean active,
			List<String> headerTexts, Map<String, Integer> fieldMap, int versionCount, OffsetDateTime lastUpdatedAt,
			String updatedBy, int uploadCount) {
	}

	public record VersionView(UUID id, String headerFingerprint, int version, String templateName, boolean active,
			List<String> headerTexts, Map<String, Integer> fieldMap, OffsetDateTime createdAt, String createdBy,
			OffsetDateTime updatedAt, String updatedBy, int uploadCount) {
	}

	public record RulesVersionView(String rulesVersion, boolean current, int revisionCount,
			OffsetDateTime firstExtractedAt, OffsetDateTime lastExtractedAt) {
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public PageResponse<TemplateView> templates(Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		requireNoErrors(errors);
		long total = importMappingMapper.countTemplates(AdvisoryImportService.KIND);
		List<TemplateView> items = importMappingMapper.selectTemplates(AdvisoryImportService.KIND, pageSize,
				(long) pageNo * pageSize).stream()
				.map(r -> new TemplateView(r.headerFingerprint, r.id, r.version, r.templateName, r.active,
						strings(r.headerTexts), fieldMap(r.fieldMap), r.versionCount, r.lastUpdatedAt,
						r.updatedByLogin, r.uploadCount))
				.toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public List<VersionView> versions(String headerFingerprint) {
		if (headerFingerprint == null || !FINGERPRINT.matcher(headerFingerprint).matches()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "fingerprint format",
					List.of(new FieldErrorItem("headerFingerprint", "FORMAT", "헤더 지문 형식이 올바르지 않습니다.")));
		}
		List<VersionView> versions = importMappingMapper.selectVersions(AdvisoryImportService.KIND, headerFingerprint)
				.stream()
				.map(r -> new VersionView(r.id, r.headerFingerprint, r.version, r.templateName, r.active,
						strings(r.headerTexts), fieldMap(r.fieldMap), r.createdAt, r.createdByLogin, r.updatedAt,
						r.updatedByLogin, r.uploadCount))
				.toList();
		if (versions.isEmpty()) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "import mapping");
		}
		return versions;
	}

	/** 이름 붙이기. 빈 값이면 이름을 지운다. */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public VersionView rename(UUID id, String rawName, ActorContext actor) {
		String name = rawName == null ? null : rawName.strip();
		if (name != null && name.isEmpty()) {
			name = null;
		}
		if (name != null && (name.length() > MAX_NAME || name.chars().anyMatch(Character::isISOControl))) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "template name rejected",
					List.of(new FieldErrorItem("templateName", "FORMAT", "양식 이름은 제어문자 없이 100자 이내입니다.")));
		}
		ImportMappingRow row = requireMapping(id);
		uploadBatchMapper.lockTransaction(lockKey(row.getHeaderFingerprint()));
		importMappingMapper.rename(id, name, actor.userId());
		audit(actor, id, "RENAME", row.getVersion());
		return find(row.getHeaderFingerprint(), id);
	}

	/** 이 버전을 사용 중으로(이전 버전 다시 사용). 같은 지문의 사용 중 버전은 사용 안 함으로 바뀐다. */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public VersionView activate(UUID id, ActorContext actor) {
		ImportMappingRow row = requireMapping(id);
		uploadBatchMapper.lockTransaction(lockKey(row.getHeaderFingerprint()));
		ImportMappingRow current = importMappingMapper.selectActive(AdvisoryImportService.KIND,
				row.getHeaderFingerprint());
		if (current != null && current.getId().equals(id)) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "already active");
		}
		if (current != null) {
			importMappingMapper.deactivate(current.getId(), actor.userId());
		}
		if (importMappingMapper.activate(id, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "activate lost");
		}
		audit(actor, id, "ACTIVATE", row.getVersion());
		return find(row.getHeaderFingerprint(), id);
	}

	/** 사용 중지: 이 지문의 업로드는 다시 매핑을 고르게 된다. 기존 업로드 기록은 그대로다. */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public VersionView deactivate(UUID id, ActorContext actor) {
		ImportMappingRow row = requireMapping(id);
		uploadBatchMapper.lockTransaction(lockKey(row.getHeaderFingerprint()));
		if (importMappingMapper.deactivate(id, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "not active");
		}
		audit(actor, id, "DEACTIVATE", row.getVersion());
		return find(row.getHeaderFingerprint(), id);
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public List<RulesVersionView> rulesVersions() {
		List<RulesVersionView> views = new ArrayList<>();
		boolean currentSeen = false;
		for (var row : importMappingMapper.selectRulesVersions()) {
			boolean current = ExtractionModels.RULES_VERSION.equals(row.rulesVersion);
			currentSeen |= current;
			views.add(new RulesVersionView(row.rulesVersion, current, row.revisionCount, row.firstExtractedAt,
					row.lastExtractedAt));
		}
		if (!currentSeen) {
			views.add(0, new RulesVersionView(ExtractionModels.RULES_VERSION, true, 0, null, null));
		}
		return views;
	}

	// ------------------------------------------------------------------ 내부

	/** 업로드 매핑 저장(AdvisoryMappingService)과 같은 잠금 키. */
	private static String lockKey(String fingerprint) {
		return "import-mapping:" + AdvisoryImportService.KIND + ":" + fingerprint;
	}

	private ImportMappingRow requireMapping(UUID id) {
		ImportMappingRow row = importMappingMapper.selectById(id);
		if (row == null || !AdvisoryImportService.KIND.equals(row.getKind())) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "import mapping");
		}
		return row;
	}

	private VersionView find(String fingerprint, UUID id) {
		return versions(fingerprint).stream().filter(v -> v.id().equals(id)).findFirst()
				.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "import mapping"));
	}

	private void audit(ActorContext actor, UUID id, String action, int version) {
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.IMPORT_MAPPING_UPDATE,
				AuditObjectType.IMPORT_MAPPING, AuditOutcome.SUCCESS))
				.objectId(id)
				.detail(AuditDetail.builder().put("change", action).put("version", version).build())
				.build());
	}

	private List<String> strings(JsonbValue value) {
		try {
			return value == null ? List.of() : jsonMapper.readValue(value.json(), STRINGS);
		} catch (JacksonException e) {
			return List.of();
		}
	}

	private Map<String, Integer> fieldMap(JsonbValue value) {
		try {
			return value == null ? Map.of() : jsonMapper.readValue(value.json(), FIELD_MAP);
		} catch (JacksonException e) {
			return Map.of();
		}
	}

	private static void requireNoErrors(List<FieldErrorItem> errors) {
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "page rejected", errors);
		}
	}

}
