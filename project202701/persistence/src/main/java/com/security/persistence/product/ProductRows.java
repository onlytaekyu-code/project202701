package com.security.persistence.product;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * 표준 제품·별칭·분류·등록 요청 조회 행(V006, V007). MyBatis가 필드에 직접 값을 넣는다(setter 없음, 읽기 전용 행).
 * 응답에는 그대로 쓰지 않고 서비스가 화면 모델로 바꾼다.
 */
public final class ProductRows {

	private ProductRows() {
	}

	public static class CategoryRow {
		public String code;
		public String label;
		public boolean active;
		public int sortOrder;
	}

	public static class ProductRow {
		public UUID id;
		public String vendorName;
		public String productName;
		public String vendorNorm;
		public String productNorm;
		public String categoryCode;
		public String categoryLabel;
		public String versionScheme;
		public String omittedComponent;
		public String cpe;
		public String purl;
		public String status;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		public int aliasCount;
		public int ruleCount;
	}

	/** 별칭·표준 제품명이 원문과 맞는 표준 제품. */
	public static class MatchRow {
		public UUID id;
		public String vendorName;
		public String productName;
		public String status;
		public String versionScheme;
		/** PRODUCT(표준 제품명) 또는 ALIAS */
		public String matchedBy;
	}

	public static class HistoryRow {
		public UUID id;
		public String changeType;
		public JsonbValue beforeValue;
		public JsonbValue afterValue;
		public String reason;
		public int affectedRuleCount;
		public int rereviewRuleCount;
		public String changedByLogin;
		public OffsetDateTime changedAt;
	}

	/** 버전 규칙 변경 영향 확인용: 효력 있는 승인 규칙 행과 그 조건 값. */
	public static class RuleValueRow {
		public UUID affectedProductId;
		public String lowerBound;
		public String upperBound;
		public String exactVersion;
		public String branch;
	}

	public static class AliasRow {
		public UUID id;
		public UUID productId;
		public String productVendorName;
		public String productName;
		public String productStatus;
		public String vendorAlias;
		public String productAlias;
		public String vendorAliasNorm;
		public String productAliasNorm;
		public String status;
		public int rowVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
		/** 같은 별칭이 걸린 다른 사용 중 표준 제품 수(확인 필요 표시, D-050-3) */
		public int conflictCount;
	}

	public static class RequestRow {
		public UUID id;
		public UUID revisionId;
		public UUID receiptId;
		public String reportMonth;
		public Integer rowNo;
		public String vendorRaw;
		public String productRaw;
		public String note;
		public String status;
		public UUID productId;
		public String productLabel;
		public String resolveNote;
		public String requestedByLogin;
		public OffsetDateTime requestedAt;
		public String resolvedByLogin;
		public OffsetDateTime resolvedAt;
		public int rowVersion;
		/** 등록할 표준 제품 제안 값(V010). V010 전 요청은 모두 null */
		public String vendorName;
		public String productName;
		public String categoryCode;
		public String categoryLabel;
		public String versionScheme;
		public String omittedComponent;
		public String cpe;
		public String purl;
	}

}
