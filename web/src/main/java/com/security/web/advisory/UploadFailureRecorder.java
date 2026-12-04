package com.security.web.advisory;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchWrite;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.web.security.ActorContext;

/**
 * 파일 내용 검사에서 거부된 업로드를 FAILED 기록으로 남긴다(SCR-06 "파일 처리 오류를 추적", V014, D-065).
 * <p>
 * 업로드 요청은 400으로 끝나 트랜잭션이 되돌려지므로, 실패 기록과 감사는 별도 트랜잭션(REQUIRES_NEW)에 저장한다.
 * 거부한 파일은 저장하지 않는다(저장 위치·저장 키 없음). 감사 detail에는 파일명·내용을 넣지 않는다.
 */
@Component
public class UploadFailureRecorder {

	private final UploadBatchMapper uploadBatchMapper;
	private final AuditService auditService;

	public UploadFailureRecorder(UploadBatchMapper uploadBatchMapper, AuditService auditService) {
		this.uploadBatchMapper = uploadBatchMapper;
		this.auditService = auditService;
	}

	/**
	 * @param batch  status FAILED, failure_reason, 파일 크기·SHA-256이 채워진 기록(저장 위치 없음)
	 * @param actor  요청 사용자
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void record(UploadBatchWrite batch, ActorContext actor) {
		if (uploadBatchMapper.insert(batch) != 1) {
			throw new IllegalStateException("insert failed upload affected no row");
		}
		auditService.record(actor.audit(AuditEntry.builder(AuditAction.IMPORT_UPLOAD, AuditObjectType.UPLOAD_BATCH,
				AuditOutcome.FAILURE))
				.objectId(batch.getId())
				.requestKey(batch.getRequestKey())
				.detail(AuditDetail.builder()
						.put("kind", batch.getKind())
						.put("reportMonth", batch.getReportMonth())
						.put("status", batch.getStatus())
						.put("fileSize", batch.getFileSize())
						.put("reason", batch.getFailureReason())
						.build())
				.build());
	}

}
