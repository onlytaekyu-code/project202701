package com.security.web.advisory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

import com.security.common.code.vuln.ProductVersionScheme;
import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.AdvisoryReviewModels.CandidateView;
import com.security.web.advisory.AdvisoryReviewModels.ConditionView;
import com.security.web.advisory.AdvisoryReviewModels.CveView;
import com.security.web.advisory.DraftFlags.DraftFlag;
import com.security.web.advisory.DraftFlags.ReviewSignals;
import com.security.web.advisory.DraftFlags.Severity;
import com.security.web.advisory.DraftModels.ApprovalContext;
import com.security.web.advisory.DraftModels.DraftCondition;
import com.security.web.advisory.DraftModels.DraftContent;
import com.security.web.advisory.DraftModels.DraftCve;
import com.security.web.advisory.DraftModels.DraftProduct;
import com.security.web.advisory.DraftModels.ProductRef;
import com.security.web.product.NumericVersions;

/**
 * 공지 편집본 규칙(sub01 SCR-04, §4.2, D-047-7, D-049, D-052). DB 없는 순수 함수이며 단위 테스트로 확인한다.
 * <ul>
 * <li>편집본 만들기: 자동 후보를 복사한다. 적용 CVE 기본값은 공지의 모든 CVE, 원문 줄에 CVE가 있으면 그 CVE(D-049-2).
 * 원문 제조사·제품명이 별칭 또는 표준 제품명과 하나로만 맞으면 표준 제품을 미리 채운다(여럿이면 비움, D-050-3).</li>
 * <li>저장 검사: 형식·길이·개수만 본다(작업 중인 편집본은 미완성일 수 있다).</li>
 * <li>승인 검사: 출처·근거·표준 제품·적용 CVE·버전 조건·확인 표시. 제품 행이 없어도 승인할 수 있다(D-052-5).</li>
 * <li>조건 서명: 같은 CVE·같은 표준 제품의 다른 공지 승인 조건과 비교해 상충을 찾는다(D-052-3).</li>
 * <li>판정 표시: 저장 검사·승인 검사·추출 표시를 승인 불가/확인 권장/참고로 묶는다({@link #computeFlags}, D-067).
 * 검토 완료 저장·일괄 저장·승인은 {@link #saveErrors}로 같은 판정을 다시 계산해 막는다.</li>
 * </ul>
 */
public final class DraftRules {

	static final int MAX_CVES = 500;
	static final int MAX_PRODUCTS = 300;
	static final int MAX_CONDITIONS = 20;
	static final int MAX_VERSION = 100;
	static final int MAX_RAW = 500;
	static final int MAX_REASON = 1000;
	static final int MAX_QUALIFIERS = 1000;
	static final int MAX_SOURCE = 200;
	static final int MAX_REVIEW_NOTE = 2000;
	static final int MAX_EVIDENCE_LINE = 100_000;

	static final Set<String> KINDS = Set.of("RANGE", "EXACT", "BRANCH_ALL", "RAW_ONLY");
	static final Set<String> FLAGS = Set.of("BRANCH_ESTIMATED", "REVIEW_REQUIRED", "VENDOR_SPECIFIC", "WILDCARD",
			"UNPARSED");
	/** 담당자 [확인] 없이는 승인할 수 없는 표시(D-049-4). */
	static final Set<String> CONFIRM_FLAGS = Set.of("BRANCH_ESTIMATED", "REVIEW_REQUIRED");

	private static final Pattern CVE = Pattern.compile("^CVE-[0-9]{4}-[0-9]{4,19}$");

	private DraftRules() {
	}

	// ------------------------------------------------------------------ 편집본 만들기

	/**
	 * 자동 후보로 편집본을 만든다.
	 *
	 * @param productResolver (원문 제조사, 원문 제품) -> 하나로만 맞는 표준 제품 ID(없거나 여럿이면 null)
	 */
	static DraftContent fromCandidates(List<CveView> cves, List<CandidateView> candidates,
			BiFunction<String, String, UUID> productResolver) {
		List<DraftCve> draftCves = new ArrayList<>();
		List<String> all = new ArrayList<>();
		for (CveView cve : cves) {
			draftCves.add(new DraftCve(cve.cveId(), DraftModels.ORIGIN_EXTRACTED, false, null));
			all.add(cve.cveId());
		}
		List<DraftProduct> products = new ArrayList<>();
		for (CandidateView candidate : candidates) {
			List<String> applies = candidate.cveId() != null && all.contains(candidate.cveId())
					? List.of(candidate.cveId()) : all;
			List<DraftCondition> conditions = new ArrayList<>();
			for (ConditionView c : candidate.conditions()) {
				conditions.add(new DraftCondition(c.kind(), c.lower(), c.lowerInclusive(), c.upper(), c.upperInclusive(),
						c.exact(), c.branch(), c.raw(), c.flags(), false));
			}
			UUID productId = productResolver.apply(candidate.vendor(), candidate.product());
			products.add(new DraftProduct(candidate.seq(), productId, candidate.vendor(), candidate.product(), applies,
					null, false, candidate.fixedVersion(), candidate.fixed(), candidate.lineNo(), candidate.evidence(),
					conditions));
		}
		return new DraftContent(draftCves, products);
	}

	/**
	 * 정정판 편집본: 승인판 편집본을 복사한다. 효력 종료한 제품 행(seq, 1부터)은 뺀다. 조건은 이미 확인을 거쳤다.
	 */
	static DraftContent correctionCopy(DraftContent approved, Set<Integer> retiredSeqs) {
		List<DraftProduct> products = new ArrayList<>();
		for (int i = 0; i < approved.products().size(); i++) {
			if (!retiredSeqs.contains(i + 1)) {
				products.add(approved.products().get(i));
			}
		}
		return new DraftContent(approved.cves(), products);
	}

	// ------------------------------------------------------------------ 정리·저장 검사

	/** 앞뒤 공백을 지우고 빈 값을 null로, CVE를 대문자로 바꾼다. 저장 전에 부른다. */
	static DraftContent normalize(DraftContent content) {
		List<DraftCve> cves = new ArrayList<>();
		for (DraftCve cve : content.cves()) {
			String id = cve.cveId() == null ? null : cve.cveId().strip().toUpperCase(Locale.ROOT);
			cves.add(new DraftCve(id, cve.origin(), cve.excluded(), blankToNull(cve.reason())));
		}
		List<DraftProduct> products = new ArrayList<>();
		for (DraftProduct p : content.products()) {
			List<String> cveIds = new ArrayList<>();
			for (String id : p.cveIds()) {
				if (id != null && !id.isBlank()) {
					cveIds.add(id.strip().toUpperCase(Locale.ROOT));
				}
			}
			List<DraftCondition> conditions = new ArrayList<>();
			for (DraftCondition c : p.conditions()) {
				conditions.add(new DraftCondition(c.kind(), blankToNull(c.lower()), c.lowerInclusive(),
						blankToNull(c.upper()), c.upperInclusive(), blankToNull(c.exact()), blankToNull(c.branch()),
						blankToNull(c.raw()), c.flags(), c.confirmed()));
			}
			products.add(new DraftProduct(p.candidateSeq(), p.productId(), blankToNull(p.vendorRaw()),
					blankToNull(p.productRaw()), cveIds, blankToNull(p.qualifiers()), p.configCheckRequired(),
					blankToNull(p.fixedVersion()), blankToNull(p.fixedRaw()), p.evidenceLine(),
					blankToNull(p.evidenceText()), conditions));
		}
		// 확인함 표시는 정해진 코드만 한 번씩 남긴다.
		List<String> acks = content.acks().stream().filter(DraftFlags.ACK_CODES::contains).distinct().sorted().toList();
		return new DraftContent(cves, products, acks);
	}

	/** 임시 저장 검사: 형식·길이·개수·참조만 본다. 정리({@link #normalize})한 값을 넣는다. */
	static List<FieldErrorItem> structureErrors(DraftContent content, String sourceInput, String reviewNote) {
		List<FieldErrorItem> errors = new ArrayList<>();
		maxLength(errors, "sourceInput", sourceInput, MAX_SOURCE);
		maxLength(errors, "reviewNote", reviewNote, MAX_REVIEW_NOTE);
		if (content.cves().size() > MAX_CVES) {
			errors.add(new FieldErrorItem("cves", "TOO_MANY", "CVE는 500개까지 입력할 수 있습니다."));
			return errors;
		}
		Set<String> ids = new HashSet<>();
		for (int i = 0; i < content.cves().size(); i++) {
			DraftCve cve = content.cves().get(i);
			String path = "cves[" + i + "]";
			if (cve.cveId() == null || !CVE.matcher(cve.cveId()).matches()) {
				errors.add(new FieldErrorItem(path + ".cveId", "FORMAT", "CVE 번호는 CVE-YYYY-NNNN 형식입니다."));
				continue;
			}
			if (!ids.add(cve.cveId())) {
				errors.add(new FieldErrorItem(path + ".cveId", "DUPLICATE", "같은 CVE가 두 번 있습니다."));
			}
			if (!DraftModels.ORIGIN_EXTRACTED.equals(cve.origin()) && !DraftModels.ORIGIN_MANUAL.equals(cve.origin())) {
				errors.add(new FieldErrorItem(path + ".origin", "NOT_ALLOWED", "허용되지 않은 CVE 출처입니다."));
			}
			boolean needsReason = DraftModels.ORIGIN_MANUAL.equals(cve.origin()) || cve.excluded();
			if (needsReason && cve.reason() == null) {
				errors.add(new FieldErrorItem(path + ".reason", "REQUIRED", "수동 추가·제외는 사유를 입력해 주세요."));
			}
			maxLength(errors, path + ".reason", cve.reason(), MAX_REASON);
		}
		if (content.products().size() > MAX_PRODUCTS) {
			errors.add(new FieldErrorItem("products", "TOO_MANY", "영향 제품 행은 300개까지 입력할 수 있습니다."));
			return errors;
		}
		for (int i = 0; i < content.products().size(); i++) {
			productStructure(errors, "products[" + i + "]", content.products().get(i), ids);
		}
		return errors;
	}

	private static void productStructure(List<FieldErrorItem> errors, String path, DraftProduct p, Set<String> cveIds) {
		maxLength(errors, path + ".vendorRaw", p.vendorRaw(), MAX_RAW);
		maxLength(errors, path + ".productRaw", p.productRaw(), MAX_RAW);
		maxLength(errors, path + ".qualifiers", p.qualifiers(), MAX_QUALIFIERS);
		maxLength(errors, path + ".fixedVersion", p.fixedVersion(), MAX_VERSION);
		maxLength(errors, path + ".fixedRaw", p.fixedRaw(), MAX_RAW);
		maxLength(errors, path + ".evidenceText", p.evidenceText(), MAX_RAW);
		if (p.evidenceLine() != null && (p.evidenceLine() < 1 || p.evidenceLine() > MAX_EVIDENCE_LINE)) {
			errors.add(new FieldErrorItem(path + ".evidenceLine", "RANGE", "근거 줄 번호는 1 이상의 숫자입니다."));
		}
		if (p.candidateSeq() != null && (p.candidateSeq() < 1 || p.candidateSeq() > MAX_PRODUCTS)) {
			errors.add(new FieldErrorItem(path + ".candidateSeq", "RANGE", "후보 순번이 올바르지 않습니다."));
		}
		Set<String> seen = new HashSet<>();
		for (String id : p.cveIds()) {
			if (!cveIds.contains(id) || !seen.add(id)) {
				errors.add(new FieldErrorItem(path + ".cveIds", "NOT_ALLOWED", "적용 CVE는 이 공지의 CVE에서 한 번씩 고릅니다."));
				break;
			}
		}
		if (p.conditions().size() > MAX_CONDITIONS) {
			errors.add(new FieldErrorItem(path + ".conditions", "TOO_MANY", "조건은 제품 행마다 20개까지 입력할 수 있습니다."));
			return;
		}
		for (int j = 0; j < p.conditions().size(); j++) {
			DraftCondition c = p.conditions().get(j);
			String cpath = path + ".conditions[" + j + "]";
			if (c.kind() == null || !KINDS.contains(c.kind())) {
				errors.add(new FieldErrorItem(cpath + ".kind", "NOT_ALLOWED", "허용되지 않은 조건 종류입니다."));
			}
			maxLength(errors, cpath + ".lower", c.lower(), MAX_VERSION);
			maxLength(errors, cpath + ".upper", c.upper(), MAX_VERSION);
			maxLength(errors, cpath + ".exact", c.exact(), MAX_VERSION);
			maxLength(errors, cpath + ".branch", c.branch(), MAX_VERSION);
			maxLength(errors, cpath + ".raw", c.raw(), MAX_RAW);
			if (c.flags().size() > FLAGS.size() || !FLAGS.containsAll(c.flags())) {
				errors.add(new FieldErrorItem(cpath + ".flags", "NOT_ALLOWED", "허용되지 않은 확인 표시입니다."));
			}
		}
	}

	// ------------------------------------------------------------------ 승인 검사

	/** 제외하지 않은 CVE(입력 순서). */
	static List<String> activeCves(DraftContent content) {
		List<String> ids = new ArrayList<>();
		for (DraftCve cve : content.cves()) {
			if (!cve.excluded()) {
				ids.add(cve.cveId());
			}
		}
		return ids;
	}

	/**
	 * 검토 요청·승인 조건(D-047-7, D-049-4, D-052-5). 오류가 없으면 빈 목록. 저장 검사를 통과한 편집본을 넣는다.
	 */
	static List<FieldErrorItem> approvalErrors(DraftContent content, ApprovalContext context) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (context.receiptIncomplete()) {
			errors.add(new FieldErrorItem("receipt", "INCOMPLETE", "제목·내용 중 하나가 없는 행은 승인할 수 없습니다."));
		}
		if (isBlank(context.reviewNote())) {
			errors.add(new FieldErrorItem("reviewNote", "REQUIRED", "근거·검토 의견을 입력해 주세요."));
		}
		if (context.sourceMissing() && isBlank(context.sourceInput())) {
			errors.add(new FieldErrorItem("sourceInput", "REQUIRED", "원문에 출처가 없습니다. 출처를 입력해 주세요."));
		}
		Set<String> active = new LinkedHashSet<>(activeCves(content));
		for (int i = 0; i < content.products().size(); i++) {
			productApproval(errors, "products[" + i + "]", content.products().get(i), active, context.products());
		}
		return errors;
	}

	private static void productApproval(List<FieldErrorItem> errors, String path, DraftProduct p, Set<String> active,
			Map<UUID, ProductRef> products) {
		ProductRef product = p.productId() == null ? null : products.get(p.productId());
		if (p.productId() == null) {
			errors.add(new FieldErrorItem(path + ".productId", "REQUIRED", "표준 제품을 연결해 주세요."));
		} else if (product == null || !product.active()) {
			errors.add(new FieldErrorItem(path + ".productId", "INACTIVE", "사용 중인 표준 제품이 아닙니다."));
		}
		if (p.evidenceLine() == null && p.evidenceText() == null) {
			errors.add(new FieldErrorItem(path + ".evidenceLine", "REQUIRED", "근거 줄 번호 또는 근거 문구를 입력해 주세요."));
		}
		if (!active.isEmpty()) {
			if (p.cveIds().isEmpty()) {
				errors.add(new FieldErrorItem(path + ".cveIds", "REQUIRED", "적용 CVE를 하나 이상 고르세요."));
			} else if (!active.containsAll(p.cveIds())) {
				errors.add(new FieldErrorItem(path + ".cveIds", "EXCLUDED", "제외한 CVE는 적용 CVE로 고를 수 없습니다."));
			}
		}
		if (p.conditions().isEmpty() && !p.configCheckRequired()) {
			errors.add(new FieldErrorItem(path + ".conditions", "REQUIRED",
					"버전 조건을 하나 이상 입력하거나 설정 확인 필요를 지정해 주세요."));
		}
		String scheme = product == null ? null : product.versionScheme();
		if (product != null && ProductVersionScheme.NUMERIC_DOTTED.name().equals(scheme) && p.fixedVersion() != null
				&& !NumericVersions.isNumeric(p.fixedVersion())) {
			errors.add(new FieldErrorItem(path + ".fixedVersion", "FORMAT",
					"해결 버전은 숫자 점 형식으로 입력하거나 비워 두고 원문 칸에 적어 주세요."));
		}
		for (int j = 0; j < p.conditions().size(); j++) {
			conditionApproval(errors, path + ".conditions[" + j + "]", p.conditions().get(j), scheme);
		}
	}

	private static void conditionApproval(List<FieldErrorItem> errors, String path, DraftCondition c, String scheme) {
		if ("RAW_ONLY".equals(c.kind())) {
			errors.add(new FieldErrorItem(path + ".kind", "RAW_ONLY",
					"원문만 있는 조건은 승인할 수 없습니다. 조건을 입력하거나 설정 확인 필요를 지정해 주세요."));
			return;
		}
		if (!c.confirmed() && c.flags().stream().anyMatch(CONFIRM_FLAGS::contains)) {
			errors.add(new FieldErrorItem(path + ".confirmed", "UNCONFIRMED", "계열 추정·확인 필요 표시가 있는 조건은 [확인]을 눌러 주세요."));
		}
		switch (c.kind()) {
			case "RANGE" -> {
				if (c.lower() == null && c.upper() == null) {
					errors.add(new FieldErrorItem(path + ".upper", "REQUIRED", "범위는 하한 또는 상한을 입력해 주세요."));
					return;
				}
				if (c.exact() != null) {
					errors.add(new FieldErrorItem(path + ".exact", "NOT_ALLOWED", "범위 조건에는 정확한 버전을 넣지 않습니다."));
				}
			}
			case "EXACT" -> {
				if (c.exact() == null) {
					errors.add(new FieldErrorItem(path + ".exact", "REQUIRED", "정확한 버전을 입력해 주세요."));
					return;
				}
				// 저장 제약(ck_affected_version_rule_kind)과 같게 종류에 맞지 않는 값은 승인 전에 막는다.
				if (c.lower() != null || c.upper() != null) {
					errors.add(new FieldErrorItem(path + ".lower", "NOT_ALLOWED", "정확한 버전 조건에는 하한·상한을 넣지 않습니다."));
				}
			}
			case "BRANCH_ALL" -> {
				if (c.branch() == null) {
					errors.add(new FieldErrorItem(path + ".branch", "REQUIRED", "계열을 입력해 주세요."));
					return;
				}
				if (c.lower() != null || c.upper() != null || c.exact() != null) {
					errors.add(new FieldErrorItem(path + ".lower", "NOT_ALLOWED", "계열 전체 조건에는 하한·상한·정확한 버전을 넣지 않습니다."));
				}
			}
			default -> {
				return;
			}
		}
		if (ProductVersionScheme.NUMERIC_DOTTED.name().equals(scheme)) {
			numericCondition(errors, path, c);
		}
	}

	/** 숫자 점 형식 제품: 값 형식, 하한 <= 상한(같으면 양끝 포함), 계열 안의 값인지. */
	private static void numericCondition(List<FieldErrorItem> errors, String path, DraftCondition c) {
		boolean valid = true;
		for (String[] field : new String[][] { { "lower", c.lower() }, { "upper", c.upper() }, { "exact", c.exact() },
				{ "branch", c.branch() } }) {
			if (field[1] != null && !NumericVersions.isNumeric(field[1])) {
				errors.add(new FieldErrorItem(path + "." + field[0], "FORMAT",
						"이 제품은 숫자 점 형식(예: 2.39.0) 버전만 씁니다."));
				valid = false;
			}
		}
		if (!valid || !"RANGE".equals(c.kind())) {
			return;
		}
		if (c.lower() != null && c.upper() != null) {
			int order = NumericVersions.compare(c.lower(), c.upper());
			if (order > 0 || (order == 0 && !(c.lowerInclusive() && c.upperInclusive()))) {
				errors.add(new FieldErrorItem(path + ".upper", "RANGE", "하한이 상한보다 크거나 범위가 비어 있습니다."));
			}
		}
		if (c.branch() != null) {
			for (String value : new String[] { c.lower(), c.upper() }) {
				if (value != null && !NumericVersions.inBranch(value, c.branch())) {
					errors.add(new FieldErrorItem(path + ".branch", "RANGE", "하한·상한이 계열 밖의 버전입니다."));
					break;
				}
			}
		}
	}

	// ------------------------------------------------------------------ 판정 표시(D-067)

	/**
	 * 편집본의 판정 표시. 정리({@link #normalize})한 편집본을 넣는다. 순서: 후보 바뀜, 저장 검사 오류, 승인 검사 오류,
	 * 추출 표시 경고, 참고. 근거·검토 의견은 저장할 때 받으므로 표시하지 않는다({@link #saveErrors}가 따로 본다).
	 */
	static List<DraftFlag> computeFlags(DraftContent content, ApprovalContext context, ReviewSignals signals) {
		List<DraftFlag> flags = new ArrayList<>();
		if (signals.candidateChanged()) {
			flags.add(blocker(new FieldErrorItem("candidateChanged", "CHANGED",
					"다시 추출로 자동 후보가 바뀌었습니다. 후보를 비교하고 작업 내용을 보관한 뒤 저장해 주세요.")));
		}
		List<FieldErrorItem> structure = structureErrors(content, context.sourceInput(), context.reviewNote());
		structure.forEach(error -> flags.add(blocker(error)));
		if (structure.isEmpty()) {
			for (FieldErrorItem error : approvalErrors(content, context)) {
				if (isReviewNoteRequired(error)) {
					continue;
				}
				flags.add("UNCONFIRMED".equals(error.code())
						? new DraftFlag(error.code(), Severity.WARNING, error.field(), error.message(), false, false)
						: blocker(error));
			}
		}
		Set<String> acks = new HashSet<>(content.acks());
		if (signals.attachmentOnly()) {
			flags.add(ackWarning(DraftFlags.ATTACHMENT_ONLY, "receipt",
					"영향 제품이 첨부 파일에만 있다고 되어 있습니다. 첨부를 확인해 영향 제품을 넣고 [확인함]을 표시해 주세요.", acks));
		}
		if (signals.truncated()) {
			flags.add(ackWarning(DraftFlags.TRUNCATED, "receipt",
					"CVE·영향 제품이 상한(CVE 500개, 제품 300행)을 넘어 일부만 추출했습니다. 원문과 대조한 뒤 [확인함]을 표시해 주세요.",
					acks));
		}
		if (content.products().isEmpty()) {
			if (needsProducts(content, signals)) {
				// CVE·영향 제품 절이 있는 취약점 공지는 제품 없이 저장하지 않는다(D-068). 버전이 없으면 행에 설정 확인 필요를 지정한다.
				flags.add(blocker(new FieldErrorItem("products", DraftFlags.PRODUCTS_REQUIRED,
						"취약점 공지인데 영향 제품 행이 없습니다. 원문(첨부)에서 제품·버전을 입력하세요. "
								+ "버전이 적혀 있지 않으면 제품 행에 '설정 확인 필요'를 지정하세요.")));
			} else {
				flags.add(ackWarning(DraftFlags.NO_PRODUCTS, "products",
						"CVE·영향 제품이 없는 안내성 공지로 보입니다. 원문에 영향 제품·버전이 있으면 추가하고, 없으면 [확인함]을 표시해 주세요.",
						acks));
			}
		}
		if (signals.conflicts() > 0) {
			flags.add(info("CONFLICT", "conflicts", "같은 CVE·표준 제품에 조건이 다른 승인 규칙이 " + signals.conflicts()
					+ "건 있습니다. 관리자가 승인할 때 확인합니다."));
		}
		if (activeCves(content).isEmpty() && !content.products().isEmpty()) {
			flags.add(info("NO_CVE", "cves", "CVE가 없어 승인할 때 내부 ID(P27-연도-순번)를 붙입니다."));
		}
		for (int i = 0; i < content.products().size(); i++) {
			List<DraftCondition> conditions = content.products().get(i).conditions();
			for (int j = 0; j < conditions.size(); j++) {
				String path = "products[" + i + "].conditions[" + j + "].kind";
				if (conditions.get(j).flags().contains("VENDOR_SPECIFIC")) {
					flags.add(info("VENDOR_SPECIFIC", path, "제조사 고유 표기 버전입니다. 같은 표기일 때만 일치로 봅니다."));
				}
				if (conditions.get(j).flags().contains("WILDCARD")) {
					flags.add(info("WILDCARD", path, "원문에 와일드카드(*) 표기가 있습니다. 조건이 원문과 맞는지 확인해 주세요."));
				}
			}
		}
		return flags;
	}

	/**
	 * 검토 완료 저장·일괄 저장·승인을 막는 오류: 승인 불가, 확인하지 않은 확인 권장, 근거·검토 의견 없음.
	 * 오류가 없으면 빈 목록.
	 */
	static List<FieldErrorItem> saveErrors(List<DraftFlag> flags, String reviewNote) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (isBlank(reviewNote)) {
			errors.add(new FieldErrorItem("reviewNote", "REQUIRED", "근거·검토 의견을 입력해 주세요."));
		}
		for (DraftFlag flag : flags) {
			if (flag.blocking()) {
				errors.add(new FieldErrorItem(flag.path(), flag.code(), flag.message()));
			}
		}
		return errors;
	}

	/** 지금 표시되는 [확인함] 경고의 확인만 남긴다. 제품 행을 추가해 사라진 경고의 확인은 지운다(다시 생기면 다시 확인). */
	static DraftContent retainAcks(DraftContent content, ReviewSignals signals) {
		Set<String> raised = new HashSet<>();
		if (signals.attachmentOnly()) {
			raised.add(DraftFlags.ATTACHMENT_ONLY);
		}
		if (signals.truncated()) {
			raised.add(DraftFlags.TRUNCATED);
		}
		if (content.products().isEmpty() && !needsProducts(content, signals)) {
			raised.add(DraftFlags.NO_PRODUCTS);
		}
		List<String> acks = content.acks().stream().filter(raised::contains).toList();
		return acks.size() == content.acks().size() ? content
				: new DraftContent(content.cves(), content.products(), acks);
	}

	/** 영향 제품 행이 있어야 하는 공지: CVE가 하나라도 있거나(제외 포함) 본문에 영향 제품 절이 있다(D-068). */
	static boolean needsProducts(DraftContent content, ReviewSignals signals) {
		return !content.cves().isEmpty() || signals.affectedSection();
	}

	private static boolean isReviewNoteRequired(FieldErrorItem error) {
		return "reviewNote".equals(error.field()) && "REQUIRED".equals(error.code());
	}

	private static DraftFlag blocker(FieldErrorItem error) {
		return new DraftFlag(error.code(), Severity.BLOCKER, error.field(), error.message(), false, false);
	}

	private static DraftFlag ackWarning(String code, String path, String message, Set<String> acks) {
		return new DraftFlag(code, Severity.WARNING, path, message, true, acks.contains(code));
	}

	private static DraftFlag info(String code, String path, String message) {
		return new DraftFlag(code, Severity.INFO, path, message, false, false);
	}

	// ------------------------------------------------------------------ 조건 서명(상충 판단)

	/**
	 * 제품 행의 조건 서명. 조건 순서와 관계없이 같은 조건이면 같은 값이다. 설정 확인 필요도 포함한다.
	 * 저장 값(affected_product.condition_signature)과 같은 함수로 만든다.
	 */
	static String signature(DraftProduct product) {
		List<String> parts = new ArrayList<>();
		for (DraftCondition c : product.conditions()) {
			if ("RAW_ONLY".equals(c.kind())) {
				continue;
			}
			parts.add(String.join("~", c.kind(), value(c.lower()), c.lower() == null ? "" : flag(c.lowerInclusive()),
					value(c.upper()), c.upper() == null ? "" : flag(c.upperInclusive()), value(c.exact()),
					value(c.branch())));
		}
		parts.sort(null);
		if (product.configCheckRequired()) {
			parts.add("CONFIG");
		}
		return String.join(";", parts);
	}

	/** 여러 행의 서명을 한 값으로 묶는다(같은 공지의 같은 CVE·제품 행은 OR이므로 함께 비교한다). */
	static String aggregate(List<String> signatures) {
		List<String> sorted = new ArrayList<>(signatures);
		sorted.sort(null);
		return String.join("|", sorted);
	}

	/**
	 * 편집본의 (CVE, 표준 제품) 별 묶은 서명. 제외한 CVE와 표준 제품 없는 행은 뺀다.
	 * 키는 "CVE번호/제품ID"이며 순서가 일정하다(TreeMap).
	 */
	static Map<String, String> cveProductSignatures(DraftContent content) {
		Set<String> active = new HashSet<>(activeCves(content));
		Map<String, List<String>> grouped = new TreeMap<>();
		for (DraftProduct p : content.products()) {
			if (p.productId() == null) {
				continue;
			}
			String signature = signature(p);
			for (String cve : p.cveIds()) {
				if (active.contains(cve)) {
					grouped.computeIfAbsent(cve + "/" + p.productId(), key -> new ArrayList<>()).add(signature);
				}
			}
		}
		Map<String, String> result = new LinkedHashMap<>();
		grouped.forEach((key, list) -> result.put(key, aggregate(list)));
		return result;
	}

	// ------------------------------------------------------------------ 공통

	private static String value(String text) {
		return text == null ? "" : text;
	}

	private static String flag(boolean inclusive) {
		return inclusive ? "i" : "x";
	}

	static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	static String blankToNull(String value) {
		if (value == null) {
			return null;
		}
		String stripped = value.strip();
		return stripped.isEmpty() ? null : stripped;
	}

	/**
	 * 저장할 출처 입력값. 편집 탭은 원문 출처를 자동으로 채워 보이므로, 입력값이 원문 출처와 같으면
	 * 바꿔 적은 출처가 아니라고 보고 null을 돌려준다(source_input은 원문과 다를 때만 남긴다).
	 */
	static String sourceOverride(String input, String originSource) {
		String value = blankToNull(input);
		if (value == null) {
			return null;
		}
		String origin = blankToNull(originSource);
		return value.equals(origin) ? null : value;
	}

	private static void maxLength(List<FieldErrorItem> errors, String field, String value, int max) {
		if (value != null && value.codePointCount(0, value.length()) > max) {
			errors.add(new FieldErrorItem(field, "TOO_LONG", max + "자 이내로 입력해 주세요."));
		}
	}

}
