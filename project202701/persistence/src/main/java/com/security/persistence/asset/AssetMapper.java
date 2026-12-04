package com.security.persistence.asset;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 자산·접속 endpoint·노출 근거 영속화(UI-02, UI-03, WP-02-02, D-018). SQL은 같은 패키지 경로의 AssetMapper.xml에 있다.
 * <p>
 * 동시성 규칙:
 * <ul>
 * <li>수정은 {@link #selectAssetForUpdate(UUID)}로 행을 잠근 뒤 revision을 비교하고, 갱신 SQL도 revision을 다시 조건으로 건다.</li>
 * <li>등록 요청 키와 자산 중복 기준(환경·구역·주소·포트)은 DB 유일 제약으로 표현할 수 없거나(중복 기준은 두 테이블에 걸침)
 * 동시 요청에서 조회 후 삽입 사이의 경합이 생기므로, {@link #lockTransaction(String)}으로 같은 키를 트랜잭션 단위로 직렬화한다.</li>
 * </ul>
 * 수집 작업 취소·생성은 DEV-03에서 추가한다(웹은 scan_jobs UPDATE 권한이 없음, V008).
 */
@Mapper
public interface AssetMapper {

	/** 조회 기준 시각(DB 시각). 목록 응답의 asOf에 쓴다. */
	OffsetDateTime selectNow();

	long countAssets(AssetSearchCriteria criteria);

	List<AssetRow> selectAssets(AssetSearchCriteria criteria);

	/** 상세(생성·수정자 로그인 ID, 활성 endpoint, 수집 요약 포함). 없으면 null. */
	AssetRow selectAssetDetail(@Param("id") UUID id);

	/** 수정 전 행 잠금(FOR UPDATE). 자산 열만 채운다. 없으면 null. */
	AssetRow selectAssetForUpdate(@Param("id") UUID id);

	/**
	 * 트랜잭션 범위 advisory lock. 같은 키를 쓰는 다른 트랜잭션은 이 트랜잭션이 끝날 때까지 기다린다.
	 * 키는 서비스가 고정 접두어와 검증된 값으로 만든다.
	 */
	int lockTransaction(@Param("key") String key);

	RequestKeyOwner selectAssetByCreateRequestKey(@Param("requestKey") String requestKey);

	/**
	 * 활성 자산 중 환경·구역·주소·포트가 같은 자산이 있는지(기획안 v0.4 §5.1). 구역이 없으면(NULL) 구역 없는 자산끼리 비교한다.
	 *
	 * @param excludeAssetId 수정 중인 자기 자신. 등록이면 null
	 */
	boolean existsActiveDuplicate(@Param("env") String env, @Param("networkZone") String networkZone,
			@Param("address") String address, @Param("port") int port, @Param("excludeAssetId") UUID excludeAssetId);

	int insertAsset(AssetWrite asset);

	/** id와 expectedRevision이 맞을 때만 갱신하고 revision을 1 올린다. 맞지 않으면 0. */
	int updateAsset(AssetWrite asset);

	int countActiveJobs(@Param("assetId") UUID assetId);

	/** 활성 endpoint 잠금 조회(FOR UPDATE). 없으면 null. */
	EndpointRow selectEnabledEndpointForUpdate(@Param("assetId") UUID assetId);

	/** 활성 endpoint를 등록한다(enabled = true). os_family는 자산과 같아야 한다(FK). */
	int insertEndpoint(EndpointRow endpoint);

	/**
	 * OS군 변경 직전에 같은 트랜잭션 안에서 endpoint를 잠시 비활성으로 둔다(호환 제약 순서 문제).
	 * 바로 뒤에 {@link #updateEndpoint(EndpointRow)}로 다시 활성으로 돌린다. revision은 바꾸지 않는다.
	 */
	int suspendEndpointForOsChange(@Param("id") UUID id);

	/** 접속 정보(수집 방식·포트·구역)를 같은 행에서 고치고 활성으로 둔다. id·protocol·port·networkZone·actorId를 쓴다. */
	int updateEndpoint(EndpointRow endpoint);

	RequestKeyOwner selectExposureByRequestKey(@Param("requestKey") String requestKey);

	int insertExposure(ExposureRow exposure);

	/** 자산 단위 노출 근거 최근 순(화면 이력, 상한 있음). */
	List<ExposureRow> selectExposures(@Param("assetId") UUID assetId, @Param("limit") int limit);

	/** 노출 유형별 최신 근거 1건씩(현재 상태). */
	List<ExposureRow> selectCurrentExposures(@Param("assetId") UUID assetId);

}
