package com.security.web.inventory;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.security.web.inventory.AssetRules.AssetInput;
import com.security.web.inventory.OrganizationRules.SystemInput;
import com.security.web.inventory.SoftwareRules.SoftwareInput;

/**
 * 회사·팀·시스템·자산·설치 제품·공통코드 API 입출력(sub01 SCR-07·SCR-08·SCR-17, DEV-03, D-063).
 */
public final class InventoryModels {

	private InventoryModels() {
	}

	// ------------------------------------------------------------------ 공통

	/** 변경 이력 한 건. source는 설치 제품 이력에만 있다(MANUAL, XLSX, COLLECTOR). */
	public record HistoryView(UUID id, String changeType, String beforeValue, String afterValue, String reason,
			String source, String changedBy, OffsetDateTime changedAt) {
	}

	/**
	 * 저장 결과와 경고. 경고는 저장을 막지 않는 안내(비슷한 이름, 다른 시스템의 같은 호스트명, 표준 제품 자동 연결 등)다.
	 */
	public record Saved<T>(T item, List<String> warnings) {
	}

	/**
	 * 상태 변경.
	 *
	 * @param reason 시스템 중지·폐기, 자산 폐기 때 필수
	 */
	public record StatusCommand(String status, String reason, Integer expectedRowVersion) {
	}

	// ------------------------------------------------------------------ 회사·팀·시스템

	public record CompanyView(UUID id, String name, String status, String note, int rowVersion,
			OffsetDateTime updatedAt, String updatedBy, int teamCount) {
	}

	public record TeamView(UUID id, UUID companyId, String companyName, String name, String status, String note,
			int rowVersion, OffsetDateTime updatedAt, String updatedBy, int systemCount) {
	}

	public record SystemView(UUID id, UUID teamId, String teamName, UUID companyId, String companyName,
			String systemCode, String name, String environment, String status, String criticality, String manager,
			String note, String statusReason, int rowVersion, OffsetDateTime createdAt, OffsetDateTime updatedAt,
			String updatedBy, int assetCount, int softwareCount) {
	}

	public record TreeSystem(UUID id, UUID teamId, String systemCode, String name, String environment, String status) {
	}

	/** 회사 > 팀 > 시스템 트리(SCR-07 왼쪽). 화면이 ID로 묶는다. */
	public record TreeView(List<CompanyView> companies, List<TeamView> teams, List<TreeSystem> systems) {
	}

	public record CompanyDetail(CompanyView company, List<HistoryView> history) {
	}

	public record TeamDetail(TeamView team, List<HistoryView> history) {
	}

	public record SystemDetail(SystemView system, List<HistoryView> history) {
	}

	/**
	 * 회사·팀 등록·수정. companyId는 팀 등록 때만 쓴다(팀의 회사 이관 없음, D-063-2).
	 *
	 * @param confirmSimilar 기호만 다른 비슷한 이름이 있어도 저장할지(확인 없으면 409 CONFIRMATION_REQUIRED, D-065)
	 */
	public record OrganizationCommand(UUID companyId, String name, String note, boolean confirmSimilar,
			Integer expectedRowVersion) {
	}

	/**
	 * 시스템 등록·수정. 수정 때 teamId가 바뀌면 이관(ID·코드 불변, D-063-2).
	 *
	 * @param reason 이관·수정 사유(선택, 이력에 남김)
	 * @param confirmSimilar 기호만 다른 비슷한 이름이 있어도 저장할지(D-065)
	 */
	public record SystemCommand(SystemInput input, String reason, boolean confirmSimilar, Integer expectedRowVersion) {
	}

	// ------------------------------------------------------------------ 자산·설치 제품

	public record AssetView(UUID id, UUID systemId, String systemCode, String systemName, String systemStatus,
			UUID teamId, String teamName, UUID companyId, String companyName, String assetCode, String hostname,
			String assetType, String assetTypeLabel, String role, List<String> ipAddresses, String status,
			String statusReason, String note, int rowVersion, OffsetDateTime updatedAt, String updatedBy,
			int softwareCount, String osLabel, LocalDate lastVerifiedOn, int attentionCount) {
	}

	/**
	 * 설치 제품.
	 *
	 * @param productLabel    연결한 표준 제품(제조사 제품). 없으면 null
	 * @param versionMismatch 표준 제품 버전 비교 방식과 맞지 않아 자동 비교할 수 없음("비교 불가", D-063-10)
	 */
	public record SoftwareView(UUID id, UUID assetId, String assetCode, UUID productId, String productLabel,
			String productStatus, String productScheme, String mappingStatus, String vendorRaw, String productRaw,
			String categoryCode, String categoryLabel, String versionRaw, String versionStatus, boolean versionMismatch,
			String edition, String build, String patch, String architecture, String packageName, String installPath,
			List<Integer> ports, String cpe, String purl, String status, boolean checkEnabled, String excludeReason,
			String evidence, LocalDate verifiedOn, boolean verifiedUnknown, String effectiveSource, String note,
			int rowVersion, OffsetDateTime updatedAt, String updatedBy) {
	}

	public record AssetDetail(AssetView asset, List<SoftwareView> software, List<HistoryView> history) {
	}

	public record SoftwareDetail(SoftwareView software, List<HistoryView> history) {
	}

	/**
	 * 자산 등록·수정.
	 *
	 * @param os     등록 때만: 자산 OS(분류 OS 설치 제품으로 저장, D-063-7). 없으면 null
	 * @param reason 시스템 변경·수정 사유(선택)
	 */
	public record AssetCommand(AssetInput input, SoftwareInput os, String reason, Integer expectedRowVersion) {
	}

	/**
	 * 설치 제품 수동 입력(공통 입력 DTO, POST /api/v1/inventory/manual). softwareId가 없으면 assetId에 등록, 있으면 수정.
	 *
	 * @param reason 수정 사유(선택, 이력에 남김)
	 */
	public record ManualCommand(UUID softwareId, UUID assetId, SoftwareInput input, String reason,
			Integer expectedRowVersion) {
	}

	/** 설치 제품 상태·점검 포함 변경. */
	public record SoftwareStatusCommand(String status, Boolean checkEnabled, String excludeReason, String evidence,
			String reason, Integer expectedRowVersion) {
	}

	/** 논리 자산의 설치 제품을 같은 시스템의 실제 자산으로 옮긴다(D-063-8). */
	public record MoveCommand(UUID targetAssetId, String reason, Integer expectedRowVersion) {
	}

	// ------------------------------------------------------------------ 공통코드

	public record CodeView(String code, String label, boolean active, int sortOrder, boolean reserved,
			int rowVersion, OffsetDateTime updatedAt, String updatedBy, long usageCount) {
	}

	public record CodeDetail(CodeView code, List<HistoryView> history) {
	}

	/**
	 * 공통코드 등록·수정·상태 변경.
	 *
	 * @param confirmInUse 사용 중인 코드를 비활성할 때 확인했는지(확인 없으면 409 CONFIRMATION_REQUIRED)
	 */
	public record CodeCommand(String code, String label, Integer sortOrder, Boolean active, boolean confirmInUse,
			Integer expectedRowVersion) {
	}

}
