package com.security.persistence.product;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.product.ProductRows.AliasRow;
import com.security.persistence.product.ProductRows.CategoryRow;
import com.security.persistence.product.ProductRows.HistoryRow;
import com.security.persistence.product.ProductRows.MatchRow;
import com.security.persistence.product.ProductRows.ProductRow;
import com.security.persistence.product.ProductRows.RequestRow;
import com.security.persistence.product.ProductRows.RuleValueRow;
import com.security.persistence.type.JsonbValue;

/**
 * 표준 제품·제품 별칭·제품 분류·제품 등록 요청(sub01 DEV-02-04-01, SCR-17, V006·V007).
 * 이름 검색 값은 서비스가 LikePatterns로 escape한 값이다.
 */
@Mapper
public interface ProductMapper {

	// ------------------------------------------------------------------ 분류

	List<CategoryRow> selectCategories();

	// ------------------------------------------------------------------ 표준 제품

	long countProducts(@Param("namePattern") String namePattern, @Param("categoryCode") String categoryCode,
			@Param("status") String status);

	List<ProductRow> selectProducts(@Param("namePattern") String namePattern, @Param("categoryCode") String categoryCode,
			@Param("status") String status, @Param("limit") int limit, @Param("offset") long offset);

	ProductRow selectProduct(@Param("id") UUID id);

	/** 변경 전 잠금(행 잠금). 없으면 null. */
	ProductRow selectProductForUpdate(@Param("id") UUID id);

	/** 같은 정규화 이름의 표준 제품(자기 자신 제외). 없으면 null. */
	ProductRow selectProductByNorm(@Param("vendorNorm") String vendorNorm, @Param("productNorm") String productNorm,
			@Param("excludeId") UUID excludeId);

	UUID insertProduct(@Param("vendorName") String vendorName, @Param("productName") String productName,
			@Param("vendorNorm") String vendorNorm, @Param("productNorm") String productNorm,
			@Param("categoryCode") String categoryCode, @Param("versionScheme") String versionScheme,
			@Param("omittedComponent") String omittedComponent, @Param("cpe") String cpe, @Param("purl") String purl,
			@Param("actorId") UUID actorId);

	int updateProduct(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("vendorName") String vendorName, @Param("productName") String productName,
			@Param("vendorNorm") String vendorNorm, @Param("productNorm") String productNorm,
			@Param("categoryCode") String categoryCode, @Param("versionScheme") String versionScheme,
			@Param("omittedComponent") String omittedComponent, @Param("cpe") String cpe, @Param("purl") String purl,
			@Param("actorId") UUID actorId);

	int updateProductStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("actorId") UUID actorId);

	int insertHistory(@Param("productId") UUID productId, @Param("changeType") String changeType,
			@Param("beforeValue") JsonbValue beforeValue, @Param("afterValue") JsonbValue afterValue,
			@Param("reason") String reason, @Param("affectedRuleCount") int affectedRuleCount,
			@Param("rereviewRuleCount") int rereviewRuleCount, @Param("actorId") UUID actorId);

	List<HistoryRow> selectHistory(@Param("productId") UUID productId, @Param("limit") int limit);

	/** 효력 있는 승인 규칙(승인판, 효력 종료 아님)의 조건 값. 영향 제품 행마다 여러 줄. */
	List<RuleValueRow> selectActiveRuleValues(@Param("productId") UUID productId);

	/** 재검토 필요 표시(이미 표시된 행은 그대로). */
	int markRereview(@Param("ids") Collection<UUID> ids);

	/** 작업자 검색: 사용 중 표준 제품 중 이름 또는 사용 중 별칭이 맞는 것(최대 limit). */
	List<MatchRow> lookupProducts(@Param("namePattern") String namePattern, @Param("limit") int limit);

	/**
	 * 원문 제조사·제품명과 정확히 맞는 표준 제품(정규화 값). 원문 제조사가 비었으면 제품명만 본다.
	 * 상태와 관계없이 돌려주며 호출 측이 사용 중인 것만 고른다.
	 */
	List<MatchRow> selectMatches(@Param("vendorNorm") String vendorNorm, @Param("productNorm") String productNorm);

	List<ProductRow> selectProductsByIds(@Param("ids") Collection<UUID> ids);

	// ------------------------------------------------------------------ 별칭

	long countAliases(@Param("productId") UUID productId, @Param("namePattern") String namePattern,
			@Param("status") String status);

	List<AliasRow> selectAliases(@Param("productId") UUID productId, @Param("namePattern") String namePattern,
			@Param("status") String status, @Param("limit") int limit, @Param("offset") long offset);

	AliasRow selectAlias(@Param("id") UUID id);

	AliasRow selectAliasByNorm(@Param("productId") UUID productId, @Param("vendorAliasNorm") String vendorAliasNorm,
			@Param("productAliasNorm") String productAliasNorm);

	UUID insertAlias(@Param("productId") UUID productId, @Param("vendorAlias") String vendorAlias,
			@Param("productAlias") String productAlias, @Param("vendorAliasNorm") String vendorAliasNorm,
			@Param("productAliasNorm") String productAliasNorm, @Param("actorId") UUID actorId);

	int updateAliasStatus(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("actorId") UUID actorId);

	// ------------------------------------------------------------------ 등록 요청

	/** 등록 요청. 제안 값(vendorName~purl)은 등록할 표준 제품 정보이며 V010 전 요청처럼 모두 null일 수 있다. */
	UUID insertRequest(@Param("revisionId") UUID revisionId, @Param("vendorRaw") String vendorRaw,
			@Param("productRaw") String productRaw, @Param("note") String note, @Param("actorId") UUID actorId,
			@Param("vendorName") String vendorName, @Param("productName") String productName,
			@Param("categoryCode") String categoryCode, @Param("versionScheme") String versionScheme,
			@Param("omittedComponent") String omittedComponent, @Param("cpe") String cpe, @Param("purl") String purl);

	long countRequests(@Param("status") String status);

	List<RequestRow> selectRequests(@Param("status") String status, @Param("limit") int limit,
			@Param("offset") long offset);

	RequestRow selectRequest(@Param("id") UUID id);

	/** 같은 판·같은 원문 이름의 처리 전 요청(중복 요청 방지). 없으면 null. */
	UUID selectPendingRequest(@Param("revisionId") UUID revisionId, @Param("vendorRaw") String vendorRaw,
			@Param("productRaw") String productRaw);

	int resolveRequest(@Param("id") UUID id, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("status") String status, @Param("productId") UUID productId, @Param("resolveNote") String resolveNote,
			@Param("actorId") UUID actorId);

}
