package com.security.web.asset;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.security.common.code.AssetEnvironment;
import com.security.common.code.Confidence;
import com.security.common.code.Criticality;
import com.security.common.code.EndpointProtocol;
import com.security.common.code.ExposureClaim;
import com.security.common.code.ExposureType;
import com.security.common.code.OsFamily;

/**
 * 자산 서비스의 입력·출력 값(UI-02, UI-03). API 응답 본문으로도 쓴다.
 * <p>
 * 응답에는 자격증명·지문·허가 기록을 넣지 않는다(UI-03 F10~F13은 DEV-04, D-028). 코드 값은 DB 저장 값(enum 이름) 그대로다.
 */
public final class AssetModels {

	private AssetModels() {
	}

	/** 등록·수정 공통 입력(UI-03 F01~F09). 정규화·형식 검사는 서비스가 한다. */
	public record AssetFields(
			String name,
			String address,
			OsFamily osFamily,
			AssetEnvironment env,
			EndpointProtocol protocol,
			Integer port,
			String networkZone,
			String ownerName,
			Criticality criticality,
			String description) {
	}

	/** 목록 조회 조건(UI-02 F01~F08). 요청 파라미터 원문이며 서비스가 허용 값을 검사한다. */
	public record AssetQuery(
			String q,
			String osFamily,
			String env,
			String owner,
			String criticality,
			String active,
			String collectionStatus,
			String lastSuccess,
			String sort,
			String direction,
			Integer page,
			Integer size) {
	}

	/** 노출 근거 입력(UI-03-F14). 웹 기록은 관리자 주장(ADMIN_CLAIM)이다. */
	public record ExposureInput(
			ExposureType exposureType,
			ExposureClaim claim,
			Confidence confidence,
			LocalDate checkedOn,
			String note) {
	}

	/** 목록 행. */
	public record AssetSummary(
			UUID id,
			String name,
			String address,
			String osFamily,
			String env,
			String ownerName,
			String criticality,
			boolean active,
			long revision,
			String protocol,
			Integer port,
			String networkZone,
			String collectionStatus,
			OffsetDateTime lastSuccessAt,
			int activeJobCount) {
	}

	/**
	 * 상세(UI-03). exposures는 자산 단위 노출 근거 최근 순 이력(상한 있음), currentExposures는 유형별 최신 근거(현재 상태),
	 * exposuresTruncated는 이력이 상한보다 많아 잘렸는지다.
	 */
	public record AssetDetail(
			UUID id,
			String name,
			String address,
			String osFamily,
			String env,
			String ownerName,
			String criticality,
			String description,
			boolean active,
			OffsetDateTime deactivatedAt,
			String deactivatedReason,
			long revision,
			String protocol,
			Integer port,
			String networkZone,
			String collectionStatus,
			OffsetDateTime lastSuccessAt,
			OffsetDateTime lastAttemptAt,
			int activeJobCount,
			OffsetDateTime createdAt,
			String createdBy,
			OffsetDateTime updatedAt,
			String updatedBy,
			List<ExposureView> exposures,
			List<ExposureView> currentExposures,
			boolean exposuresTruncated) {
	}

	/** 노출 근거 1건. */
	public record ExposureView(
			UUID id,
			String exposureType,
			String claim,
			String source,
			String confidence,
			String note,
			OffsetDateTime checkedAt,
			String recordedBy,
			OffsetDateTime createdAt) {
	}

	/**
	 * 등록 결과.
	 *
	 * @param asset    등록된(또는 같은 요청 키로 이미 등록된) 자산
	 * @param replayed 같은 요청 키의 재요청이어서 새로 만들지 않았으면 true
	 */
	public record SaveOutcome(AssetDetail asset, boolean replayed) {
	}

}
