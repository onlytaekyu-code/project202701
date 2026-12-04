package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.persistence.advisory.AdvisoryReceiptMapper;
import com.security.persistence.advisory.ImportMappingMapper;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.audit.AuditService;
import com.security.web.advisory.AdvisoryMappingModels.CommitCommand;
import com.security.web.advisory.AdvisoryMappingModels.CommitResult;
import com.security.web.advisory.AdvisoryMappingModels.PreviewCommand;
import com.security.web.security.ActorContext;

import tools.jackson.databind.json.JsonMapper;

/**
 * 필드 매핑·확정 적재 서비스(SCR-03, DEV-01-02)의 상태·동시성 판단(TC-17). 파일을 읽기 전에 끝나는 경로만 확인한다.
 */
class AdvisoryMappingServiceTest {

	private final UploadBatchMapper uploadBatchMapper = mock(UploadBatchMapper.class);
	private final ImportMappingMapper importMappingMapper = mock(ImportMappingMapper.class);
	private final AdvisoryReceiptMapper receiptMapper = mock(AdvisoryReceiptMapper.class);
	private final AdvisoryFileStore fileStore = mock(AdvisoryFileStore.class);
	private final AdvisoryRowReader rowReader = mock(AdvisoryRowReader.class);
	private final AuditService auditService = mock(AuditService.class);
	private final AdvisoryMappingService service = new AdvisoryMappingService(uploadBatchMapper, importMappingMapper,
			receiptMapper, fileStore, rowReader, auditService, JsonMapper.builder().build());

	private final ActorContext actor = new ActorContext(UUID.randomUUID(), "operator", "127.0.0.1", "trace-1");

	@Test
	void sameCommitRequestBySameUserReturnsCommittedResult() {
		UploadBatchRow batch = batch("COMMITTED", 3);
		batch.setCommitRequestKey("commit-1");
		batch.setCommittedBy(actor.userId());
		batch.setCommittedAt(OffsetDateTime.now());
		when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);
		when(receiptMapper.countByBatch(batch.getId())).thenReturn(12);

		CommitResult result = service.commit(batch.getId(), new CommitCommand(3, "commit-1"), actor);

		assertThat(result.replayed()).isTrue();
		assertThat(result.receiptRows()).isEqualTo(12);
		verify(receiptMapper, never()).insertAll(any(), any(), any());
		verifyNoInteractions(rowReader);
	}

	@Test
	void alreadyCommittedBatchRejectsAnotherCommit() {
		UploadBatchRow batch = batch("COMMITTED", 3);
		batch.setCommitRequestKey("commit-1");
		batch.setCommittedBy(UUID.randomUUID());
		when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);

		assertConflict(() -> service.commit(batch.getId(), new CommitCommand(3, "commit-2"), actor),
				ErrorCode.STATE_CONFLICT);
		verify(receiptMapper, never()).insertAll(any(), any(), any());
	}

	@Test
	void commitNeedsPreview() {
		UploadBatchRow batch = batch("RECEIVED", 1);
		when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);

		assertConflict(() -> service.commit(batch.getId(), new CommitCommand(1, "commit-1"), actor),
				ErrorCode.STATE_CONFLICT);
		verifyNoInteractions(rowReader);
	}

	@Test
	void commitWithOldPreviewRevisionIsRejected() {
		UploadBatchRow batch = batch("PREVIEWED", 5);
		when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);

		assertConflict(() -> service.commit(batch.getId(), new CommitCommand(4, "commit-1"), actor),
				ErrorCode.REVISION_CONFLICT);
		verifyNoInteractions(rowReader);
		verify(uploadBatchMapper, never()).updateCommitted(any(), anyLong(), any(), any(), any(), any());
	}

	@Test
	void previewWithOldRevisionIsRejected() {
		UploadBatchRow batch = batch("PREVIEWED", 5);
		when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);

		assertConflict(() -> service.preview(batch.getId(),
				new PreviewCommand(0, 1, Map.of("title", 1, "content", 2), false, 4), actor),
				ErrorCode.REVISION_CONFLICT);
		verifyNoInteractions(rowReader);
	}

	@Test
	void duplicateOrFailedBatchCannotBePreviewed() {
		for (String status : new String[] { "DUPLICATE", "FAILED", "COMMITTED" }) {
			UploadBatchRow batch = batch(status, 1);
			when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);

			assertConflict(() -> service.preview(batch.getId(),
					new PreviewCommand(0, 1, Map.of("title", 1, "content", 2), false, 1), actor),
					ErrorCode.STATE_CONFLICT);
		}
		verifyNoInteractions(rowReader);
	}

	@Test
	void otherKindIsNotFound() {
		UploadBatchRow batch = batch("PREVIEWED", 1);
		batch.setKind("OTHER");
		when(uploadBatchMapper.selectByIdForUpdate(batch.getId())).thenReturn(batch);

		assertConflict(() -> service.commit(batch.getId(), new CommitCommand(1, "commit-1"), actor), ErrorCode.NOT_FOUND);
	}

	// ------------------------------------------------------------------ 가상 값

	private static void assertConflict(ThrowingCallable call, ErrorCode code) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(code));
	}

	private static UploadBatchRow batch(String status, long revision) {
		UploadBatchRow row = new UploadBatchRow();
		row.setId(UUID.randomUUID());
		row.setKind("ADVISORY");
		row.setReportMonth("2026-11");
		row.setOriginalFilename("가상 공지.xlsx");
		row.setFileSha256("b".repeat(64));
		row.setStatus(status);
		row.setRevision(revision);
		row.setSheetIndex(0);
		row.setHeaderRow(1);
		row.setCreatedBy(UUID.randomUUID());
		row.setCreatedAt(OffsetDateTime.now());
		return row;
	}

}
