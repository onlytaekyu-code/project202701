package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.DraftFlags.DraftFlag;
import com.security.web.advisory.DraftFlags.FlagSummary;
import com.security.web.advisory.DraftFlags.ReviewSignals;
import com.security.web.advisory.DraftFlags.Severity;
import com.security.web.advisory.DraftModels.ApprovalContext;
import com.security.web.advisory.DraftModels.DraftCondition;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.advisory.DraftModels.DraftCve;
import com.security.web.advisory.DraftModels.DraftProduct;
import com.security.web.advisory.DraftModels.ProductRef;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * 판정 표시(D-067): 승인 불가·확인 권장·참고 분류, [확인함] 처리, 검토 완료 저장을 막는 오류가 기존 승인 검사와 같은지.
 * 데이터는 가상 값이다.
 */
class DraftFlagsTest {

	private static final UUID PRODUCT = UUID.fromString("00000000-0000-7000-8000-000000000011");
	private static final Map<UUID, ProductRef> PRODUCTS = Map.of(PRODUCT, new ProductRef(PRODUCT, "NUMERIC_DOTTED", true));
	private static final ApprovalContext CONTEXT = new ApprovalContext(false, false, null, null, PRODUCTS);
	private static final String CVE = "CVE-2031-0101";

	@Test
	void cleanDraftHasNoBlockingFlagAndNeedsOnlyReviewNote() {
		List<DraftFlag> flags = DraftRules.computeFlags(clean(), CONTEXT, ReviewSignals.NONE);

		assertThat(flags).isEmpty();
		assertThat(DraftFlags.summarize(flags).clear()).isTrue();
		assertThat(codes(DraftRules.saveErrors(flags, null))).containsExactly("reviewNote:REQUIRED");
		assertThat(DraftRules.saveErrors(flags, "원문 3줄 근거로 확인")).isEmpty();
	}

	@Test
	void approvalErrorsBecomeBlockersExceptUnconfirmedWhichIsWarning() {
		DraftCondition estimated = new DraftCondition("RANGE", "7.2.0", true, "7.2.9", true, null, "7.2", null,
				List.of("BRANCH_ESTIMATED"), false);
		DraftProduct unlinked = new DraftProduct(1, null, "Example", "Sample Server", List.of(CVE), null, false, null,
				null, 3, null, List.of(range()));
		DraftProduct flagged = new DraftProduct(2, PRODUCT, "Example", "Sample Agent", List.of(CVE), null, false, null,
				null, 4, null, List.of(estimated));
		DraftContent content = new DraftContent(List.of(cve()), List.of(unlinked, flagged));

		List<DraftFlag> flags = DraftRules.computeFlags(content, CONTEXT, ReviewSignals.NONE);

		assertThat(flags).extracting(DraftFlag::path, DraftFlag::severity).containsExactly(
				org.assertj.core.groups.Tuple.tuple("products[0].productId", Severity.BLOCKER),
				org.assertj.core.groups.Tuple.tuple("products[1].conditions[0].confirmed", Severity.WARNING));
		assertThat(DraftFlags.summarize(flags)).isEqualTo(new FlagSummary(1, 1, 0));
		// 검토 완료 저장을 막는 오류는 기존 승인 검사 결과(근거·검토 의견 포함)와 같다.
		assertThat(codes(DraftRules.saveErrors(flags, "확인")))
				.containsExactlyElementsOf(codes(DraftRules.approvalErrors(content, withNote("확인"))));
	}

	@Test
	void reviewNoteIsNotAFlagButStillRequiredToSave() {
		List<DraftFlag> flags = DraftRules.computeFlags(clean(), CONTEXT, ReviewSignals.NONE);

		assertThat(flags).noneMatch(flag -> "reviewNote".equals(flag.path()));
		assertThat(codes(DraftRules.saveErrors(flags, "  "))).containsExactly("reviewNote:REQUIRED");
	}

	@Test
	void structureErrorsBlockAndSkipApprovalCheck() {
		DraftContent content = new DraftContent(List.of(new DraftCve("CVE-12", "EXTRACTED", false, null)), List.of());

		List<DraftFlag> flags = DraftRules.computeFlags(content, CONTEXT, ReviewSignals.NONE);

		assertThat(flags).filteredOn(flag -> flag.severity() == Severity.BLOCKER)
				.extracting(DraftFlag::path).containsExactly("cves[0].cveId", "products");
	}

	@Test
	void extractionSignalsNeedAcknowledgementUntilAcked() {
		ReviewSignals signals = new ReviewSignals(false, true, true, true, 0);

		List<DraftFlag> flags = DraftRules.computeFlags(clean(), CONTEXT, signals);

		assertThat(flags).filteredOn(DraftFlag::ackable).extracting(DraftFlag::code)
				.containsExactly(DraftFlags.ATTACHMENT_ONLY, DraftFlags.TRUNCATED);
		assertThat(DraftFlags.summarize(flags).warnings()).isEqualTo(2);
		assertThat(DraftRules.saveErrors(flags, "확인")).hasSize(2);

		DraftContent acked = new DraftContent(clean().cves(), clean().products(),
				List.of(DraftFlags.ATTACHMENT_ONLY, DraftFlags.TRUNCATED));
		List<DraftFlag> ackedFlags = DraftRules.computeFlags(acked, CONTEXT, signals);

		assertThat(ackedFlags).filteredOn(DraftFlag::ackable).allMatch(DraftFlag::acknowledged);
		assertThat(DraftFlags.summarize(ackedFlags).clear()).isTrue();
		assertThat(DraftRules.saveErrors(ackedFlags, "확인")).isEmpty();
	}

	@Test
	void vulnerabilityNoticeWithoutProductsCannotBeAcknowledged() {
		// CVE가 있으면 제품 행 없이 저장할 수 없다(D-068). 예전에 남긴 확인함은 효과가 없고 보관 때 지운다.
		DraftContent withCve = new DraftContent(List.of(cve()), List.of(), List.of(DraftFlags.NO_PRODUCTS));

		List<DraftFlag> flags = DraftRules.computeFlags(withCve, CONTEXT, ReviewSignals.NONE);

		assertThat(flags).extracting(DraftFlag::code, DraftFlag::severity, DraftFlag::ackable)
				.containsExactly(org.assertj.core.groups.Tuple.tuple(DraftFlags.PRODUCTS_REQUIRED, Severity.BLOCKER, false));
		assertThat(codes(DraftRules.saveErrors(flags, "확인"))).containsExactly("products:PRODUCTS_REQUIRED");
		assertThat(DraftRules.retainAcks(withCve, ReviewSignals.NONE).acks()).isEmpty();

		// CVE가 없어도 본문에 영향 제품 절이 있으면 같다.
		DraftContent noCve = new DraftContent(List.of(), List.of());
		assertThat(DraftRules.computeFlags(noCve, CONTEXT, new ReviewSignals(false, false, false, true, 0)))
				.extracting(DraftFlag::code).containsExactly(DraftFlags.PRODUCTS_REQUIRED);
	}

	@Test
	void noticeWithoutCveOrAffectedSectionCanBeAcknowledgedAsNotice() {
		DraftContent notice = new DraftContent(List.of(), List.of());

		List<DraftFlag> flags = DraftRules.computeFlags(notice, CONTEXT, ReviewSignals.NONE);

		assertThat(flags).extracting(DraftFlag::code, DraftFlag::ackable)
				.containsExactly(org.assertj.core.groups.Tuple.tuple(DraftFlags.NO_PRODUCTS, true));
		DraftContent acked = new DraftContent(List.of(), List.of(), List.of(DraftFlags.NO_PRODUCTS));
		assertThat(DraftRules.saveErrors(DraftRules.computeFlags(acked, CONTEXT, ReviewSignals.NONE), "확인")).isEmpty();
	}

	@Test
	void candidateChangedBlocks() {
		List<DraftFlag> flags = DraftRules.computeFlags(clean(), CONTEXT, new ReviewSignals(true, false, false, true, 0));

		assertThat(codes(DraftRules.saveErrors(flags, "확인"))).containsExactly("candidateChanged:CHANGED");
	}

	@Test
	void noCveConflictAndVendorNotationAreInfoOnly() {
		DraftCondition vendor = new DraftCondition("EXACT", null, false, null, false, "R2-SP1", null, null,
				List.of("VENDOR_SPECIFIC"), false);
		UUID vendorProduct = UUID.fromString("00000000-0000-7000-8000-000000000012");
		ApprovalContext context = new ApprovalContext(false, false, null, null,
				Map.of(vendorProduct, new ProductRef(vendorProduct, "VENDOR_DEFINED", true)));
		DraftContent content = new DraftContent(List.of(), List.of(new DraftProduct(1, vendorProduct, "Example",
				"Sample Firmware", List.of(), null, false, null, null, 2, null, List.of(vendor))));

		List<DraftFlag> flags = DraftRules.computeFlags(content, context, new ReviewSignals(false, false, false, true, 2));

		assertThat(flags).allMatch(flag -> flag.severity() == Severity.INFO);
		assertThat(flags).extracting(DraftFlag::code).containsExactly("CONFLICT", "NO_CVE", "VENDOR_SPECIFIC");
		assertThat(DraftRules.saveErrors(flags, "확인")).isEmpty();
	}

	@Test
	void normalizeKeepsOnlyKnownAckCodesOnce() {
		DraftContent content = new DraftContent(List.of(), List.of(),
				List.of("NO_PRODUCTS", "UNKNOWN", "NO_PRODUCTS", "ATTACHMENT_ONLY"));

		assertThat(DraftRules.normalize(content).acks()).containsExactly("ATTACHMENT_ONLY", "NO_PRODUCTS");
	}

	@Test
	void retainAcksDropsAckOfWarningThatIsGone() {
		DraftContent content = new DraftContent(List.of(cve()), clean().products(),
				List.of(DraftFlags.NO_PRODUCTS, DraftFlags.ATTACHMENT_ONLY));

		DraftContent kept = DraftRules.retainAcks(content, new ReviewSignals(false, true, false, true, 0));

		// 제품 행을 넣어 "제품 행 없음"이 사라졌으므로 그 확인은 지운다. 행을 다시 지우면 다시 확인해야 한다.
		assertThat(kept.acks()).containsExactly(DraftFlags.ATTACHMENT_ONLY);
	}

	@Test
	void emptyAcksAreNotStoredSoPreviousFormatStaysReadable() {
		// 운영 설정과 같이 알 수 없는 속성을 거부한다(application.properties fail-on-unknown-properties=true).
		JsonMapper strict = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

		String json = strict.writeValueAsString(clean());

		assertThat(json).doesNotContain("acks");
		assertThat(strict.writeValueAsString(new DraftContent(List.of(), List.of(), List.of(DraftFlags.NO_PRODUCTS))))
				.contains("\"acks\":[\"NO_PRODUCTS\"]");
		DraftContent previous = strict.readValue("{\"cves\":[],\"products\":[]}", DraftContent.class);
		assertThat(previous.acks()).isEmpty();
	}

	// ------------------------------------------------------------------ 가상 값

	private static DraftContent clean() {
		return new DraftContent(List.of(cve()), List.of(new DraftProduct(1, PRODUCT, "Example", "Sample Server",
				List.of(CVE), null, false, "2.4.62", null, 3, null, List.of(range()))));
	}

	private static DraftCondition range() {
		return new DraftCondition("RANGE", "2.4.0", true, "2.4.61", true, null, null, null, List.of(), false);
	}

	private static DraftCve cve() {
		return new DraftCve(CVE, DraftModels.ORIGIN_EXTRACTED, false, null);
	}

	private static ApprovalContext withNote(String note) {
		return new ApprovalContext(false, false, null, note, PRODUCTS);
	}

	private static List<String> codes(List<FieldErrorItem> errors) {
		return errors.stream().map(e -> e.field() + ":" + e.code()).toList();
	}

}
