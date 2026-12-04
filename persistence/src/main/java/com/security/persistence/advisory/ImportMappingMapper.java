package com.security.persistence.advisory;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.advisory.MappingRows.RulesVersionRow;
import com.security.persistence.advisory.MappingRows.TemplateRow;
import com.security.persistence.advisory.MappingRows.VersionRow;
import com.security.persistence.type.JsonbValue;

/**
 * import_mapping(저장한 양식, V004). SQL은 같은 패키지 경로의 ImportMappingMapper.xml에 있다.
 */
@Mapper
public interface ImportMappingMapper {

	/** 헤더 지문의 사용 중 양식. 없으면 null. */
	ImportMappingRow selectActive(@Param("kind") String kind, @Param("headerFingerprint") String headerFingerprint);

	/** id로 양식 한 행(사용 여부와 관계없이). 없으면 null. */
	ImportMappingRow selectById(@Param("id") UUID id);

	/** 헤더 지문의 마지막 버전 번호. 없으면 0. */
	int selectMaxVersion(@Param("kind") String kind, @Param("headerFingerprint") String headerFingerprint);

	/** 사용 중 양식을 사용 안 함으로 바꾼다(새 버전으로 교체할 때). */
	int deactivate(@Param("id") UUID id, @Param("actorId") UUID actorId);

	/** 새 버전을 사용 중으로 추가하고 id를 돌려준다. */
	UUID insert(@Param("kind") String kind, @Param("headerFingerprint") String headerFingerprint,
			@Param("version") int version, @Param("headerTexts") JsonbValue headerTexts,
			@Param("fieldMap") JsonbValue fieldMap, @Param("actorId") UUID actorId);

	// ------------------------------------------------------------------ 설정 화면 헤더 매핑 탭(DEV-02-04-02, D-052-8)

	long countTemplates(@Param("kind") String kind);

	/** 헤더 지문별 한 줄: 사용 중 버전(없으면 마지막 버전)의 이름·헤더·매핑. 최근 변경 순. */
	List<TemplateRow> selectTemplates(@Param("kind") String kind, @Param("limit") int limit,
			@Param("offset") long offset);

	/** 헤더 지문의 모든 버전(최근 버전 먼저). */
	List<VersionRow> selectVersions(@Param("kind") String kind, @Param("headerFingerprint") String headerFingerprint);

	int rename(@Param("id") UUID id, @Param("templateName") String templateName, @Param("actorId") UUID actorId);

	/** 사용 안 함 버전을 다시 사용 중으로. 같은 지문의 사용 중 버전은 먼저 {@link #deactivate}로 끈다. */
	int activate(@Param("id") UUID id, @Param("actorId") UUID actorId);

	/** 추출 규칙 버전별 사용 현황(읽기 전용 탭). */
	List<RulesVersionRow> selectRulesVersions();

}
