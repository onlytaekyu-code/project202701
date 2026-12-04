package com.security.web.api.product;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.security.common.api.PageResponse;
import com.security.web.product.ProductModels.AliasCommand;
import com.security.web.product.ProductModels.AliasView;
import com.security.web.product.ProductModels.CategoryView;
import com.security.web.product.ProductModels.LookupItem;
import com.security.web.product.ProductModels.ProductCommand;
import com.security.web.product.ProductModels.ProductDetail;
import com.security.web.product.ProductModels.ProductView;
import com.security.web.product.ProductModels.RequestView;
import com.security.web.product.ProductModels.ResolveCommand;
import com.security.web.product.ProductModels.SchemeImpact;
import com.security.web.product.ProductRules.ProductInput;
import com.security.web.product.ProductService;
import com.security.web.security.ActorContext;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 표준 제품·제품 별칭·제품 등록 요청 API(sub01 SCR-17, DEV-02-04-01, D-047-6, D-050, D-052-7).
 * <ul>
 * <li>작업자 이상: GET /api/v1/product-categories, GET /api/v1/products?q= (사용 중 표준 제품 검색, 최대 20건)</li>
 * <li>관리자(/api/v1/admin/** URL 인가 + 서비스 메서드 보안): 표준 제품 목록·상세·등록·수정·상태, 버전 규칙 변경 영향,
 * 별칭 목록·등록·상태, 등록 요청 목록·처리</li>
 * </ul>
 * 등록 요청 만들기는 공지 판 확인이 필요하므로 공지 편집 API(POST /api/v1/advisory-revisions/{id}/product-requests)에 있다.
 */
@RestController
@Validated
public class ProductApiController {

	private final ProductService productService;

	public ProductApiController(ProductService productService) {
		this.productService = productService;
	}

	// ------------------------------------------------------------------ 작업자 이상

	@GetMapping("/api/v1/product-categories")
	public List<CategoryView> categories() {
		return productService.categories();
	}

	@GetMapping("/api/v1/products")
	public List<LookupItem> lookup(@RequestParam(name = "q", required = false) @Size(max = 200) String q) {
		return productService.lookup(q);
	}

	// ------------------------------------------------------------------ 관리자: 표준 제품

	@GetMapping("/api/v1/admin/products")
	public PageResponse<ProductView> list(@RequestParam(name = "q", required = false) @Size(max = 200) String q,
			@RequestParam(name = "categoryCode", required = false) @Size(max = 40) String categoryCode,
			@RequestParam(name = "status", required = false) @Size(max = 20) String status,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return productService.search(q, categoryCode, status, page, size);
	}

	@GetMapping("/api/v1/admin/products/{id}")
	public ProductDetail detail(@PathVariable("id") UUID id) {
		return productService.detail(id);
	}

	@GetMapping("/api/v1/admin/products/{id}/impact")
	public SchemeImpact impact(@PathVariable("id") UUID id,
			@RequestParam(name = "versionScheme", required = false) @Size(max = 40) String versionScheme) {
		return productService.impact(id, versionScheme);
	}

	/**
	 * @param expectedRowVersion 수정할 때 화면이 읽은 row_version(등록은 비움)
	 * @param reason             버전 규칙 변경 사유(효력 있는 승인 규칙이 있으면 필수)
	 */
	public record ProductRequest(@Size(max = 300) String vendorName, @Size(max = 300) String productName,
			@Size(max = 40) String categoryCode, @Size(max = 40) String versionScheme,
			@Size(max = 40) String omittedComponent, @Size(max = 600) String cpe, @Size(max = 600) String purl,
			@PositiveOrZero Integer expectedRowVersion, @Size(max = 1500) String reason) {

		ProductCommand toCommand() {
			return new ProductCommand(new ProductInput(vendorName, productName, categoryCode, versionScheme,
					omittedComponent, cpe, purl), expectedRowVersion, reason);
		}
	}

	@PostMapping("/api/v1/admin/products")
	@ResponseStatus(HttpStatus.CREATED)
	public ProductView create(@Valid @RequestBody ProductRequest body, HttpServletRequest request) {
		return productService.create(body.toCommand(), ActorContext.from(request));
	}

	@PutMapping("/api/v1/admin/products/{id}")
	public ProductView update(@PathVariable("id") UUID id, @Valid @RequestBody ProductRequest body,
			HttpServletRequest request) {
		return productService.update(id, body.toCommand(), ActorContext.from(request));
	}

	public record StatusRequest(@Size(max = 20) String status, @PositiveOrZero Integer expectedRowVersion) {
	}

	@PostMapping("/api/v1/admin/products/{id}/status")
	public ProductView changeStatus(@PathVariable("id") UUID id, @Valid @RequestBody StatusRequest body,
			HttpServletRequest request) {
		return productService.changeStatus(id, body.status(), body.expectedRowVersion(), ActorContext.from(request));
	}

	// ------------------------------------------------------------------ 관리자: 별칭

	@GetMapping("/api/v1/admin/product-aliases")
	public PageResponse<AliasView> aliases(@RequestParam(name = "productId", required = false) UUID productId,
			@RequestParam(name = "q", required = false) @Size(max = 200) String q,
			@RequestParam(name = "status", required = false) @Size(max = 20) String status,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return productService.searchAliases(productId, q, status, page, size);
	}

	public record AliasRequest(UUID productId, @Size(max = 300) String vendorAlias,
			@Size(max = 300) String productAlias, boolean confirmConflict) {
	}

	@PostMapping("/api/v1/admin/product-aliases")
	@ResponseStatus(HttpStatus.CREATED)
	public AliasView createAlias(@Valid @RequestBody AliasRequest body, HttpServletRequest request) {
		return productService.createAlias(new AliasCommand(body.productId(), body.vendorAlias(), body.productAlias(),
				body.confirmConflict()), ActorContext.from(request));
	}

	@PostMapping("/api/v1/admin/product-aliases/{id}/status")
	public AliasView changeAliasStatus(@PathVariable("id") UUID id, @Valid @RequestBody StatusRequest body,
			HttpServletRequest request) {
		return productService.changeAliasStatus(id, body.status(), body.expectedRowVersion(),
				ActorContext.from(request));
	}

	// ------------------------------------------------------------------ 관리자: 등록 요청

	@GetMapping("/api/v1/admin/product-requests")
	public PageResponse<RequestView> requests(@RequestParam(name = "status", required = false) @Size(max = 20) String status,
			@RequestParam(name = "page", required = false) Integer page,
			@RequestParam(name = "size", required = false) Integer size) {
		return productService.searchRequests(status, page, size);
	}

	public record PendingCount(long count) {
	}

	@GetMapping("/api/v1/admin/product-requests/pending-count")
	public PendingCount pendingCount() {
		return new PendingCount(productService.pendingRequestCount());
	}

	/**
	 * 등록 요청 처리(D-062). action CREATE는 vendorName~purl로 표준 제품을 새로 등록하고, LINK는 productId에 연결하며,
	 * REJECT는 note(사유) 필수. 편집본 연결은 작업자가 편집 탭에서 한다.
	 */
	public record ResolveRequest(@Size(max = 20) String action, UUID productId, @Size(max = 300) String vendorName,
			@Size(max = 300) String productName, @Size(max = 40) String categoryCode,
			@Size(max = 40) String versionScheme, @Size(max = 40) String omittedComponent, @Size(max = 600) String cpe,
			@Size(max = 600) String purl, @Size(max = 1500) String note, boolean addAlias,
			@PositiveOrZero Integer expectedRowVersion) {

		ResolveCommand toCommand() {
			ProductInput input = "CREATE".equals(action) ? new ProductInput(vendorName, productName, categoryCode,
					versionScheme, omittedComponent, cpe, purl) : null;
			return new ResolveCommand(action, productId, input, note, addAlias, expectedRowVersion);
		}
	}

	@PostMapping("/api/v1/admin/product-requests/{id}/resolve")
	public RequestView resolve(@PathVariable("id") UUID id, @Valid @RequestBody ResolveRequest body,
			HttpServletRequest request) {
		return productService.resolveRequest(id, body.toCommand(), ActorContext.from(request));
	}

}
