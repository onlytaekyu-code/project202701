package com.security.persistence.asset;

import java.util.UUID;

/**
 * 자산의 활성 접속 endpoint(asset_endpoints, 비밀 없음). 조회 결과와 등록 값으로 함께 쓴다.
 * <p>
 * 자격증명 참조·공개 지문·허가 기록(UI-03 F10~F13)은 DEV-04에서 다룬다(D-028). WP-02-02에서는 NULL로 둔다.
 */
public class EndpointRow {

	private UUID id;
	private UUID assetId;
	private String osFamily;
	private String protocol;
	private int port;
	private String networkZone;
	private long revision;
	private UUID actorId;

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public UUID getAssetId() {
		return assetId;
	}

	public void setAssetId(UUID assetId) {
		this.assetId = assetId;
	}

	public String getOsFamily() {
		return osFamily;
	}

	public void setOsFamily(String osFamily) {
		this.osFamily = osFamily;
	}

	public String getProtocol() {
		return protocol;
	}

	public void setProtocol(String protocol) {
		this.protocol = protocol;
	}

	public int getPort() {
		return port;
	}

	public void setPort(int port) {
		this.port = port;
	}

	public String getNetworkZone() {
		return networkZone;
	}

	public void setNetworkZone(String networkZone) {
		this.networkZone = networkZone;
	}

	public long getRevision() {
		return revision;
	}

	public void setRevision(long revision) {
		this.revision = revision;
	}

	public UUID getActorId() {
		return actorId;
	}

	public void setActorId(UUID actorId) {
		this.actorId = actorId;
	}

}
