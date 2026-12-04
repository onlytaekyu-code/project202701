package com.security.persistence.asset;

import java.util.UUID;

/**
 * 자산 등록·수정 값(assets). 서비스가 정규화·검증한 값만 담는다.
 * <p>
 * 등록 시 {@code id}는 DB가 만들어 채운다(useGeneratedKeys). 등록할 때 활성 여부를 정하며,
 * 비활성이면 사유가 필요하다(UI-03-F06, V011, D-032-4).
 */
public class AssetWrite {

	private UUID id;
	private String name;
	private String address;
	private String osFamily;
	private String env;
	private String ownerName;
	private String criticality;
	private String description;
	private boolean active = true;
	private String deactivatedReason;
	private String createRequestKey;
	private UUID actorId;
	private long expectedRevision;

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

	/** 비활성일 때 필수(1~500자). 활성이면 null. */
	public String getDeactivatedReason() {
		return deactivatedReason;
	}

	public void setDeactivatedReason(String deactivatedReason) {
		this.deactivatedReason = deactivatedReason;
	}

	public String getCreateRequestKey() {
		return createRequestKey;
	}

	public void setCreateRequestKey(String createRequestKey) {
		this.createRequestKey = createRequestKey;
	}

	public UUID getActorId() {
		return actorId;
	}

	public void setActorId(UUID actorId) {
		this.actorId = actorId;
	}

	public long getExpectedRevision() {
		return expectedRevision;
	}

	public void setExpectedRevision(long expectedRevision) {
		this.expectedRevision = expectedRevision;
	}

}
