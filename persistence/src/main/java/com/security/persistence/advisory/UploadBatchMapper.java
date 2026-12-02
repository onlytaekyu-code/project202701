package com.security.persistence.advisory;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.type.JsonbValue;

/**
 * upload_batch 조회·등록(sub01 DEV-01-01), 매핑·미리보기·확정(DEV-01-02), 이력 검색(DEV-01-03). SQL은 같은 패키지 경로의 UploadBatchMapper.xml에 있다.
 */
@Mapper
public interface UploadBatchMapper {

	/** 트랜잭션 advisory lock. 같은 키의 업로드 판단을 직렬화한다(커밋·롤백 때 풀림). */
	int lockTransaction(@Param("key") String key);

	UploadBatchRow selectById(@Param("id") UUID id);

	UploadBatchRow selectByRequestKey(@Param("requestKey") String requestKey);

	/** 같은 종류·파일(SHA-256)의 적재 대상 업로드(DUPLICATE·FAILED 제외), 오래된 순. */
	List<UploadBatchRow> selectActiveBySha256(@Param("kind") String kind, @Param("fileSha256") String fileSha256);

	/** 최근 업로드(모든 상태), 최신 순. */
	List<UploadBatchRow> selectRecent(@Param("kind") String kind, @Param("limit") int limit);

	int insert(UploadBatchWrite batch);

	/** 매핑·미리보기·확정 처리용으로 업로드 기록을 잠그고 읽는다(같은 트랜잭션 안). */
	UploadBatchRow selectByIdForUpdate(@Param("id") UUID id);

	/**
	 * 미리보기 결과 저장: 시트·헤더 행·매핑·요약을 바꾸고 상태 PREVIEWED, revision을 올린다.
	 * expectedRevision이 맞을 때만 반영한다(0이면 충돌).
	 */
	int updatePreview(@Param("id") UUID id, @Param("expectedRevision") long expectedRevision,
			@Param("sheetIndex") int sheetIndex, @Param("headerRow") int headerRow,
			@Param("fieldMap") JsonbValue fieldMap,
			@Param("headerFingerprint") String headerFingerprint, @Param("saveTemplate") boolean saveTemplate,
			@Param("previewSummary") JsonbValue previewSummary,
			@Param("actorId") UUID actorId);

	/** 확정 적재 완료: 상태 COMMITTED, 확정 정보 기록, revision을 올린다. expectedRevision이 맞을 때만 반영한다. */
	int updateCommitted(@Param("id") UUID id, @Param("expectedRevision") long expectedRevision,
			@Param("importMappingId") UUID importMappingId, @Param("commitRequestKey") String commitRequestKey,
			@Param("previewSummary") JsonbValue previewSummary,
			@Param("actorId") UUID actorId);

	/** DB 현재 시각(목록 응답 asOf). */
	OffsetDateTime selectNow();

	/** 이력 검색 건수. */
	long countHistory(UploadHistoryCriteria criteria);

	/** 이력 검색(최신 등록 순). */
	List<UploadBatchRow> selectHistory(UploadHistoryCriteria criteria);

	/** 이 업로드를 원래 업로드로 가리키는 중복 기록(오래된 순, 최대 limit건). */
	List<UploadBatchRow> selectDuplicatesOf(@Param("id") UUID id, @Param("limit") int limit);

}
