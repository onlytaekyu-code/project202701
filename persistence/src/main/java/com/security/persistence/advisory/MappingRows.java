package com.security.persistence.advisory;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * 설정 화면 헤더 매핑 탭·추출 규칙 버전 탭 조회 행(D-052-8). MyBatis가 필드에 직접 값을 넣는다(읽기 전용 행).
 */
public final class MappingRows {

	private MappingRows() {
	}

	/** 헤더 지문별 대표 버전(사용 중, 없으면 마지막). */
	public static class TemplateRow {
		public String headerFingerprint;
		public UUID id;
		public int version;
		public String templateName;
		public boolean active;
		public JsonbValue headerTexts;
		public JsonbValue fieldMap;
		public int versionCount;
		public OffsetDateTime lastUpdatedAt;
		public String updatedByLogin;
		/** 이 헤더 지문으로 매핑한 업로드 수 */
		public int uploadCount;
	}

	public static class VersionRow {
		public UUID id;
		public String headerFingerprint;
		public int version;
		public String templateName;
		public boolean active;
		public JsonbValue headerTexts;
		public JsonbValue fieldMap;
		public OffsetDateTime createdAt;
		public String createdByLogin;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		/** 이 버전을 쓴 업로드 수 */
		public int uploadCount;
	}

	public static class RulesVersionRow {
		public String rulesVersion;
		public int revisionCount;
		public OffsetDateTime firstExtractedAt;
		public OffsetDateTime lastExtractedAt;
	}

}
