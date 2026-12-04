package com.security.web.setting;

import java.time.OffsetDateTime;

/**
 * 파일 저장 위치 설정(시스템 설정 화면, D-039-2).
 *
 * @param rootPath  저장 위치. 설정되지 않았으면 null
 * @param revision  설정 revision. 설정되지 않았으면 null(처음 저장 때 expectedRevision 없이 보낸다)
 * @param updatedAt 마지막 변경 시각
 * @param usable    지금 이 경로를 쓸 수 있는지(폴더 존재·쓰기 확인)
 */
public record StorageSettingView(String rootPath, Long revision, OffsetDateTime updatedAt, boolean usable) {
}
