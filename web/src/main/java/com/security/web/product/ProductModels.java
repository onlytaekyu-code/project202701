package com.security.web.product;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 표준 제품·별칭·등록 요청 API 입출력(sub01 SCR-17, DEV-02-04-01, D-047-6·9, D-050).
 */
public final class ProductModels {

	private ProductModels() {
	}

	public record CategoryView(String code, String label, boolean active) {
	}

	public record ProductView(UUID id, String vendorName, String productName, String categoryCode,
			String categoryLabel, String versionScheme, String omittedComponent, String cpe, String purl, String status,
			int rowVersion, OffsetDateTime updatedAt, String updatedBy, int aliasCount, int ruleCount) {
	}

	public record HistoryView(UUID id, String changeType, String beforeValue, String afterValue, String reason,
			int affectedRuleCount, int rereviewRuleCount, String changedBy, OffsetDateTime changedAt) {
	}

	/** 표준 제품 상세: 변경 이력(최근 50건) 포함. */
	public record ProductDetail(ProductView product, List<HistoryView> history) {
	}

	/**
	 * 버전 규칙 변경 영향.
	 *
	 * @param affectedRuleCount 효력 있는 승인 규칙(영향 제품 행) 수
	 * @param rereviewRuleCount 그중 새 형식에 맞지 않아 "재검토 필요"가 될 행 수
	 */
	public record SchemeImpact(int affectedRuleCount, int rereviewRuleCount) {
	}

	/**
	 * 표준 제품 등록·수정.
	 *
	 * @param reason 버전 규칙을 바꾸고 효력 있는 승인 규칙이 있을 때 필수(D-047-9)
	 */
	public record ProductCommand(ProductRules.ProductInput input, Integer expectedRowVersion, String reason) {
	}

	/** 작업자 검색 결과 항목. matchedBy: PRODUCT 또는 ALIAS. */
	public record LookupItem(UUID id, String vendorName, String productName, String versionScheme, String matchedBy) {
	}

	public record AliasView(UUID id, UUID productId, String productLabel, String productStatus, String vendorAlias,
			String productAlias, String status, int rowVersion, OffsetDateTime updatedAt, String updatedBy,
			int conflictCount) {
	}

	/**
	 * 별칭 등록.
	 *
	 * @param confirmConflict 같은 별칭이 다른 표준 제품에 이미 있을 때 확인했는지(확인 없으면 409 CONFIRMATION_REQUIRED)
	 */
	public record AliasCommand(UUID productId, String vendorAlias, String productAlias, boolean confirmConflict) {
	}

	/**
	 * 등록 요청.
	 *
	 * @param proposal              등록할 표준 제품 제안 값(D-062). V010 전 요청은 null
	 * @param proposalCategoryLabel 제안 분류 이름
	 */
	public record RequestView(UUID id, UUID revisionId, UUID receiptId, String reportMonth, Integer rowNumber,
			String vendorRaw, String productRaw, String note, String status, UUID productId, String productLabel,
			String resolveNote, String requestedBy, OffsetDateTime requestedAt, String resolvedBy,
			OffsetDateTime resolvedAt, int rowVersion, ProductRules.ProductInput proposal,
			String proposalCategoryLabel) {
	}

	/**
	 * 등록 요청 처리(D-062).
	 *
	 * @param action    CREATE(input으로 표준 제품을 새로 등록), LINK(이미 있는 표준 제품 연결), REJECT(사유 필수)
	 * @param productId LINK일 때 연결할 사용 중 표준 제품
	 * @param input     CREATE일 때 등록할 표준 제품(요청 제안 값을 관리자가 확인·수정한 값)
	 * @param addAlias  CREATE·LINK일 때 요청 원문 이름을 별칭으로 함께 등록할지(표준 제품명과 같으면 건너뜀)
	 */
	public record ResolveCommand(String action, UUID productId, ProductRules.ProductInput input, String note,
			boolean addAlias, Integer expectedRowVersion) {
	}

	/**
	 * 원문 이름과 맞는 표준 제품(편집 화면 안내용). 하나로만 맞으면 그 제품을 미리 채울 수 있고, 여럿이면 확인 필요(D-050-3).
	 */
	public record MatchView(UUID id, String vendorName, String productName, String status, String matchedBy) {
	}

}
