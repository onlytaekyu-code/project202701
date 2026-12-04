package com.security.persistence.advisory;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * advisory_receipt(원본 수신 행, V004). SQL은 같은 패키지 경로의 AdvisoryReceiptMapper.xml에 있다.
 * 수신 행은 append-only다(수정·삭제 트리거 거부).
 */
@Mapper
public interface AdvisoryReceiptMapper {

	/**
	 * 여러 행을 한 문장으로 추가한다. 호출 측이 한 번에 넘기는 행 수를 제한한다(바인딩 변수 상한).
	 *
	 * @return 추가한 행 수
	 */
	int insertAll(@Param("batchId") UUID batchId, @Param("actorId") UUID actorId,
			@Param("rows") List<AdvisoryReceiptWrite> rows);

	/** 업로드의 수신 행 수(상태별 합계 확인용). */
	int countByBatch(@Param("batchId") UUID batchId);

	/**
	 * 수신 행 건수(상세 목록).
	 *
	 * @param status      RECEIVED, CANDIDATE, EXCLUDED 중 하나. null이면 전체
	 * @param warningOnly true면 경고가 있는 행만
	 */
	long countReceipts(@Param("batchId") UUID batchId, @Param("status") String status,
			@Param("warningOnly") boolean warningOnly);

	/** 수신 행 목록(행 번호 순). 내용은 앞부분만. */
	List<AdvisoryReceiptRow> selectReceipts(@Param("batchId") UUID batchId, @Param("status") String status,
			@Param("warningOnly") boolean warningOnly, @Param("limit") int limit, @Param("offset") long offset);

	/** 수신 행 1건 전체(표준 필드 원문, 원본 셀). 업로드와 맞지 않으면 null. */
	AdvisoryReceiptDetailRow selectReceipt(@Param("batchId") UUID batchId, @Param("receiptId") UUID receiptId);

}
