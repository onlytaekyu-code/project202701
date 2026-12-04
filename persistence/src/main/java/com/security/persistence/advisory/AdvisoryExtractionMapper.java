package com.security.persistence.advisory;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 공지 등록·후보 추출·추출 검토 조회(sub01 DEV-02-01, V005).
 */
@Mapper
public interface AdvisoryExtractionMapper {

	// ------------------------------------------------------------------ 수신 행

	/** 수신 행 원문과 업로드 정보. 없으면 null. */
	ReviewReceiptRow selectReceipt(@Param("receiptId") UUID receiptId);

	/** 업로드의 추출 대상(정상·후보) 수신 행 중 아직 공지로 등록하지 않은 행(행 번호 순, 최대 limit). */
	List<UUID> selectUnextractedReceiptIds(@Param("batchId") UUID batchId, @Param("limit") int limit);

	/** 자동 편집본이 없는 1판 초안의 수신 행(D-067). */
	List<UUID> selectReceiptIdsWithoutDraft(@Param("batchId") UUID batchId, @Param("limit") int limit);

	/** 지금과 다른 추출 규칙 버전으로 추출한 1판 초안의 수신 행(D-068, 일괄 추출이 다시 추출한다). */
	List<UUID> selectOutdatedDraftReceiptIds(@Param("batchId") UUID batchId, @Param("rulesVersion") String rulesVersion,
			@Param("limit") int limit);

	/** 같은 출처·제목(앞뒤 공백·대소문자 무시)의 다른 수신 행. 적재 완료 업로드의 정상·후보 행만. */
	List<SameAdvisoryRow> selectSameAdvisoryCandidates(@Param("receiptId") UUID receiptId,
			@Param("title") String title, @Param("source") String source, @Param("limit") int limit);

	// ------------------------------------------------------------------ 공지·판

	/** 수신 행을 근거로 하는 공지 판. 없으면 null. */
	AdvisoryRevisionRow selectRevisionByReceipt(@Param("receiptId") UUID receiptId);

	/** @return 새 공지 ID */
	UUID insertAdvisory(@Param("originReceiptId") UUID originReceiptId, @Param("actorId") UUID actorId);

	/** 1판(DRAFT) 등록. @return 새 판 ID */
	UUID insertRevision(@Param("advisoryId") UUID advisoryId, @Param("receiptId") UUID receiptId,
			@Param("rulesVersion") String rulesVersion, @Param("cveCount") int cveCount,
			@Param("candidateCount") int candidateCount, @Param("affectedSection") boolean affectedSection,
			@Param("attachmentOnly") boolean attachmentOnly, @Param("truncated") boolean truncated,
			@Param("actorId") UUID actorId);

	/**
	 * 다시 추출: DRAFT이고 row_version이 같을 때만 추출 정보를 바꾸고 row_version을 올린다.
	 *
	 * @return 바뀐 행 수(0이면 상태·버전 불일치)
	 */
	int updateRevisionExtraction(@Param("revisionId") UUID revisionId,
			@Param("expectedRowVersion") int expectedRowVersion, @Param("rulesVersion") String rulesVersion,
			@Param("cveCount") int cveCount, @Param("candidateCount") int candidateCount,
			@Param("affectedSection") boolean affectedSection, @Param("attachmentOnly") boolean attachmentOnly,
			@Param("truncated") boolean truncated, @Param("actorId") UUID actorId);

	// ------------------------------------------------------------------ 후보

	int deleteCveCandidates(@Param("revisionId") UUID revisionId);

	int deleteAffectedCandidates(@Param("revisionId") UUID revisionId);

	/** 호출 측이 한 번에 500행 이하로 넘긴다. */
	int insertCveCandidates(@Param("revisionId") UUID revisionId, @Param("rows") List<AdvisoryCveCandidate> rows);

	/** 호출 측이 한 번에 300행 이하로 넘긴다. */
	int insertAffectedCandidates(@Param("revisionId") UUID revisionId,
			@Param("rows") List<AdvisoryAffectedCandidate> rows);

	List<AdvisoryCveCandidate> selectCveCandidates(@Param("revisionId") UUID revisionId);

	List<AdvisoryAffectedCandidate> selectAffectedCandidates(@Param("revisionId") UUID revisionId);

	// ------------------------------------------------------------------ 목록

	long countReviews(ReviewSearchCriteria criteria);

	List<ReviewListRow> selectReviews(ReviewSearchCriteria criteria);

}
