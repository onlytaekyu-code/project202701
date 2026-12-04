package com.security.persistence.inventory;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.inventory.InventoryRows.AssetRow;
import com.security.persistence.inventory.InventoryRows.HistoryRow;
import com.security.persistence.inventory.InventoryRows.HostnameRow;
import com.security.persistence.inventory.InventoryRows.SoftwareRow;
import com.security.persistence.inventory.InventoryWrites.AssetWrite;
import com.security.persistence.inventory.InventoryWrites.SoftwareWrite;
import com.security.persistence.type.JsonbValue;

/**
 * 자산·설치 제품과 변경 이력(sub01 DEV-03-02, SCR-08, V012).
 * 검색 패턴은 서비스가 LikePatterns로 escape한 값이고, 정렬 키·확인 필터는 서비스가 허용 목록에서 고른 고정 값이다(§8.1).
 */
@Mapper
public interface InventoryMapper {

	// ------------------------------------------------------------------ 자산

	/**
	 * @param textPattern    호스트명·자산 코드·IP ILIKE 패턴(escape 완료)
	 * @param productPattern 설치 제품(원문 제조사·제품명, 표준 제품명) ILIKE 패턴(escape 완료)
	 * @param attention      확인 필터: UNMAPPED(미매핑·확인 필요), VERSION_UNKNOWN, VERIFIED_UNKNOWN. null이면 전체
	 */
	long countAssets(@Param("companyId") UUID companyId, @Param("teamId") UUID teamId,
			@Param("systemId") UUID systemId, @Param("textPattern") String textPattern,
			@Param("productPattern") String productPattern, @Param("assetType") String assetType,
			@Param("status") String status, @Param("attention") String attention);

	/**
	 * @param sortKey 허용 정렬 키(assetCode, hostname, assetType, softwareCount, lastVerifiedOn, updatedAt)
	 */
	List<AssetRow> selectAssets(@Param("companyId") UUID companyId, @Param("teamId") UUID teamId,
			@Param("systemId") UUID systemId, @Param("textPattern") String textPattern,
			@Param("productPattern") String productPattern, @Param("assetType") String assetType,
			@Param("status") String status, @Param("attention") String attention, @Param("sortKey") String sortKey,
			@Param("desc") boolean desc, @Param("limit") int limit, @Param("offset") long offset);

	AssetRow selectAsset(@Param("id") UUID id);

	AssetRow selectAssetForUpdate(@Param("id") UUID id);

	/** 같은 시스템의 같은 호스트명(정규화 값) 자산(자기 자신 제외). 없으면 null. */
	AssetRow selectAssetByHostname(@Param("systemId") UUID systemId, @Param("hostnameNorm") String hostnameNorm,
			@Param("excludeId") UUID excludeId);

	/** 다른 시스템에 있는 같은 호스트명 자산(경고용, 최대 limit). */
	List<HostnameRow> selectHostnameElsewhere(@Param("systemId") UUID systemId,
			@Param("hostnameNorm") String hostnameNorm, @Param("limit") int limit);

	UUID insertAsset(@Param("w") AssetWrite write, @Param("actorId") UUID actorId);

	int updateAsset(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("w") AssetWrite write, @Param("actorId") UUID actorId);

	int updateAssetStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("reason") String reason, @Param("actorId") UUID actorId);

	int deleteAsset(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion);

	long countSoftwareOfAsset(@Param("assetId") UUID assetId);

	/** 폐기 자산 삭제와 함께 그 자산의 설치 제품을 지운다(D-066). 지운 행 수. */
	int deleteSoftwareOfAsset(@Param("assetId") UUID assetId);

	int insertAssetHistory(@Param("assetId") UUID assetId, @Param("changeType") String changeType,
			@Param("beforeValue") JsonbValue beforeValue, @Param("afterValue") JsonbValue afterValue,
			@Param("reason") String reason, @Param("actorId") UUID actorId);

	List<HistoryRow> selectAssetHistory(@Param("assetId") UUID assetId, @Param("limit") int limit);

	// ------------------------------------------------------------------ 설치 제품

	/** 자산의 설치 제품 전체(폐기 포함, 상태·분류·이름 순). 한 자산의 설치 수는 서비스가 상한을 둔다. */
	List<SoftwareRow> selectSoftwareByAsset(@Param("assetId") UUID assetId);

	SoftwareRow selectSoftware(@Param("id") UUID id);

	SoftwareRow selectSoftwareForUpdate(@Param("id") UUID id);

	/** 같은 자산의 같은 설치 구분 키(자기 자신 제외). 없으면 null. */
	UUID selectSoftwareByInstanceKey(@Param("assetId") UUID assetId, @Param("instanceKey") String instanceKey,
			@Param("excludeId") UUID excludeId);

	UUID insertSoftware(@Param("w") SoftwareWrite write, @Param("actorId") UUID actorId);

	int updateSoftware(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("w") SoftwareWrite write, @Param("actorId") UUID actorId);

	int updateSoftwareStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("checkEnabled") boolean checkEnabled,
			@Param("excludeReason") String excludeReason, @Param("evidence") String evidence,
			@Param("actorId") UUID actorId);

	int moveSoftware(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("assetId") UUID assetId, @Param("actorId") UUID actorId);

	int insertSoftwareHistory(@Param("softwareId") UUID softwareId, @Param("changeType") String changeType,
			@Param("beforeValue") JsonbValue beforeValue, @Param("afterValue") JsonbValue afterValue,
			@Param("reason") String reason, @Param("source") String source, @Param("actorId") UUID actorId);

	List<HistoryRow> selectSoftwareHistory(@Param("softwareId") UUID softwareId, @Param("limit") int limit);

}
