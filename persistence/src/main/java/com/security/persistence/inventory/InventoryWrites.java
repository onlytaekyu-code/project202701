package com.security.persistence.inventory;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 시스템·자산·설치 제품 INSERT·UPDATE 값(sub01 DEV-03, V011·V012). 값 검증·정규화는 서비스가 끝낸 뒤 만든다.
 */
public final class InventoryWrites {

	private InventoryWrites() {
	}

	/**
	 * 시스템 등록·수정 값.
	 *
	 * @param teamId 소속 팀(수정 때 바뀌면 이관)
	 */
	public record SystemWrite(UUID teamId, String name, String nameNorm, String environment, String criticality,
			String manager, String note) {
	}

	/**
	 * 자산 등록·수정 값.
	 *
	 * @param ipText 정규화한 IP를 쉼표로 이은 값(없으면 빈 문자열). Mapper가 text[]로 바꾼다
	 */
	public record AssetWrite(UUID systemId, String hostname, String hostnameNorm, String assetType, String role,
			String ipText, String note) {
	}

	/**
	 * 설치 제품 등록·수정 값.
	 *
	 * @param portsText 포트를 쉼표로 이은 값(없으면 null). Mapper가 integer[]로 바꾼다
	 */
	public record SoftwareWrite(UUID assetId, UUID productId, String mappingStatus, String vendorRaw, String productRaw,
			String categoryCode, String versionRaw, String versionStatus, String edition, String build, String patch,
			String architecture, String packageName, String installPath, String portsText, String cpe, String purl,
			String instanceKey, String status, boolean checkEnabled, String excludeReason, String evidence,
			LocalDate verifiedOn, boolean verifiedUnknown, String effectiveSource, String note) {
	}

}
