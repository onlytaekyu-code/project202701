package com.security.persistence.asset;

import java.util.UUID;

/**
 * 요청 키로 이미 만들어진 대상과 그 요청자(D-027). 같은 요청자의 재요청이면 이 대상을 그대로 돌려준다.
 */
public class RequestKeyOwner {

	private UUID id;
	private UUID assetId;
	private UUID ownerId;

	/** 요청 키로 만든 행의 ID. */
	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	/** 노출 근거처럼 자산에 속한 행이면 그 자산 ID. 자산 자체면 id와 같다. */
	public UUID getAssetId() {
		return assetId;
	}

	public void setAssetId(UUID assetId) {
		this.assetId = assetId;
	}

	/** 요청한 사용자(created_by 또는 recorded_by). */
	public UUID getOwnerId() {
		return ownerId;
	}

	public void setOwnerId(UUID ownerId) {
		this.ownerId = ownerId;
	}

}
