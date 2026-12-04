package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.AdvisoryReviewModels.CandidateView;
import com.security.web.advisory.AdvisoryReviewModels.ConditionView;
import com.security.web.advisory.AdvisoryReviewModels.CveView;
import com.security.web.advisory.DraftModels.ApprovalContext;
import com.security.web.advisory.DraftModels.DraftCondition;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.advisory.DraftModels.DraftCve;
import com.security.web.advisory.DraftModels.DraftProduct;
import com.security.web.advisory.DraftModels.ProductRef;

/**
 * 편집본 만들기·저장 검사·승인 조건·조건 서명(SCR-04 편집, D-047-7, D-049, D-052). 데이터는 가상 값이다.
 */
class DraftRulesTest {

	private static final UUID NUMERIC = UUID.fromString("00000000-0000-7000-8000-000000000001");
	private static final UUID VENDOR = UUID.fromString("00000000-0000-7000-8000-000000000002");
	private static final UUID INACTIVE = UUID.fromString("00000000-0000-7000-8000-000000000003");
	private static final Map<UUID, ProductRef> PRODUCTS = Map.of(
			NUMERIC, new ProductRef(NUMERIC, "NUMERIC_DOTTED", true),
			VENDOR, new ProductRef(VENDOR, "VENDOR_DEFINED", true),
			INACTIVE, new ProductRef(INACTIVE, "NUMERIC_DOTTED", false));

	// ------------------------------------------------------------------ 도우미

	private static DraftCondition range(String lower, boolean li, String upper, boolean ui) {
		return new DraftCondition("RANGE", lower, li, upper, ui, null, null, null, List.of(), false);
	}

	private static DraftCondition exact(String value) {
		return new DraftCondition("EXACT", null, false, null, false, value, null, null, List.of(), false);
	}

	private static DraftProduct product(UUID productId, List<String> cves, List<DraftCondition> conditions) {
		return new DraftProduct(1, productId, "Example", "Sample Server", cves, null, false, null, null, 3, null,
				conditions);
	}

	private static DraftCve cve(String id) {
		return new DraftCve(id, DraftModels.ORIGIN_EXTRACTED, false, null);
	}

	private static ApprovalContext context(String reviewNote) {
		return new ApprovalContext(false, false, null, reviewNote, PRODUCTS);
	}

	private static List<String> codes(List<FieldErrorItem> errors) {
		return errors.stream().map(e -> e.field() + ":" + e.code()).toList();
	}

	// ------------------------------------------------------------------ 편집본 만들기

	@Test
	void fromCandidatesUsesLineCveOrAllCves() {
		List<CveView> cves = List.of(new CveView("CVE-2031-0001", 1, 2), new CveView("CVE-2031-0002", 1, 3));
		ConditionView condition = new ConditionView("RANGE", "1.0", true, "1.4", false, null, null,
				List.of("BRANCH_ESTIMATED"), "1.0 이상 1.4 미만");
		List<CandidateView> candidates = List.of(
				new CandidateView(1, "CVE-2031-0002", "Example", "Sample Server", "1.0~1.3", "1.4", "1.4", "TABLE", 5,
						"줄 5", List.of(condition)),
				new CandidateView(2, null, "Example", "Other Tool", "전체", null, null, "KV", 6, "줄 6", List.of()));

		DraftContent content = DraftRules.fromCandidates(cves, candidates,
				(vendor, name) -> "Sample Server".equals(name) ? NUMERIC : null);

		assertThat(content.cves()).extracting(DraftCve::cveId).containsExactly("CVE-2031-0001", "CVE-2031-0002");
		assertThat(content.cves()).allMatch(c -> DraftModels.ORIGIN_EXTRACTED.equals(c.origin()) && !c.excluded());
		DraftProduct first = content.products().get(0);
		assertThat(first.cveIds()).containsExactly("CVE-2031-0002");
		assertThat(first.productId()).isEqualTo(NUMERIC);
		assertThat(first.candidateSeq()).isEqualTo(1);
		assertThat(first.evidenceLine()).isEqualTo(5);
		assertThat(first.conditions().get(0).confirmed()).isFalse();
		assertThat(first.conditions().get(0).flags()).containsExactly("BRANCH_ESTIMATED");
		DraftProduct second = content.products().get(1);
		assertThat(second.cveIds()).containsExactly("CVE-2031-0001", "CVE-2031-0002");
		assertThat(second.productId()).isNull();
	}

	@Test
	void correctionCopySkipsRetiredRows() {
		DraftContent approved = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(
				product(NUMERIC, List.of("CVE-2031-0001"), List.of(exact("1.0"))),
				product(VENDOR, List.of("CVE-2031-0001"), List.of(exact("A1"))),
				product(NUMERIC, List.of("CVE-2031-0001"), List.of(exact("2.0")))));

		DraftContent copy = DraftRules.correctionCopy(approved, Set.of(2));

		assertThat(copy.products()).hasSize(2);
		assertThat(copy.products()).extracting(DraftProduct::productId).containsExactly(NUMERIC, NUMERIC);
		assertThat(copy.cves()).isEqualTo(approved.cves());
	}

	@Test
	void normalizeTrimsAndUppercasesCves() {
		DraftContent raw = new DraftContent(List.of(new DraftCve(" cve-2031-0001 ", "MANUAL", false, "  ")), List.of(
				new DraftProduct(null, NUMERIC, " ", " Sample ", List.of(" cve-2031-0001", " "), "", false, " ", null,
						null, " 근거 ", List.of(new DraftCondition("RANGE", " 1.0 ", true, "", false, null, null, null,
								null, false)))));

		DraftContent normalized = DraftRules.normalize(raw);

		assertThat(normalized.cves().get(0).cveId()).isEqualTo("CVE-2031-0001");
		assertThat(normalized.cves().get(0).reason()).isNull();
		DraftProduct p = normalized.products().get(0);
		assertThat(p.vendorRaw()).isNull();
		assertThat(p.productRaw()).isEqualTo("Sample");
		assertThat(p.cveIds()).containsExactly("CVE-2031-0001");
		assertThat(p.qualifiers()).isNull();
		assertThat(p.fixedVersion()).isNull();
		assertThat(p.evidenceText()).isEqualTo("근거");
		assertThat(p.conditions().get(0).lower()).isEqualTo("1.0");
		assertThat(p.conditions().get(0).upper()).isNull();
		assertThat(p.conditions().get(0).flags()).isEmpty();
	}

	// ------------------------------------------------------------------ 저장 검사

	@Test
	void structureRejectsBadCves() {
		DraftContent content = DraftRules.normalize(new DraftContent(List.of(
				cve("CVE-2031-0001"), cve("CVE-2031-0001"), new DraftCve("CVE-31-1", "MANUAL", false, "x"),
				new DraftCve("CVE-2031-0002", "MANUAL", false, null), new DraftCve("CVE-2031-0003", "EXTRACTED", true, null),
				new DraftCve("CVE-2031-0004", "GUESSED", false, null)), List.of()));

		assertThat(codes(DraftRules.structureErrors(content, null, null))).containsExactly(
				"cves[1].cveId:DUPLICATE", "cves[2].cveId:FORMAT", "cves[3].reason:REQUIRED", "cves[4].reason:REQUIRED",
				"cves[5].origin:NOT_ALLOWED");
	}

	@Test
	void structureRejectsUnknownCveReferenceKindAndFlag() {
		DraftCondition badKind = new DraftCondition("BETWEEN", null, false, null, false, null, null, null, List.of(),
				false);
		DraftCondition badFlag = new DraftCondition("EXACT", null, false, null, false, "1.0", null, null,
				List.of("MAGIC"), false);
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")),
				List.of(product(NUMERIC, List.of("CVE-2031-0009"), List.of(badKind, badFlag))));

		assertThat(codes(DraftRules.structureErrors(content, null, null))).containsExactly(
				"products[0].cveIds:NOT_ALLOWED", "products[0].conditions[0].kind:NOT_ALLOWED",
				"products[0].conditions[1].flags:NOT_ALLOWED");
	}

	@Test
	void structureLimitsCounts() {
		List<DraftCve> many = new ArrayList<>();
		for (int i = 0; i < DraftRules.MAX_CVES + 1; i++) {
			many.add(cve(String.format("CVE-2031-%05d", i)));
		}
		assertThat(codes(DraftRules.structureErrors(new DraftContent(many, List.of()), null, null)))
				.containsExactly("cves:TOO_MANY");
		List<DraftCondition> conditions = new ArrayList<>();
		for (int i = 0; i < DraftRules.MAX_CONDITIONS + 1; i++) {
			conditions.add(exact("1." + i));
		}
		assertThat(codes(DraftRules.structureErrors(new DraftContent(List.of(),
				List.of(product(NUMERIC, List.of(), conditions))), null, null)))
				.containsExactly("products[0].conditions:TOO_MANY");
		assertThat(codes(DraftRules.structureErrors(new DraftContent(List.of(), List.of()), "s".repeat(201), null)))
				.containsExactly("sourceInput:TOO_LONG");
	}

	// ------------------------------------------------------------------ 승인 조건

	@Test
	void validDraftPassesApproval() {
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(
				product(NUMERIC, List.of("CVE-2031-0001"), List.of(range("1.0", true, "1.4", false))),
				product(VENDOR, List.of("CVE-2031-0001"), List.of(exact("15.0(2)SE")))));

		assertThat(DraftRules.approvalErrors(content, context("원문 3줄 표 확인"))).isEmpty();
	}

	@Test
	void advisoryWithoutProductsCanBeApproved() {
		DraftContent content = new DraftContent(List.of(), List.of());

		assertThat(DraftRules.approvalErrors(content, context("영향 제품 없음 확인"))).isEmpty();
	}

	@Test
	void approvalRequiresNoteSourceAndCompleteReceipt() {
		ApprovalContext ctx = new ApprovalContext(true, true, null, " ", PRODUCTS);

		assertThat(codes(DraftRules.approvalErrors(new DraftContent(List.of(), List.of()), ctx)))
				.containsExactly("receipt:INCOMPLETE", "reviewNote:REQUIRED", "sourceInput:REQUIRED");
		ApprovalContext withSource = new ApprovalContext(false, true, "기관 공지", "확인", PRODUCTS);
		assertThat(DraftRules.approvalErrors(new DraftContent(List.of(), List.of()), withSource)).isEmpty();
	}

	@Test
	void approvalRequiresActiveProductEvidenceCvesAndConditions() {
		DraftProduct noProduct = new DraftProduct(null, null, "Example", "Unknown", List.of("CVE-2031-0001"), null,
				false, null, null, null, null, List.of(exact("1.0")));
		DraftProduct inactive = product(INACTIVE, List.of("CVE-2031-0001"), List.of(exact("1.0")));
		DraftProduct noCve = product(NUMERIC, List.of(), List.of(exact("1.0")));
		DraftProduct noCondition = product(NUMERIC, List.of("CVE-2031-0001"), List.of());
		DraftProduct configOnly = new DraftProduct(null, NUMERIC, null, null, List.of("CVE-2031-0001"), "특정 설정",
				true, null, null, null, "설정 사용 시", List.of());
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")),
				List.of(noProduct, inactive, noCve, noCondition, configOnly));

		assertThat(codes(DraftRules.approvalErrors(content, context("확인")))).containsExactly(
				"products[0].productId:REQUIRED", "products[0].evidenceLine:REQUIRED",
				"products[1].productId:INACTIVE",
				"products[2].cveIds:REQUIRED",
				"products[3].conditions:REQUIRED");
	}

	@Test
	void excludedCveCannotBeApplied() {
		DraftContent content = new DraftContent(
				List.of(cve("CVE-2031-0001"), new DraftCve("CVE-2031-0002", "EXTRACTED", true, "다른 제품 대상")),
				List.of(product(NUMERIC, List.of("CVE-2031-0001", "CVE-2031-0002"), List.of(exact("1.0")))));

		assertThat(codes(DraftRules.approvalErrors(content, context("확인"))))
				.containsExactly("products[0].cveIds:EXCLUDED");
	}

	@Test
	void allCvesExcludedMeansInternalIdAndNoCveRequirement() {
		DraftContent content = new DraftContent(
				List.of(new DraftCve("CVE-2031-0002", "EXTRACTED", true, "오기")),
				List.of(product(NUMERIC, List.of(), List.of(exact("1.0")))));

		assertThat(DraftRules.activeCves(content)).isEmpty();
		assertThat(DraftRules.approvalErrors(content, context("확인"))).isEmpty();
	}

	@Test
	void rawOnlyAndUnconfirmedFlagsBlockApproval() {
		DraftCondition rawOnly = new DraftCondition("RAW_ONLY", null, false, null, false, null, null, "전 버전", List.of(),
				false);
		DraftCondition flagged = new DraftCondition("RANGE", "7.2.0", true, "7.2.9", true, null, "7.2", null,
				List.of("BRANCH_ESTIMATED"), false);
		DraftCondition confirmed = new DraftCondition("RANGE", "7.2.0", true, "7.2.9", true, null, "7.2", null,
				List.of("BRANCH_ESTIMATED"), true);
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(
				product(NUMERIC, List.of("CVE-2031-0001"), List.of(rawOnly, flagged, confirmed))));

		assertThat(codes(DraftRules.approvalErrors(content, context("확인")))).containsExactly(
				"products[0].conditions[0].kind:RAW_ONLY", "products[0].conditions[1].confirmed:UNCONFIRMED");
	}

	@Test
	void numericProductChecksFormatOrderAndBranch() {
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(product(NUMERIC,
				List.of("CVE-2031-0001"), List.of(
						range("2.0", true, "1.9", false),
						range("1.0", true, "1.0", false),
						range("1.0", true, "1.0", true),
						range("1.x", true, null, false),
						new DraftCondition("RANGE", "7.20.1", true, "7.20.5", false, null, "7.2", null, List.of(), false),
						range(null, false, null, false),
						new DraftCondition("RANGE", "1.0", true, null, false, "1.0", null, null, List.of(), false),
						new DraftCondition("EXACT", null, false, null, false, null, null, null, List.of(), false),
						new DraftCondition("BRANCH_ALL", null, false, null, false, null, null, null, List.of(),
								false)))));

		assertThat(codes(DraftRules.approvalErrors(content, context("확인")))).containsExactly(
				"products[0].conditions[0].upper:RANGE",
				"products[0].conditions[1].upper:RANGE",
				"products[0].conditions[3].lower:FORMAT",
				"products[0].conditions[4].branch:RANGE",
				"products[0].conditions[5].upper:REQUIRED",
				"products[0].conditions[6].exact:NOT_ALLOWED",
				"products[0].conditions[7].exact:REQUIRED",
				"products[0].conditions[8].branch:REQUIRED");
	}

	@Test
	void conditionFieldsMustMatchKind() {
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(product(VENDOR,
				List.of("CVE-2031-0001"), List.of(
						new DraftCondition("EXACT", "A1", true, null, false, "A2", null, null, List.of(), false),
						new DraftCondition("BRANCH_ALL", null, false, null, false, "A2", "A", null, List.of(), false),
						new DraftCondition("BRANCH_ALL", null, false, null, false, null, "A", null, List.of(), false)))));

		assertThat(codes(DraftRules.approvalErrors(content, context("확인")))).containsExactly(
				"products[0].conditions[0].lower:NOT_ALLOWED", "products[0].conditions[1].lower:NOT_ALLOWED");
	}

	@Test
	void vendorDefinedProductSkipsNumericChecks() {
		DraftContent content = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(product(VENDOR,
				List.of("CVE-2031-0001"), List.of(range("B", true, "A", false)))));
		DraftContent numericFixed = new DraftContent(List.of(cve("CVE-2031-0001")), List.of(
				new DraftProduct(1, NUMERIC, null, null, List.of("CVE-2031-0001"), null, false, "1.4 patch", null, 1,
						null, List.of(exact("1.0")))));

		assertThat(DraftRules.approvalErrors(content, context("확인"))).isEmpty();
		assertThat(codes(DraftRules.approvalErrors(numericFixed, context("확인"))))
				.containsExactly("products[0].fixedVersion:FORMAT");
	}

	// ------------------------------------------------------------------ 서명

	@Test
	void signatureIgnoresConditionOrderAndRawText() {
		DraftProduct a = product(NUMERIC, List.of(), List.of(range("1.0", true, "1.4", false), exact("2.0")));
		DraftProduct b = new DraftProduct(9, NUMERIC, "다른 표기", null, List.of(), "x", false, null, null, 1, null,
				List.of(exact("2.0"), new DraftCondition("RANGE", "1.0", true, "1.4", false, null, null, "원문만 다름",
						List.of("BRANCH_ESTIMATED"), true)));
		DraftProduct c = product(NUMERIC, List.of(), List.of(range("1.0", true, "1.4", true), exact("2.0")));

		assertThat(DraftRules.signature(a)).isEqualTo(DraftRules.signature(b));
		assertThat(DraftRules.signature(a)).isNotEqualTo(DraftRules.signature(c));
		DraftProduct config = new DraftProduct(1, NUMERIC, null, null, List.of(), null, true, null, null, 1, null,
				List.of());
		assertThat(DraftRules.signature(config)).isEqualTo("CONFIG");
	}

	@Test
	void cveProductSignaturesGroupActiveCvesAndSkipUnlinkedRows() {
		DraftContent content = new DraftContent(
				List.of(cve("CVE-2031-0001"), new DraftCve("CVE-2031-0002", "EXTRACTED", true, "제외")),
				List.of(product(NUMERIC, List.of("CVE-2031-0001", "CVE-2031-0002"), List.of(exact("2.0"))),
						product(NUMERIC, List.of("CVE-2031-0001"), List.of(exact("1.0"))),
						product(null, List.of("CVE-2031-0001"), List.of(exact("3.0")))));

		Map<String, String> signatures = DraftRules.cveProductSignatures(content);

		assertThat(signatures).containsOnlyKeys("CVE-2031-0001/" + NUMERIC);
		assertThat(signatures.get("CVE-2031-0001/" + NUMERIC))
				.isEqualTo(DraftRules.aggregate(List.of(DraftRules.signature(content.products().get(1)),
						DraftRules.signature(content.products().get(0)))));
	}

	@Test
	void sourceOverrideKeepsOnlyValuesDifferentFromOrigin() {
		// 자동으로 채운 원문 출처를 그대로 저장하면 바꿔 적은 출처가 아니다.
		assertThat(DraftRules.sourceOverride(" 가상기관 ", "가상기관")).isNull();
		assertThat(DraftRules.sourceOverride("다른기관", "가상기관")).isEqualTo("다른기관");
		assertThat(DraftRules.sourceOverride("  ", "가상기관")).isNull();
		// 원문 출처가 없으면 입력값이 곧 출처다.
		assertThat(DraftRules.sourceOverride(" 가상기관 ", null)).isEqualTo("가상기관");
		assertThat(DraftRules.sourceOverride(null, null)).isNull();
	}

}
