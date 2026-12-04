package com.security.persistence.advisory;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.security.persistence.type.JsonbValue;

/**
 * 공지 판 검토·편집본·승인 규칙 조회 행(V007, V008). MyBatis가 필드에 직접 값을 넣는다(setter 없음, 읽기 전용 행).
 */
public final class DraftRows {

	private DraftRows() {
	}

	/** 공지 판의 검토 상태와 공지·원문 정보. */
	public static class ReviewRow {
		public UUID id;
		public UUID advisoryId;
		public int revNo;
		public UUID receiptId;
		public UUID basedOnRevisionId;
		public String status;
		public int rowVersion;
		public String rulesVersion;
		public String sourceInput;
		public String reviewNote;
		public OffsetDateTime submittedAt;
		public String submittedByLogin;
		public OffsetDateTime decidedAt;
		public String decidedByLogin;
		public String decisionNote;
		public String deferReason;
		public UUID linkedAdvisoryId;
		public UUID linkedOriginReceiptId;
		public OffsetDateTime linkedAt;
		public String linkedByLogin;
		public boolean candidateChanged;
		/** 추출 표시: 영향 제품 절을 찾음 / 첨부만 가리킴 / 상한 초과로 일부만 담음(판정 표시에 쓴다, D-067) */
		public boolean affectedSection;
		public boolean attachmentOnly;
		public boolean truncated;
		public UUID originReceiptId;
		public String originReceiptStatus;
		public String originSource;
		public UUID internalVulnerabilityId;
		public String internalIdentifier;
		/** 이 공지에 재수신으로 연결된 다른 수신 행 수 */
		public int linkedCount;
	}

	/** 관리자 요청 목록의 검토 요청 한 행(검토 요청 상태 판). */
	public static class ReviewRequestRow {
		public UUID revisionId;
		public UUID advisoryId;
		public int revNo;
		public int rowVersion;
		/** 정정판이면 이전 승인판 ID */
		public UUID basedOnRevisionId;
		public UUID originReceiptId;
		public String reportMonth;
		public String title;
		public String source;
		public OffsetDateTime submittedAt;
		public String submittedByLogin;
		/** 편집본의 제외하지 않은 CVE 수 */
		public int cveCount;
		/** 편집본의 제품 행 수 */
		public int productCount;
		/** 이 판에서 낸 처리 대기 중인 제품 등록 요청 수 */
		public int pendingProductRequests;
	}

	public static class DraftRow {
		public UUID revisionId;
		public JsonbValue content;
		public String baseRulesVersion;
		public OffsetDateTime updatedAt;
		public String updatedByLogin;
	}

	/** 같은 CVE·같은 표준 제품의 다른 공지 승인 규칙 서명(상충 판단, D-052-3). */
	public static class SignatureRow {
		public String cveId;
		public UUID productId;
		public String productLabel;
		public UUID revisionId;
		public UUID advisoryId;
		public int revNo;
		public UUID originReceiptId;
		public String reportMonth;
		public String title;
		public String signature;
	}

	/** 공지에 재수신으로 연결된 수신 행. */
	public static class LinkedReceiptRow {
		public UUID receiptId;
		public UUID revisionId;
		public String reportMonth;
		public String originalFilename;
		public String sheetName;
		public int rowNo;
		public String status;
		public OffsetDateTime linkedAt;
		public String linkedByLogin;
	}

	/** 같은 공지 후보 행의 공지 정보(재수신 연결 대상 확인). */
	public static class LinkTargetRow {
		public UUID receiptId;
		public UUID advisoryId;
		public UUID revisionId;
		public String status;
		public UUID linkedAdvisoryId;
	}

}
