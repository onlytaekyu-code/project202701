package com.security.web.advisory;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 공지 편집본(advisory_draft.content) 구조(sub01 SCR-04 편집 탭, D-049, D-052). 자동 후보와 따로 저장한다(D-049-3).
 * 저장 때는 형식·길이만 검사하고, 승인 조건은 검토 요청·승인 때 {@link DraftRules#approvalErrors}로 검사한다.
 */
public final class DraftModels {

	/** CVE 출처: 본문 추출 또는 수동 추가(사유 필수, D-052-6). */
	public static final String ORIGIN_EXTRACTED = "EXTRACTED";
	public static final String ORIGIN_MANUAL = "MANUAL";

	private DraftModels() {
	}

	/**
	 * 편집본.
	 *
	 * @param cves     CVE 목록(제외 표시 포함)
	 * @param products 영향 제품 행
	 * @param acks     담당자가 [확인함]을 표시한 확인 권장 코드({@link DraftFlags#ACK_CODES}, D-067).
	 *                 이전에 저장한 편집본에는 없다(빈 목록). 비어 있으면 JSON에 쓰지 않는다: 저장 값이 이전 형식과 같아
	 *                 코드를 되돌려도(알 수 없는 속성 거부 설정) 확인함을 쓰지 않은 편집본은 그대로 읽힌다.
	 */
	public record DraftContent(List<DraftCve> cves, List<DraftProduct> products,
			@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> acks) {

		public DraftContent {
			cves = cves == null ? List.of() : List.copyOf(cves);
			products = products == null ? List.of() : List.copyOf(products);
			acks = acks == null ? List.of() : List.copyOf(acks);
		}

		public DraftContent(List<DraftCve> cves, List<DraftProduct> products) {
			this(cves, products, List.of());
		}
	}

	/**
	 * @param cveId    CVE 번호(대문자)
	 * @param origin   EXTRACTED 또는 MANUAL
	 * @param excluded 제외(사유 필수)
	 * @param reason   수동 추가·제외 사유
	 */
	public record DraftCve(String cveId, String origin, boolean excluded, String reason) {
	}

	/**
	 * 영향 제품 행.
	 *
	 * @param candidateSeq        복사한 자동 후보 순번(직접 추가한 행은 null)
	 * @param productId           연결한 표준 제품(승인 때 필수)
	 * @param vendorRaw           원문 제조사명
	 * @param productRaw          원문 제품명
	 * @param cveIds              적용 CVE(기본은 공지의 모든 CVE, 원문 줄에 CVE가 있으면 그 CVE, D-049-2)
	 * @param qualifiers          부가 조건(OS·에디션·설정·기능) 원문
	 * @param configCheckRequired 설정 확인 필요(버전 조건 대신)
	 * @param fixedVersion        해결 버전(근거 있는 값만)
	 * @param fixedRaw            해결 버전·조치 원문
	 * @param evidenceLine        근거 줄 번호(원문 내용 기준)
	 * @param evidenceText        근거 문구
	 * @param conditions          영향 버전 조건(OR)
	 */
	public record DraftProduct(Integer candidateSeq, UUID productId, String vendorRaw, String productRaw,
			List<String> cveIds, String qualifiers, boolean configCheckRequired, String fixedVersion, String fixedRaw,
			Integer evidenceLine, String evidenceText, List<DraftCondition> conditions) {

		public DraftProduct {
			cveIds = cveIds == null ? List.of() : List.copyOf(cveIds);
			conditions = conditions == null ? List.of() : List.copyOf(conditions);
		}
	}

	/**
	 * 영향 버전 조건.
	 *
	 * @param kind      RANGE, EXACT, BRANCH_ALL, RAW_ONLY(원문만, 승인 불가)
	 * @param flags     후보 확인 표시(BRANCH_ESTIMATED 등)
	 * @param confirmed 계열 추정·확인 필요 표시를 담당자가 확인했는지(D-049-4)
	 */
	public record DraftCondition(String kind, String lower, boolean lowerInclusive, String upper,
			boolean upperInclusive, String exact, String branch, String raw, List<String> flags, boolean confirmed) {

		public DraftCondition {
			flags = flags == null ? List.of() : List.copyOf(flags);
		}
	}

	/** 승인 검사에 쓰는 표준 제품 정보. */
	public record ProductRef(UUID id, String versionScheme, boolean active) {
	}

	/**
	 * 승인 검사 입력(편집본 밖의 값).
	 *
	 * @param receiptIncomplete 1판의 수신 행이 제목·내용 일부 없음(CANDIDATE)
	 * @param sourceMissing     원문에 출처가 없음
	 * @param sourceInput       승인 전에 입력한 출처
	 * @param reviewNote        근거·검토 의견
	 * @param products          편집본이 참조하는 표준 제품
	 */
	public record ApprovalContext(boolean receiptIncomplete, boolean sourceMissing, String sourceInput,
			String reviewNote, java.util.Map<UUID, ProductRef> products) {
	}

}
