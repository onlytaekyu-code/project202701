package com.security.persistence.asset;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 자산 조회 결과(assets + 활성 endpoint + 최신 수집 요약).
 * <p>
 * 목록·상세·수정 잠금 조회가 같은 클래스를 쓰며, 쿼리에 없는 열은 null(기본값)이다.
 * 자격증명·지문·허가 기록(UI-03 F10~F13)은 DEV-04에서 다룬다(D-028). 이 클래스에 넣지 않는다.
 */
public class AssetRow {

	private UUID id;
	private String name;
	private String address;
	private String osFamily;
	private String env;
	private String ownerName;
	private String criticality;
	private String description;
	private boolean active;
	private OffsetDateTime deactivatedAt;
	private String deactivatedReason;
	private long revision;
	private OffsetDateTime createdAt;
	private String createdByLoginId;
	private OffsetDateTime updatedAt;
	private String updatedByLoginId;

	private UUID endpointId;
	private String protocol;
	private Integer port;
	private String networkZone;

	private String collectionStatus;
	private OffsetDateTime lastSuccessAt;
	private OffsetDateTime lastAttemptAt;
	private int activeJobCount;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getAddress() {
		return address;
	}

	public void setAddress(String address) {
		this.address = address;
	}

	public String getOsFamily() {
		return osFamily;
	}

	public void setOsFamily(String osFamily) {
		this.osFamily = osFamily;
	}

	public String getEnv() {
		return env;
	}

	public void setEnv(String env) {
		this.env = env;
	}

	public String getOwnerName() {
		return ownerName;
	}

	public void setOwnerName(String ownerName) {
		this.ownerName = ownerName;
	}

	public String getCriticality() {
		return criticality;
	}

	public void setCriticality(String criticality) {
		this.criticality = criticality;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	public OffsetDateTime getDeactivatedAt() {
		return deactivatedAt;
	}

	public void setDeactivatedAt(OffsetDateTime deactivatedAt) {
		this.deactivatedAt = deactivatedAt;
	}

	public String getDeactivatedReason() {
		return deactivatedReason;
	}

	public void setDeactivatedReason(String deactivatedReason) {
		this.deactivatedReason = deactivatedReason;
	}

	public long getRevision() {
		return revision;
	}

	public void setRevision(long revision) {
		this.revision = revision;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public String getCreatedByLoginId() {
		return createdByLoginId;
	}

	public void setCreatedByLoginId(String createdByLoginId) {
		this.createdByLoginId = createdByLoginId;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}

	public String getUpdatedByLoginId() {
		return updatedByLoginId;
	}

	public void setUpdatedByLoginId(String updatedByLoginId) {
		this.updatedByLoginId = updatedByLoginId;
	}

	public UUID getEndpointId() {
		return endpointId;
	}

	public void setEndpointId(UUID endpointId) {
		this.endpointId = endpointId;
	}

	public String getProtocol() {
		return protocol;
	}

	public void setProtocol(String protocol) {
		this.protocol = protocol;
	}

	public Integer getPort() {
		return port;
	}

	public void setPort(Integer port) {
		this.port = port;
	}

	public String getNetworkZone() {
		return networkZone;
	}

	public void setNetworkZone(String networkZone) {
		this.networkZone = networkZone;
	}

	/** NEVER(미수집) 또는 마지막 실행 결과(scan_runs.outcome). */
	public String getCollectionStatus() {
		return collectionStatus;
	}

	public void setCollectionStatus(String collectionStatus) {
		this.collectionStatus = collectionStatus;
	}

	public OffsetDateTime getLastSuccessAt() {
		return lastSuccessAt;
	}

	public void setLastSuccessAt(OffsetDateTime lastSuccessAt) {
		this.lastSuccessAt = lastSuccessAt;
	}

	public OffsetDateTime getLastAttemptAt() {
		return lastAttemptAt;
	}

	public void setLastAttemptAt(OffsetDateTime lastAttemptAt) {
		this.lastAttemptAt = lastAttemptAt;
	}

	/** 진행 중 작업 수(PENDING, RUNNING, RETRY_PENDING). 자산당 최대 1건(uq_scan_jobs_active_per_asset). */
	public int getActiveJobCount() {
		return activeJobCount;
	}

	public void setActiveJobCount(int activeJobCount) {
		this.activeJobCount = activeJobCount;
	}

}
