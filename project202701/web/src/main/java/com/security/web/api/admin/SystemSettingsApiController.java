package com.security.web.api.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.security.web.security.ActorContext;
import com.security.web.setting.StorageSettingView;
import com.security.web.setting.StorageSettingsService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 시스템 설정 API(sub01 시스템 관리, D-039-2). 관리자 전용(URL 인가 + 서비스 메서드 보안).
 * <ul>
 * <li>GET /api/v1/admin/settings/storage: 파일 저장 위치</li>
 * <li>PUT /api/v1/admin/settings/storage: 저장 위치 변경. 처음 저장이면 expectedRevision을 비운다</li>
 * </ul>
 * 경로 형식·존재·쓰기 가능 여부는 서비스가 검사해 fieldErrors(rootPath)로 응답한다.
 */
@RestController
@RequestMapping("/api/v1/admin/settings")
public class SystemSettingsApiController {

	private final StorageSettingsService storageSettingsService;

	public SystemSettingsApiController(StorageSettingsService storageSettingsService) {
		this.storageSettingsService = storageSettingsService;
	}

	@GetMapping("/storage")
	public StorageSettingView getStorage() {
		return storageSettingsService.get();
	}

	@PutMapping("/storage")
	public StorageSettingView updateStorage(@Valid @RequestBody StorageUpdateRequest body, HttpServletRequest request) {
		return storageSettingsService.update(body.rootPath(), body.expectedRevision(), ActorContext.from(request));
	}

	/**
	 * @param rootPath         저장 위치(절대 경로)
	 * @param expectedRevision 화면이 읽은 revision. 처음 저장이면 null
	 */
	public record StorageUpdateRequest(
			@Size(max = 1000) String rootPath,
			@PositiveOrZero Long expectedRevision) {
	}

}
