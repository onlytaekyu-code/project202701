package com.security.web.product;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.api.PageResponse;
import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.product.ProductMapper;
import com.security.persistence.product.ProductRows.AliasRow;
import com.security.persistence.product.ProductRows.CategoryRow;
import com.security.persistence.product.ProductRows.MatchRow;
import com.security.persistence.product.ProductRows.ProductRow;
import com.security.persistence.product.ProductRows.RequestRow;
import com.security.persistence.product.ProductRows.RuleValueRow;
import com.security.persistence.sql.LikePatterns;
import com.security.persistence.type.JsonbValue;
import com.security.web.product.ProductModels.AliasCommand;
import com.security.web.product.ProductModels.AliasView;
import com.security.web.product.ProductModels.CategoryView;
import com.security.web.product.ProductModels.HistoryView;
import com.security.web.product.ProductModels.LookupItem;
import com.security.web.product.ProductModels.MatchView;
import com.security.web.product.ProductModels.ProductCommand;
import com.security.web.product.ProductModels.ProductDetail;
import com.security.web.product.ProductModels.ProductView;
import com.security.web.product.ProductModels.RequestView;
import com.security.web.product.ProductModels.ResolveCommand;
import com.security.web.product.ProductModels.SchemeImpact;
import com.security.web.product.ProductRules.ProductInput;
import com.security.web.security.ActorContext;
import com.security.web.support.PageRules;

import tools.jackson.databind.json.JsonMapper;

/**
 * 표준 제품·제품 별칭·제품 등록 요청(sub01 SCR-17, DEV-02-04-01, D-047-6·9, D-050, D-052-7).
 * <ul>
 * <li>표준 제품·별칭 등록·변경과 등록 요청 처리는 관리자만, 제품 검색과 등록 요청은 작업자 이상(D-047-6).</li>
 * <li>고유 키는 정규화한 제조사명+제품명. 같은 키가 있으면 409 DUPLICATE_RESOURCE(자동 병합하지 않음).</li>
 * <li>버전 규칙(비교 방식·생략 자리 처리) 변경: 효력 있는 승인 규칙이 있으면 사유 필수, 새 형식에 맞지 않는 규칙은 "재검토 필요"로
 * 표시한다. 과거 점검 결과는 바꾸지 않는다(D-047-9).</li>
 * <li>같은 별칭이 다른 표준 제품에도 있으면 확인을 받고 등록한다. 편집본에서는 자동으로 고르지 않는다(D-050-3).</li>
 * <li>변경마다 이력(product_master_history)과 감사를 같은 트랜잭션에 남긴다.</li>
 * </ul>
 */
@Service
public class ProductService {

	static final int LOOKUP_LIMIT = 20;
	static final int HISTORY_LIMIT = 50;
	static final Set<String> STATUSES = Set.of("ACTIVE", "INACTIVE");
	static final Set<String> REQUEST_STATUSES = Set.of("PENDING", "REGISTERED", "REJECTED");

	private final ProductMapper productMapper;
	private final UploadBatchMapper uploadBatchMapper;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	public ProductService(ProductMapper productMapper, UploadBatchMapper uploadBatchMapper, AuditService auditService,
			JsonMapper jsonMapper) {
		this.productMapper = productMapper;
		this.uploadBatchMapper = uploadBatchMapper;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	// ------------------------------------------------------------------ 분류·조회

	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional(readOnly = true)
	public List<CategoryView> categories() {
		return productMapper.selectCategories().stream()
				.map(row -> new CategoryView(row.code, row.label, row.active))
				.toList();
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public PageResponse<ProductView> search(String q, String categoryCode, String status, Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String text = PageRules.text(q, "q", errors);
		String category = PageRules.oneOf(categoryCode, categoryCodes(false), "categoryCode", errors);
		String state = PageRules.oneOf(status, STATUSES, "status", errors);
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		requireNoErrors(errors, "product query rejected");
		String pattern = text == null ? null : LikePatterns.contains(text);
		long total = productMapper.countProducts(pattern, category, state);
		List<ProductView> items = productMapper.selectProducts(pattern, category, state, pageSize,
				(long) pageNo * pageSize).stream().map(ProductService::toView).toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public ProductDetail detail(UUID id) {
		ProductRow row = requireProduct(id);
		List<HistoryView> history = productMapper.selectHistory(id, HISTORY_LIMIT).stream()
				.map(h -> new HistoryView(h.id, h.changeType, h.beforeValue == null ? null : h.beforeValue.json(),
						h.afterValue == null ? null : h.afterValue.json(), h.reason, h.affectedRuleCount,
						h.rereviewRuleCount, h.changedByLogin, h.changedAt))
				.toList();
		return new ProductDetail(toView(row), history);
	}

	/** 작업자용 표준 제품 검색(사용 중만, 이름·별칭 부분 일치, 최대 20건). */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional(readOnly = true)
	public List<LookupItem> lookup(String q) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String text = PageRules.text(q, "q", errors);
		requireNoErrors(errors, "product lookup rejected");
		if (text == null) {
			return List.of();
		}
		return productMapper.lookupProducts(LikePatterns.contains(text), LOOKUP_LIMIT).stream()
				.map(row -> new LookupItem(row.id, row.vendorName, row.productName, row.versionScheme, row.matchedBy))
				.toList();
	}

	/**
	 * 원문 이름과 정확히 맞는 표준 제품(정규화 값, 표준 제품명 또는 사용 중 별칭). 상태 포함.
	 * 서비스 내부와 편집 화면 안내에 쓴다. 권한은 호출하는 서비스가 확인한다.
	 */
	public List<MatchView> matches(String vendorRaw, String productRaw) {
		String productNorm = ProductNames.normalize(productRaw);
		if (productNorm.isEmpty()) {
			return List.of();
		}
		Map<UUID, MatchView> unique = new LinkedHashMap<>();
		for (MatchRow row : productMapper.selectMatches(ProductNames.normalize(vendorRaw), productNorm)) {
			unique.putIfAbsent(row.id, new MatchView(row.id, row.vendorName, row.productName, row.status, row.matchedBy));
		}
		return List.copyOf(unique.values());
	}

	/** 사용 중 표준 제품 하나로만 맞으면 그 ID, 없거나 여럿이면 null(자동으로 고르지 않음, D-050-3). */
	public UUID uniqueActiveMatch(String vendorRaw, String productRaw) {
		List<UUID> active = matches(vendorRaw, productRaw).stream()
				.filter(m -> "ACTIVE".equals(m.status()))
				.map(MatchView::id)
				.toList();
		return active.size() == 1 ? active.get(0) : null;
	}

	/** 여러 표준 제품의 버전 규칙·상태(승인 검사용). 권한은 호출하는 서비스가 확인한다. */
	public Map<UUID, ProductRow> productsByIds(Collection<UUID> ids) {
		Map<UUID, ProductRow> result = new HashMap<>();
		if (ids.isEmpty()) {
			return result;
		}
		for (ProductRow row : productMapper.selectProductsByIds(new LinkedHashSet<>(ids))) {
			result.put(row.id, row);
		}
		return result;
	}

	// ------------------------------------------------------------------ 표준 제품 변경

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public ProductView create(ProductCommand command, ActorContext actor) {
		return toView(productMapper.selectProduct(insertProduct(command.input(), actor)));
	}

	/** 표준 제품 등록(입력 검사, 이름 잠금, 중복 409, 이력·감사). 관리자 등록과 등록 요청 승인이 같이 쓴다. */
	private UUID insertProduct(ProductInput raw, ActorContext actor) {
		ProductInput input = ProductRules.clean(raw);
		requireNoErrors(ProductRules.errors(input, categoryCodes(true)), "product rejected");
		String vendorNorm = ProductNames.normalize(input.vendorName());
		String productNorm = ProductNames.normalize(input.productName());
		uploadBatchMapper.lockTransaction(nameLockKey(vendorNorm, productNorm));
		if (productMapper.selectProductByNorm(vendorNorm, productNorm, null) != null) {
			throw duplicateName();
		}
		UUID id = productMapper.insertProduct(input.vendorName(), input.productName(), vendorNorm, productNorm,
				input.categoryCode(), input.versionScheme(), input.omittedComponent(), input.cpe(), input.purl(),
				actor.userId());
		productMapper.insertHistory(id, "CREATE", null, snapshot(input), null, 0, 0, actor.userId());
		audit(actor, AuditAction.PRODUCT_CREATE, AuditObjectType.PRODUCT, id, AuditDetail.builder()
				.put("versionScheme", input.versionScheme())
				.put("categoryCode", input.categoryCode())
				.build());
		return id;
	}

	/** 버전 규칙을 바꿀 때 영향받는 효력 있는 승인 규칙 수(화면 확인용). */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public SchemeImpact impact(UUID id, String versionScheme) {
		requireProduct(id);
		return impactOf(productMapper.selectActiveRuleValues(id), versionScheme).impact();
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public ProductView update(UUID id, ProductCommand command, ActorContext actor) {
		ProductInput input = ProductRules.clean(command.input());
		List<FieldErrorItem> errors = new ArrayList<>(ProductRules.errors(input, categoryCodes(true)));
		String reason = ProductRules.strip(command.reason());
		if (reason != null && reason.length() > ProductRules.MAX_REASON) {
			errors.add(new FieldErrorItem("reason", "TOO_LONG", "1000자 이내로 입력해 주세요."));
		}
		requireNoErrors(errors, "product rejected");
		String vendorNorm = ProductNames.normalize(input.vendorName());
		String productNorm = ProductNames.normalize(input.productName());
		uploadBatchMapper.lockTransaction(nameLockKey(vendorNorm, productNorm));
		ProductRow current = productMapper.selectProductForUpdate(id);
		if (current == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "product");
		}
		requireRowVersion(command.expectedRowVersion(), current.rowVersion);
		if (productMapper.selectProductByNorm(vendorNorm, productNorm, id) != null) {
			throw duplicateName();
		}
		boolean schemeChanged = ProductRules.schemeChanged(current.versionScheme, current.omittedComponent,
				input.versionScheme(), input.omittedComponent());
		Impact impact = schemeChanged ? impactOf(productMapper.selectActiveRuleValues(id), input.versionScheme())
				: Impact.NONE;
		if (schemeChanged && impact.affected() > 0 && reason == null) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "scheme change reason missing",
					List.of(new FieldErrorItem("reason", "REQUIRED",
							"승인 규칙이 있는 제품의 버전 규칙을 바꾸려면 사유를 입력해 주세요.")));
		}
		if (productMapper.updateProduct(id, command.expectedRowVersion(), input.vendorName(), input.productName(),
				vendorNorm, productNorm, input.categoryCode(), input.versionScheme(), input.omittedComponent(),
				input.cpe(), input.purl(), actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "product update lost");
		}
		int rereview = impact.unfit().isEmpty() ? 0 : productMapper.markRereview(impact.unfit());
		ProductInput before = new ProductInput(current.vendorName, current.productName, current.categoryCode,
				current.versionScheme, current.omittedComponent, current.cpe, current.purl);
		productMapper.insertHistory(id, schemeChanged ? "SCHEME_CHANGE" : "UPDATE", snapshot(before), snapshot(input),
				reason, impact.affected(), rereview, actor.userId());
		audit(actor, AuditAction.PRODUCT_UPDATE, AuditObjectType.PRODUCT, id, AuditDetail.builder()
				.put("schemeChanged", schemeChanged)
				.put("versionScheme", input.versionScheme())
				.put("affectedRules", impact.affected())
				.put("rereviewRules", rereview)
				.build());
		return toView(productMapper.selectProduct(id));
	}

	/** 사용 중지·다시 사용. 사용 중지한 제품은 새 편집본에 연결할 수 없고, 기존 승인 규칙은 그대로다. */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public ProductView changeStatus(UUID id, String status, Integer expectedRowVersion, ActorContext actor) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String target = PageRules.oneOf(status, STATUSES, "status", errors);
		if (target == null && errors.isEmpty()) {
			errors.add(new FieldErrorItem("status", "REQUIRED", "상태를 고르세요."));
		}
		requireNoErrors(errors, "product status rejected");
		ProductRow current = productMapper.selectProductForUpdate(id);
		if (current == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "product");
		}
		requireRowVersion(expectedRowVersion, current.rowVersion);
		if (target.equals(current.status)) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "status unchanged");
		}
		if (productMapper.updateProductStatus(id, expectedRowVersion, target, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "product status update lost");
		}
		productMapper.insertHistory(id, "STATUS", json(Map.of("status", current.status)),
				json(Map.of("status", target)), null, 0, 0, actor.userId());
		audit(actor, AuditAction.PRODUCT_STATUS_CHANGE, AuditObjectType.PRODUCT, id,
				AuditDetail.builder().put("status", target).build());
		return toView(productMapper.selectProduct(id));
	}

	// ------------------------------------------------------------------ 별칭

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public PageResponse<AliasView> searchAliases(UUID productId, String q, String status, Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String text = PageRules.text(q, "q", errors);
		String state = PageRules.oneOf(status, STATUSES, "status", errors);
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		requireNoErrors(errors, "alias query rejected");
		String pattern = text == null ? null : LikePatterns.contains(text);
		long total = productMapper.countAliases(productId, pattern, state);
		List<AliasView> items = productMapper.selectAliases(productId, pattern, state, pageSize,
				(long) pageNo * pageSize).stream().map(ProductService::toAlias).toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public AliasView createAlias(AliasCommand command, ActorContext actor) {
		return toAlias(productMapper.selectAlias(addAlias(command.productId(), command.vendorAlias(),
				command.productAlias(), command.confirmConflict(), actor)));
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public AliasView changeAliasStatus(UUID id, String status, Integer expectedRowVersion, ActorContext actor) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String target = PageRules.oneOf(status, STATUSES, "status", errors);
		if (target == null && errors.isEmpty()) {
			errors.add(new FieldErrorItem("status", "REQUIRED", "상태를 고르세요."));
		}
		requireNoErrors(errors, "alias status rejected");
		AliasRow current = productMapper.selectAlias(id);
		if (current == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "alias");
		}
		requireRowVersion(expectedRowVersion, current.rowVersion);
		if (target.equals(current.status)) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "alias status unchanged");
		}
		if (productMapper.updateAliasStatus(id, expectedRowVersion, target, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "alias status update lost");
		}
		audit(actor, AuditAction.PRODUCT_ALIAS_STATUS_CHANGE, AuditObjectType.PRODUCT_ALIAS, id,
				AuditDetail.builder().put("status", target).put("productId", current.productId).build());
		return toAlias(productMapper.selectAlias(id));
	}

	/**
	 * 별칭을 등록한다. 같은 제품에 같은 별칭이 이미 있으면 409, 다른 사용 중 표준 제품에 같은 별칭(또는 같은 표준 제품명)이 있으면
	 * 확인이 없을 때 409 CONFIRMATION_REQUIRED(ALIAS_CONFLICT).
	 */
	private UUID addAlias(UUID productId, String vendorAliasRaw, String productAliasRaw, boolean confirmConflict,
			ActorContext actor) {
		String vendorAlias = ProductNames.display(vendorAliasRaw);
		String productAlias = ProductNames.display(productAliasRaw);
		List<FieldErrorItem> errors = new ArrayList<>(ProductRules.aliasErrors(vendorAlias, productAlias));
		if (productId == null) {
			errors.add(new FieldErrorItem("productId", "REQUIRED", "표준 제품을 고르세요."));
		}
		requireNoErrors(errors, "alias rejected");
		ProductRow product = productMapper.selectProductForUpdate(productId);
		if (product == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "product");
		}
		if (!"ACTIVE".equals(product.status)) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "product inactive");
		}
		String vendorNorm = ProductNames.normalize(vendorAlias);
		String productNorm = ProductNames.normalize(productAlias);
		if (productMapper.selectAliasByNorm(productId, vendorNorm, productNorm) != null) {
			throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "duplicate alias",
					List.of(new FieldErrorItem("productAlias", "DUPLICATE", "이 표준 제품에 같은 별칭이 이미 있습니다(사용 중지 포함).")));
		}
		long others = matches(vendorAlias, productAlias).stream()
				.filter(m -> "ACTIVE".equals(m.status()) && !m.id().equals(productId))
				.count();
		if (others > 0 && !confirmConflict) {
			throw new BusinessException(ErrorCode.CONFIRMATION_REQUIRED, "alias conflict",
					List.of(new FieldErrorItem("productAlias", "ALIAS_CONFLICT",
							"같은 이름이 다른 표준 제품에도 있습니다. 등록하면 편집 화면에서 자동으로 고르지 않고 확인 필요로 표시합니다.")));
		}
		UUID id = productMapper.insertAlias(productId, vendorAlias == null ? "" : vendorAlias, productAlias, vendorNorm,
				productNorm, actor.userId());
		audit(actor, AuditAction.PRODUCT_ALIAS_CREATE, AuditObjectType.PRODUCT_ALIAS, id, AuditDetail.builder()
				.put("productId", productId)
				.put("conflicts", others)
				.build());
		return id;
	}

	// ------------------------------------------------------------------ 등록 요청

	/**
	 * 작업자의 제품 등록 요청(D-047-6, D-062). 등록할 표준 제품 필수 정보를 함께 받아 표준 제품 등록과 같은 규칙으로 검사한다.
	 * 같은 이름의 표준 제품이 이미 있으면 409(검색해 연결). 같은 판·같은 원문 이름의 처리 전 요청이 있으면 그 요청을 돌려준다(멱등).
	 *
	 * @param revisionId 요청한 공지 판(없을 수 있음). 존재 확인은 호출 측(공지 서비스)이 한다
	 * @param proposal   등록할 표준 제품(필수)
	 * @return 요청 ID와 새로 만들었는지
	 */
	@PreAuthorize("hasRole('OPERATOR')")
	@Transactional
	public RequestCreated createRequest(UUID revisionId, String vendorRaw, String productRaw, ProductInput proposal,
			String note, ActorContext actor) {
		String vendor = ProductNames.display(vendorRaw);
		String product = ProductNames.display(productRaw);
		String memo = ProductRules.strip(note);
		List<FieldErrorItem> errors = new ArrayList<>();
		if (vendor != null && vendor.length() > ProductRules.MAX_NAME) {
			errors.add(new FieldErrorItem("vendorRaw", "TOO_LONG", "200자 이내로 입력해 주세요."));
		}
		if (product == null) {
			errors.add(new FieldErrorItem("productRaw", "REQUIRED", "제품명을 입력해 주세요."));
		} else if (product.length() > ProductRules.MAX_NAME) {
			errors.add(new FieldErrorItem("productRaw", "TOO_LONG", "200자 이내로 입력해 주세요."));
		}
		if (memo != null && memo.length() > ProductRules.MAX_REASON) {
			errors.add(new FieldErrorItem("note", "TOO_LONG", "1000자 이내로 입력해 주세요."));
		}
		ProductInput input = ProductRules.clean(proposal == null
				? new ProductInput(null, null, null, null, null, null, null) : proposal);
		errors.addAll(ProductRules.errors(input, categoryCodes(true)));
		requireNoErrors(errors, "product request rejected");
		uploadBatchMapper.lockTransaction("product-request:" + revisionId + ":" + ProductNames.normalize(product));
		UUID existing = productMapper.selectPendingRequest(revisionId, vendor, product);
		if (existing != null) {
			return new RequestCreated(existing, false);
		}
		if (productMapper.selectProductByNorm(ProductNames.normalize(input.vendorName()),
				ProductNames.normalize(input.productName()), null) != null) {
			throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "product already exists",
					List.of(new FieldErrorItem("productName", "DUPLICATE",
							"같은 제조사·제품명의 표준 제품이 이미 있습니다. 표준 제품 검색에서 골라 연결해 주세요.")));
		}
		UUID id = productMapper.insertRequest(revisionId, vendor, product, memo, actor.userId(), input.vendorName(),
				input.productName(), input.categoryCode(), input.versionScheme(), input.omittedComponent(), input.cpe(),
				input.purl());
		audit(actor, AuditAction.PRODUCT_REQUEST_CREATE, AuditObjectType.PRODUCT_REQUEST, id,
				AuditDetail.builder().put("revisionId", revisionId).build());
		return new RequestCreated(id, true);
	}

	public record RequestCreated(UUID id, boolean created) {
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public PageResponse<RequestView> searchRequests(String status, Integer page, Integer size) {
		List<FieldErrorItem> errors = new ArrayList<>();
		String state = PageRules.oneOf(status, REQUEST_STATUSES, "status", errors);
		int pageNo = PageRules.page(page, errors);
		int pageSize = PageRules.size(size, errors);
		requireNoErrors(errors, "request query rejected");
		long total = productMapper.countRequests(state);
		List<RequestView> items = productMapper.selectRequests(state, pageSize, (long) pageNo * pageSize).stream()
				.map(ProductService::toRequest).toList();
		return new PageResponse<>(items, total, pageNo, pageSize, uploadBatchMapper.selectNow());
	}

	/** 처리 전 요청 수(설정 화면 탭 표시). */
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional(readOnly = true)
	public long pendingRequestCount() {
		return productMapper.countRequests("PENDING");
	}

	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	public RequestView resolveRequest(UUID id, ResolveCommand command, ActorContext actor) {
		RequestRow request = productMapper.selectRequest(id);
		if (request == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "product request");
		}
		requireRowVersion(command.expectedRowVersion(), request.rowVersion);
		if (!"PENDING".equals(request.status)) {
			throw new BusinessException(ErrorCode.STATE_CONFLICT, "request already resolved");
		}
		String note = ProductRules.strip(command.note());
		List<FieldErrorItem> errors = new ArrayList<>();
		if (note != null && note.length() > ProductRules.MAX_REASON) {
			errors.add(new FieldErrorItem("note", "TOO_LONG", "1000자 이내로 입력해 주세요."));
		}
		String action = command.action();
		boolean create = "CREATE".equals(action);
		boolean link = "LINK".equals(action);
		if (!create && !link && !"REJECT".equals(action)) {
			errors.add(new FieldErrorItem("action", "NOT_ALLOWED", "처리 방법을 고르세요."));
		} else if (link && command.productId() == null) {
			errors.add(new FieldErrorItem("productId", "REQUIRED", "연결할 표준 제품을 고르세요."));
		} else if (create && command.input() == null) {
			errors.add(new FieldErrorItem("productName", "REQUIRED", "등록할 표준 제품 정보를 입력해 주세요."));
		} else if ("REJECT".equals(action) && note == null) {
			errors.add(new FieldErrorItem("note", "REQUIRED", "반려 사유를 입력해 주세요."));
		}
		requireNoErrors(errors, "request resolution rejected");
		UUID productId = null;
		if (create) {
			// 요청 제안 값(관리자가 고친 값)으로 표준 제품을 바로 등록한다. 같은 이름이 있으면 409(기존 제품 연결로 처리).
			productId = insertProduct(command.input(), actor);
		} else if (link) {
			ProductRow product = productMapper.selectProduct(command.productId());
			if (product == null || !"ACTIVE".equals(product.status)) {
				throw new BusinessException(ErrorCode.VALIDATION_FAILED, "product not active",
						List.of(new FieldErrorItem("productId", "INACTIVE", "사용 중인 표준 제품을 고르세요.")));
			}
			productId = product.id;
		}
		if (productId != null && command.addAlias()) {
			ProductRow product = productMapper.selectProduct(productId);
			if (!ProductRules.sameName(request.vendorRaw, request.productRaw, product.vendorName, product.productName)
					&& productMapper.selectAliasByNorm(productId, ProductNames.normalize(request.vendorRaw),
							ProductNames.normalize(request.productRaw)) == null) {
				// 요청 원문 이름을 별칭으로 등록한다. 다른 제품과 겹치면 관리자가 이 처리에서 확인한 것으로 본다.
				addAlias(productId, request.vendorRaw, request.productRaw, true, actor);
			}
		}
		if (productMapper.resolveRequest(id, command.expectedRowVersion(), productId != null ? "REGISTERED" : "REJECTED",
				productId, note, actor.userId()) != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "request resolution lost");
		}
		audit(actor, AuditAction.PRODUCT_REQUEST_RESOLVE, AuditObjectType.PRODUCT_REQUEST, id, AuditDetail.builder()
				.put("action", action)
				.put("productId", productId)
				.build());
		return toRequest(productMapper.selectRequest(id));
	}

	// ------------------------------------------------------------------ 내부

	/** 버전 규칙 변경 영향: 효력 있는 승인 규칙 행 수와 새 형식에 맞지 않는 행. */
	record Impact(int affected, Set<UUID> unfit) {

		static final Impact NONE = new Impact(0, Set.of());

		SchemeImpact impact() {
			return new SchemeImpact(affected, unfit.size());
		}
	}

	static Impact impactOf(List<RuleValueRow> rows, String newScheme) {
		Map<UUID, List<String>> values = new LinkedHashMap<>();
		for (RuleValueRow row : rows) {
			List<String> list = values.computeIfAbsent(row.affectedProductId, key -> new ArrayList<>());
			list.add(row.lowerBound);
			list.add(row.upperBound);
			list.add(row.exactVersion);
			list.add(row.branch);
		}
		Set<UUID> unfit = new HashSet<>();
		values.forEach((id, list) -> {
			if (!ProductRules.fits(newScheme, list)) {
				unfit.add(id);
			}
		});
		return new Impact(values.size(), unfit);
	}

	private ProductRow requireProduct(UUID id) {
		ProductRow row = productMapper.selectProduct(id);
		if (row == null) {
			throw new BusinessException(ErrorCode.NOT_FOUND, "product");
		}
		return row;
	}

	private Set<String> categoryCodes(boolean activeOnly) {
		Set<String> codes = new HashSet<>();
		for (CategoryRow row : productMapper.selectCategories()) {
			if (!activeOnly || row.active) {
				codes.add(row.code);
			}
		}
		return codes;
	}

	/** 같은 정규화 이름의 동시 등록을 직렬화한다. 유일 제약(uq_product_master_name)이 최종 확인한다. */
	private static String nameLockKey(String vendorNorm, String productNorm) {
		return "product-name:" + vendorNorm + "\u001f" + productNorm;
	}

	private static BusinessException duplicateName() {
		return new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "duplicate product name",
				List.of(new FieldErrorItem("productName", "DUPLICATE", "같은 제조사·제품명(또는 별칭)이 이미 있습니다.")));
	}

	private static void requireRowVersion(Integer expected, int actual) {
		if (expected == null || expected != actual) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "row version mismatch");
		}
	}

	private static void requireNoErrors(List<FieldErrorItem> errors, String logDetail) {
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, logDetail, errors);
		}
	}

	private JsonbValue snapshot(ProductInput input) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("vendorName", input.vendorName());
		map.put("productName", input.productName());
		map.put("categoryCode", input.categoryCode());
		map.put("versionScheme", input.versionScheme());
		map.put("omittedComponent", input.omittedComponent());
		map.put("cpe", input.cpe());
		map.put("purl", input.purl());
		return json(map);
	}

	private JsonbValue json(Map<String, ?> map) {
		return new JsonbValue(jsonMapper.writeValueAsString(map));
	}

	private void audit(ActorContext actor, AuditAction action, AuditObjectType type, UUID id, AuditDetail detail) {
		auditService.record(actor.audit(AuditEntry.builder(action, type, AuditOutcome.SUCCESS))
				.objectId(id)
				.detail(detail)
				.build());
	}

	static ProductView toView(ProductRow row) {
		return new ProductView(row.id, row.vendorName, row.productName, row.categoryCode, row.categoryLabel,
				row.versionScheme, row.omittedComponent, row.cpe, row.purl, row.status, row.rowVersion, row.updatedAt,
				row.updatedByLogin, row.aliasCount, row.ruleCount);
	}

	private static AliasView toAlias(AliasRow row) {
		return new AliasView(row.id, row.productId, row.productVendorName + " " + row.productName, row.productStatus,
				row.vendorAlias, row.productAlias, row.status, row.rowVersion, row.updatedAt, row.updatedByLogin,
				row.conflictCount);
	}

	private static RequestView toRequest(RequestRow row) {
		ProductInput proposal = new ProductInput(row.vendorName, row.productName, row.categoryCode, row.versionScheme,
				row.omittedComponent, row.cpe, row.purl);
		return new RequestView(row.id, row.revisionId, row.receiptId, row.reportMonth, row.rowNo, row.vendorRaw,
				row.productRaw, row.note, row.status, row.productId, row.productLabel, row.resolveNote,
				row.requestedByLogin, row.requestedAt, row.resolvedByLogin, row.resolvedAt, row.rowVersion,
				ProductRules.isEmpty(proposal) ? null : proposal, row.categoryLabel);
	}

}
