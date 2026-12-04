package com.security.persistence.inventory;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.inventory.InventoryRows.CodeRow;
import com.security.persistence.inventory.InventoryRows.HistoryRow;
import com.security.persistence.type.JsonbValue;

/**
 * 공통코드: 제품 분류(product_category, V006·V013)와 자산 유형(asset_type, V012), 변경 이력(code_history, V013).
 * sub01 DEV-03-03, SCR-17 공통코드 탭, D-063-12.
 * <p>
 * {@code group}은 서비스가 CodeGroup enum 이름으로만 넘기며 XML의 choose로 고정 테이블에 대응시킨다(테이블 이름을 바인딩하지 않음).
 */
@Mapper
public interface CodeMapper {

	/** 묶음의 코드 전체(정렬 순서), 사용 건수 포함. */
	List<CodeRow> selectCodes(@Param("group") String group);

	CodeRow selectCodeForUpdate(@Param("group") String group, @Param("code") String code);

	/** 사용 중 건수(비활성 확인용). */
	long countUsage(@Param("group") String group, @Param("code") String code);

	int insertCode(@Param("group") String group, @Param("code") String code, @Param("label") String label,
			@Param("sortOrder") int sortOrder, @Param("actorId") UUID actorId);

	int updateCode(@Param("group") String group, @Param("code") String code,
			@Param("expectedRowVersion") int expectedRowVersion, @Param("label") String label,
			@Param("sortOrder") int sortOrder, @Param("actorId") UUID actorId);

	int updateCodeStatus(@Param("group") String group, @Param("code") String code,
			@Param("expectedRowVersion") int expectedRowVersion, @Param("active") boolean active,
			@Param("actorId") UUID actorId);

	int insertHistory(@Param("group") String group, @Param("code") String code, @Param("changeType") String changeType,
			@Param("beforeValue") JsonbValue beforeValue, @Param("afterValue") JsonbValue afterValue,
			@Param("actorId") UUID actorId);

	List<HistoryRow> selectHistory(@Param("group") String group, @Param("code") String code, @Param("limit") int limit);

}
