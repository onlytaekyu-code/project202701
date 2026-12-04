package com.security.persistence.advisory;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.advisory.DraftRows.DraftRow;
import com.security.persistence.advisory.DraftRows.LinkTargetRow;
import com.security.persistence.advisory.DraftRows.LinkedReceiptRow;
import com.security.persistence.advisory.DraftRows.ReviewRequestRow;
import com.security.persistence.advisory.DraftRows.ReviewRow;
import com.security.persistence.advisory.DraftRows.SignatureRow;
import com.security.persistence.type.JsonbValue;

/**
 * 공지 편집본·검토 요청·승인·재수신 연결·정정판(sub01 DEV-02-02·03, SCR-04·05, V007·V008).
 * 상태 변경은 모두 상태와 row_version을 조건으로 한 UPDATE이며, 0행이면 서비스가 409로 바꾼다.
 */
@Mapper
public interface AdvisoryDraftMapper {

	// ------------------------------------------------------------------ 판

	ReviewRow selectReview(@Param("revisionId") UUID revisionId);

	/** 판 잠금(행 잠금). */
	ReviewRow selectReviewForUpdate(@Param("revisionId") UUID revisionId);

	/** 관리자 요청 목록의 검토 요청(승인 대기) 수. */
	long countReviewRequests();

	/** 관리자 요청 목록의 검토 요청(승인 대기), 먼저 요청한 판부터. */
	List<ReviewRequestRow> selectReviewRequests(@Param("limit") int limit, @Param("offset") long offset);

	/** 공지의 1판 ID(자동 후보가 있는 판). */
	UUID selectFirstRevisionId(@Param("advisoryId") UUID advisoryId);

	/** 공지의 가장 최근 판 번호. */
	int selectMaxRevNo(@Param("advisoryId") UUID advisoryId);

	/** 공지의 승인판. 없으면 null. */
	UUID selectApprovedRevisionId(@Param("advisoryId") UUID advisoryId);

	/** 공지의 진행 중인 판(DRAFT·REVIEW_REQUIRED·DEFERRED). 없으면 null. */
	UUID selectOpenRevisionId(@Param("advisoryId") UUID advisoryId);

	/** 편집본 저장: 초안(DRAFT)이고 row_version이 같을 때 출처 입력·검토 의견을 바꾸고 row_version을 올린다. 후보 변경 표시를 지운다. */
	int touchDraft(@Param("revisionId") UUID revisionId, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("sourceInput") String sourceInput, @Param("reviewNote") String reviewNote,
			@Param("actorId") UUID actorId);

	/**
	 * 상태 전이. from 상태이고 row_version이 같을 때만 바꾼다.
	 *
	 * @param submitted    검토 요청 시각·요청자를 기록
	 * @param decided      관리자 결정 시각·결정자·메모를 기록
	 * @param decisionNote 반려 사유 또는 상충 확인 사유
	 * @param deferReason  추가자료 필요 사유(DEFERRED로 바꿀 때)
	 */
	int transition(@Param("revisionId") UUID revisionId, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("fromStatuses") Collection<String> fromStatuses, @Param("toStatus") String toStatus,
			@Param("submitted") boolean submitted, @Param("decided") boolean decided,
			@Param("decisionNote") String decisionNote, @Param("deferReason") String deferReason,
			@Param("actorId") UUID actorId);

	/** 다시 추출로 후보가 바뀜(편집본이 있을 때). */
	int markCandidateChanged(@Param("revisionId") UUID revisionId);

	/** 정정판 승인: 같은 공지의 이전 승인판을 SUPERSEDED로 바꾼다. */
	int supersedeApproved(@Param("advisoryId") UUID advisoryId, @Param("actorId") UUID actorId);

	int setLink(@Param("revisionId") UUID revisionId, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("linkedAdvisoryId") UUID linkedAdvisoryId, @Param("actorId") UUID actorId);

	int clearLink(@Param("revisionId") UUID revisionId, @Param("expectedRowVersion") int expectedRowVersion,
			@Param("actorId") UUID actorId);

	/** 재수신 연결 대상: 수신 행의 공지와 최근 판. 공지로 등록하지 않았으면 null. */
	LinkTargetRow selectLinkTarget(@Param("receiptId") UUID receiptId);

	List<LinkedReceiptRow> selectLinkedReceipts(@Param("advisoryId") UUID advisoryId);

	/** 정정판(DRAFT) 등록. 추출 정보는 복사한 승인판 값. @return 새 판 ID */
	UUID insertCorrection(@Param("advisoryId") UUID advisoryId, @Param("revNo") int revNo,
			@Param("basedOnRevisionId") UUID basedOnRevisionId, @Param("actorId") UUID actorId);

	// ------------------------------------------------------------------ 편집본

	DraftRow selectDraft(@Param("revisionId") UUID revisionId);

	int insertDraft(@Param("revisionId") UUID revisionId, @Param("content") JsonbValue content,
			@Param("baseRulesVersion") String baseRulesVersion, @Param("actorId") UUID actorId);

	int updateDraft(@Param("revisionId") UUID revisionId, @Param("content") JsonbValue content,
			@Param("actorId") UUID actorId);

	/** 다시 추출로 편집본을 새 후보로 다시 만들었을 때 "후보 바뀜" 표시를 지운다(D-068). */
	int clearCandidateChanged(@Param("revisionId") UUID revisionId);

	// ------------------------------------------------------------------ 승인 규칙

	/** 효력 종료한 영향 제품 행의 순번(정정판 복사에서 뺀다). */
	List<Integer> selectRetiredSeqs(@Param("revisionId") UUID revisionId);

	/** 같은 CVE·표준 제품의 다른 공지 승인판 규칙 서명(효력 종료 제외). */
	List<SignatureRow> selectApprovedSignatures(@Param("cveIds") Collection<String> cveIds,
			@Param("productIds") Collection<UUID> productIds, @Param("advisoryId") UUID advisoryId);

	/** 취약점 등록(이미 있으면 그대로). */
	int insertVulnerability(@Param("identifier") String identifier, @Param("identifierType") String identifierType,
			@Param("actorId") UUID actorId);

	UUID selectVulnerabilityId(@Param("identifier") String identifier, @Param("identifierType") String identifierType);

	/** 연도별 내부 ID 순번을 하나 올리고 새 순번을 돌려준다. */
	int nextInternalNo(@Param("year") int year);

	int setInternalVulnerability(@Param("advisoryId") UUID advisoryId, @Param("vulnerabilityId") UUID vulnerabilityId);

	String selectIdentifier(@Param("vulnerabilityId") UUID vulnerabilityId);

	int insertAdvisoryVulnerability(@Param("revisionId") UUID revisionId,
			@Param("vulnerabilityId") UUID vulnerabilityId, @Param("origin") String origin,
			@Param("reason") String reason);

	UUID insertAffectedProduct(@Param("revisionId") UUID revisionId, @Param("seq") int seq,
			@Param("productId") UUID productId, @Param("vendorRaw") String vendorRaw,
			@Param("productRaw") String productRaw, @Param("qualifiers") String qualifiers,
			@Param("configCheckRequired") boolean configCheckRequired, @Param("fixedVersion") String fixedVersion,
			@Param("fixedRaw") String fixedRaw, @Param("evidenceLine") Integer evidenceLine,
			@Param("evidenceText") String evidenceText, @Param("conditionSignature") String conditionSignature,
			@Param("actorId") UUID actorId);

	int insertAffectedProductVulnerabilities(@Param("affectedProductId") UUID affectedProductId,
			@Param("vulnerabilityIds") Collection<UUID> vulnerabilityIds);

	/** 조건 한 줄. rows의 원소는 {@link VersionRuleWrite}. */
	int insertVersionRules(@Param("affectedProductId") UUID affectedProductId,
			@Param("rows") List<VersionRuleWrite> rows);

}
