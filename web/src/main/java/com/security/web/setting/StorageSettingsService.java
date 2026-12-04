package com.security.web.setting;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.setting.AppSettingMapper;
import com.security.persistence.setting.AppSettingRow;
import com.security.persistence.type.JsonbValue;
import com.security.web.security.ActorContext;

import jakarta.servlet.ServletContext;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 파일 저장 위치(시스템 설정 {@value #KEY}, D-039-2).
 * <ul>
 * <li>조회·변경은 관리자만 한다(서비스 메서드 보안 + URL 인가). 변경은 revision 확인과 감사(SETTING_UPDATE)를 거친다.</li>
 * <li>값이 없으면 기동은 정상이고 업로드만 막는다({@link #requireRoot()}가 STORAGE_UNAVAILABLE).</li>
 * <li>업로드마다 그때의 저장 위치를 업로드 기록에 함께 남기므로, 경로를 바꿔도 예전 파일은 원래 위치에서 읽는다.</li>
 * </ul>
 * 값은 JSON 문자열로 저장한다(app_settings.value_json).
 */
@Service
public class StorageSettingsService {

	public static final String KEY = "storage.root-path";
	static final String DESCRIPTION = "업로드 원본 파일 저장 위치(절대 경로)";
	static final String FIELD = "rootPath";

	private static final Logger log = LoggerFactory.getLogger(StorageSettingsService.class);

	private final AppSettingMapper appSettingMapper;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;
	private final ServletContext servletContext;

	public StorageSettingsService(AppSettingMapper appSettingMapper, AuditService auditService, JsonMapper jsonMapper,
			ServletContext servletContext) {
		this.appSettingMapper = appSettingMapper;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
		this.servletContext = servletContext;
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public StorageSettingView get() {
		AppSettingRow row = appSettingMapper.selectSetting(KEY);
		if (row == null) {
			return new StorageSettingView(null, null, null, false);
		}
		String path = decode(row.getValueJson());
		boolean usable = path != null && StoragePathValidator.validate(path, forbiddenBases()).isValid();
		return new StorageSettingView(path, row.getRevision(), row.getUpdatedAt(), usable);
	}

	/**
	 * 저장 위치를 바꾼다. 처음 저장할 때는 expectedRevision을 비워 보낸다.
	 * 같은 값이면 revision을 올리지 않고 현재 값을 돌려준다.
	 */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public StorageSettingView update(String rootPath, Long expectedRevision, ActorContext actor) {
		StoragePathValidator.Result result = StoragePathValidator.validate(rootPath, forbiddenBases());
		if (!result.isValid()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "storage path rejected: " + result.problem(),
					List.of(new FieldErrorItem(FIELD, result.problem().name(), result.problem().message())));
		}
		String newPath = result.path().toString();
		AppSettingRow current = appSettingMapper.selectSettingForUpdate(KEY);
		String oldPath = null;
		if (current == null) {
			if (expectedRevision != null) {
				throw reject(actor, ErrorCode.REVISION_CONFLICT, "setting not found for expected revision");
			}
			appSettingMapper.insertSetting(KEY, encode(newPath), DESCRIPTION, actor.userId());
		} else {
			if (expectedRevision == null || expectedRevision != current.getRevision()) {
				throw reject(actor, ErrorCode.REVISION_CONFLICT, "storage setting revision mismatch");
			}
			oldPath = decode(current.getValueJson());
			if (Objects.equals(oldPath, newPath)) {
				return get();
			}
			if (appSettingMapper.updateSetting(KEY, encode(newPath), expectedRevision, actor.userId()) != 1) {
				throw reject(actor, ErrorCode.REVISION_CONFLICT, "storage setting update lost");
			}
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.SETTING_UPDATE, AuditObjectType.SETTING,
				AuditOutcome.SUCCESS))
				.objectId(KEY)
				.detail(AuditDetail.builder()
						.put("before", oldPath)
						.put("after", newPath)
						.build())
				.build());
		return get();
	}

	/** 저장 위치 상태(경로는 담지 않음). 업로드 화면 안내용. */
	public enum StorageStatus {
		READY,
		/** 시스템 설정에 저장 위치가 없다. */
		NOT_CONFIGURED,
		/** 설정은 있으나 지금 쓸 수 없다(폴더 삭제·권한 변경 등). */
		NOT_USABLE
	}

	static final String NOT_CONFIGURED_MESSAGE =
			"파일 저장 위치가 설정되지 않았습니다. 관리자가 [관리 > 시스템 설정]에서 저장 위치를 지정해야 업로드할 수 있습니다.";
	static final String NOT_USABLE_MESSAGE =
			"설정된 파일 저장 위치를 쓸 수 없습니다(폴더 없음·쓰기 권한 없음 등). 관리자가 [관리 > 시스템 설정]에서 확인해야 합니다.";

	/** 업로드 화면이 미리 안내하도록 상태만 알려 준다. 경로는 내보내지 않는다. */
	@Transactional(readOnly = true)
	public StorageStatus status() {
		String path = configuredPath();
		if (path == null) {
			return StorageStatus.NOT_CONFIGURED;
		}
		return StoragePathValidator.validate(path, forbiddenBases()).isValid() ? StorageStatus.READY
				: StorageStatus.NOT_USABLE;
	}

	/**
	 * 업로드에 쓸 저장 위치. 설정이 없거나 지금 쓸 수 없으면(폴더 삭제·권한 변경 등) STORAGE_UNAVAILABLE이며,
	 * fieldErrors(storage, NOT_CONFIGURED|NOT_USABLE)로 원인과 조치를 알린다. 메서드 보안은 호출하는 업로드 서비스가 검사한다.
	 */
	@Transactional(readOnly = true)
	public Path requireRoot() {
		String path = configuredPath();
		if (path == null) {
			throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "storage path not configured",
					List.of(new FieldErrorItem("storage", StorageStatus.NOT_CONFIGURED.name(), NOT_CONFIGURED_MESSAGE)));
		}
		StoragePathValidator.Result result = StoragePathValidator.validate(path, forbiddenBases());
		if (!result.isValid()) {
			log.warn("Configured storage path is not usable: problem={}", result.problem());
			throw new BusinessException(ErrorCode.STORAGE_UNAVAILABLE, "storage path not usable: " + result.problem(),
					List.of(new FieldErrorItem("storage", StorageStatus.NOT_USABLE.name(), NOT_USABLE_MESSAGE)));
		}
		return result.path();
	}

	private String configuredPath() {
		AppSettingRow row = appSettingMapper.selectSetting(KEY);
		return row == null ? null : decode(row.getValueJson());
	}

	/** 저장 위치로 쓸 수 없는 폴더: 웹 애플리케이션 배포 폴더(펼쳐진 WAR일 때만 경로가 있다). */
	private List<Path> forbiddenBases() {
		List<Path> bases = new ArrayList<>();
		String webRoot = servletContext.getRealPath("/");
		if (webRoot != null) {
			bases.add(Path.of(webRoot));
		}
		return bases;
	}

	private JsonbValue encode(String path) {
		return new JsonbValue(jsonMapper.writeValueAsString(path));
	}

	/** JSON 문자열이 아니거나 해석할 수 없으면 null(설정 없음으로 본다). */
	private String decode(String json) {
		if (json == null) {
			return null;
		}
		try {
			Object value = jsonMapper.readValue(json, Object.class);
			return value instanceof String text && !text.isBlank() ? text : null;
		} catch (JacksonException e) {
			log.warn("Invalid storage setting value ignored");
			return null;
		}
	}

	private BusinessException reject(ActorContext actor, ErrorCode code, String logDetail) {
		try {
			auditService.recordIndependently(actor.audit(AuditEntry.builder(AuditAction.SETTING_UPDATE,
					AuditObjectType.SETTING, AuditOutcome.FAILURE))
					.objectId(KEY)
					.detail(AuditDetail.builder().put("code", code.name()).build())
					.build());
		} catch (RuntimeException e) {
			log.error("Rejected setting update could not be recorded", e);
		}
		return new BusinessException(code, logDetail);
	}

}
