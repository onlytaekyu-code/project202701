package com.security.persistence.inventory;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * 회사·팀·시스템·자산·설치 제품·공통코드 조회 행(sub01 DEV-03, V011~V013). MyBatis가 필드에 직접 값을 넣는다(읽기 전용 행).
 * 응답에는 그대로 쓰지 않고 서비스가 화면 모델로 바꾼다.
 */
public final class InventoryRows {

	private InventoryRows() {
	}

	public static class CompanyRow {
		public UUID id;
		public String name;
		public String nameNorm;
		public String status;
		public String note;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		public int teamCount;
	}

	public static class TeamRow {
		public UUID id;
		public UUID companyId;
		public String companyName;
		public String companyStatus;
		public String name;
		public String nameNorm;
		public String status;
		public String note;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		public int systemCount;
	}

	public static class SystemRow {
		public UUID id;
		public UUID teamId;
		public String teamName;
		public String teamStatus;
		public UUID companyId;
		public String companyName;
		public String systemCode;
		public String name;
		public String nameNorm;
		public String environment;
		public String status;
		public String criticality;
		public String manager;
		public String note;
		public String statusReason;
		public int rowVersion;
		public OffsetDateTime createdAt;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		public int assetCount;
		public int softwareCount;
	}

	/** 같은 부모 아래 이름(중복·비슷한 이름 확인용). */
	public static class NameRow {
		public UUID id;
		public String name;
		public String nameNorm;
	}

	/** 조직·자산·설치 제품·공통코드 변경 이력 한 건. source는 설치 제품 이력에만 있다. */
	public static class HistoryRow {
		public UUID id;
		public String changeType;
		public JsonbValue beforeValue;
		public JsonbValue afterValue;
		public String reason;
		public String source;
		public String changedByLogin;
		public OffsetDateTime changedAt;
	}

	public static class AssetRow {
		public UUID id;
		public UUID systemId;
		public String systemCode;
		public String systemName;
		public String systemStatus;
		public UUID teamId;
		public String teamName;
		public UUID companyId;
		public String companyName;
		public String assetCode;
		public String hostname;
		public String hostnameNorm;
		public String assetType;
		public String assetTypeLabel;
		public String role;
		/** ip_addresses를 쉼표로 이은 값(IP에는 쉼표가 없다) */
		public String ipText;
		public String status;
		public String statusReason;
		public String note;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		public int softwareCount;
		/** 사용 중 OS 설치 제품(분류 OS) 요약. 여러 개면 첫 번째(D-063-7) */
		public String osLabel;
		/** 설치 제품 확인일 중 가장 최근 값 */
		public LocalDate lastVerifiedOn;
		/** 확인이 필요한 설치 제품 수(미매핑·확인 필요·버전 미확인·확인일 미상, 폐기 제외) */
		public int attentionCount;
	}

	public static class SoftwareRow {
		public UUID id;
		public UUID assetId;
		public String assetCode;
		public String assetType;
		public UUID systemId;
		public UUID productId;
		public String productVendorName;
		public String productName;
		public String productStatus;
		public String productScheme;
		public String mappingStatus;
		public String vendorRaw;
		public String productRaw;
		public String categoryCode;
		public String categoryLabel;
		public String versionRaw;
		public String versionStatus;
		public String edition;
		public String build;
		public String patch;
		public String architecture;
		public String packageName;
		public String installPath;
		/** ports를 쉼표로 이은 값 */
		public String portsText;
		public String cpe;
		public String purl;
		public String instanceKey;
		public String status;
		public boolean checkEnabled;
		public String excludeReason;
		public String evidence;
		public LocalDate verifiedOn;
		public boolean verifiedUnknown;
		public String effectiveSource;
		public String note;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
	}

	/** 다른 시스템에 같은 호스트명이 있는 자산(경고용). */
	public static class HostnameRow {
		public UUID id;
		public String assetCode;
		public String systemCode;
		public String systemName;
	}

	public static class CodeRow {
		public String code;
		public String label;
		public boolean active;
		public int sortOrder;
		public boolean reserved;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		/** 이 코드를 쓰는 행 수(비활성 확인용) */
		public long usageCount;
	}

}
