package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.advisory.UploadBatchMapper;
import com.security.persistence.advisory.UploadBatchRow;
import com.security.persistence.advisory.UploadBatchWrite;
import com.security.persistence.audit.AuditService;
import com.security.web.advisory.AdvisoryFileStore.TempFile;
import com.security.web.advisory.AdvisoryImportModels.UploadCommand;
import com.security.web.advisory.AdvisoryImportModels.UploadResult;
import com.security.web.security.ActorContext;
import com.security.web.setting.StorageSettingsService;

import tools.jackson.databind.json.JsonMapper;

/**
 * 공지 업로드 서비스(SCR-02, DEV-01-01): 요청 키 재요청, 다른 사용자 요청 키, 같은 파일 중복, 다른 기준월 확인,
 * 형식 검사 거부의 실패 기록(D-065). DB·파일 없이 협력 객체를 대신해 확인한다(가상 값만 사용).
 */
class AdvisoryImportServiceTest {

	private static final String SHA = "a".repeat(64);
	private static final Path ROOT = Path.of("virtual-root");
	private static final Path TEMP = Path.of("virtual-root", "tmp", "upload.part");

	private final UploadBatchMapper mapper = mock(UploadBatchMapper.class);
	private final AdvisoryFileStore fileStore = mock(AdvisoryFileStore.class);
	private final AdvisoryWorkbookInspector inspector = mock(AdvisoryWorkbookInspector.class);
	private final StorageSettingsService storage = mock(StorageSettingsService.class);
	private final AuditService auditService = mock(AuditService.class);
	private final UploadFailureRecorder failureRecorder = mock(UploadFailureRecorder.class);
	private final AdvisoryImportService service = new AdvisoryImportService(mapper, fileStore, inspector, storage,
			auditService, failureRecorder, JsonMapper.builder().build());

	private final ActorContext actor = new ActorContext(UUID.randomUUID(), "operator", "127.0.0.1", "trace-1");
	private final String month = YearMonth.now(ZoneId.of("Asia/Seoul")).minusMonths(1).toString();
	private final Map<UUID, UploadBatchRow> stored = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception {
		when(storage.requireRoot()).thenReturn(ROOT);
		when(fileStore.receive(eq(ROOT), any(InputStream.class))).thenReturn(new TempFile(TEMP, 2048, SHA));
		when(mapper.insert(any(UploadBatchWrite.class))).thenAnswer(invocation -> {
			UploadBatchWrite write = invocation.getArgument(0);
			UUID id = UUID.randomUUID();
			write.setId(id);
			stored.put(id, rowOf(write, id));
			return 1;
		});
		when(mapper.selectById(any(UUID.class))).thenAnswer(invocation -> stored.get(invocation.getArgument(0)));
		when(mapper.selectActiveBySha256(anyString(), anyString())).thenReturn(List.of());
	}

	@Test
	void sameRequestKeyBySameUserReturnsPreviousResult() {
		UploadBatchRow previous = row("RECEIVED", actor.userId(), month);
		when(mapper.selectByRequestKey("key-1")).thenReturn(previous);

		UploadResult result = service.upload(command("key-1", false), file(), actor);

		assertThat(result.replayed()).isTrue();
		assertThat(result.batch().id()).isEqualTo(previous.getId());
		verifyNoInteractions(fileStore, inspector);
		verify(mapper, never()).insert(any());
	}

	@Test
	void requestKeyOfAnotherUserIsRejected() {
		when(mapper.selectByRequestKey("key-1")).thenReturn(row("RECEIVED", UUID.randomUUID(), month));

		assertThatThrownBy(() -> service.upload(command("key-1", false), file(), actor))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_REQUEST));
		verify(auditService).recordIndependently(any());
		verifyNoInteractions(fileStore);
	}

	@Test
	void sameFileSameMonthIsRecordedAsDuplicateWithoutStoringFile() throws Exception {
		UploadBatchRow original = row("COMMITTED", UUID.randomUUID(), month);
		stored.put(original.getId(), original);
		when(mapper.selectActiveBySha256("ADVISORY", SHA)).thenReturn(List.of(original));

		UploadResult result = service.upload(command("key-2", false), file(), actor);

		assertThat(result.batch().status()).isEqualTo("DUPLICATE");
		assertThat(result.batch().duplicateOf()).isEqualTo(original.getId());
		assertThat(result.duplicateOf().id()).isEqualTo(original.getId());
		verify(fileStore, never()).promote(any(), any(), any());
		verify(fileStore).deleteQuietly(TEMP);
		verifyNoInteractions(inspector);
	}

	@Test
	void sameFileOtherMonthNeedsConfirmation() {
		String otherMonth = YearMonth.parse(month).minusMonths(1).toString();
		when(mapper.selectActiveBySha256("ADVISORY", SHA)).thenReturn(List.of(row("RECEIVED", actor.userId(), otherMonth)));

		assertThatThrownBy(() -> service.upload(command("key-3", false), file(), actor))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFIRMATION_REQUIRED);
					assertThat(e.getFieldErrors()).extracting(FieldErrorItem::code).containsExactly("SAME_FILE_OTHER_MONTH");
				});
		verify(mapper, never()).insert(any());
		verify(fileStore).deleteQuietly(TEMP);
	}

	@Test
	void rejectedWorkbookIsRecordedAsFailedWithoutStoredFile() throws Exception {
		when(inspector.inspect(TEMP)).thenThrow(new WorkbookRejectedException(WorkbookRejectedException.Reason.ENCRYPTED));

		assertThatThrownBy(() -> service.upload(command("key-4", false), file(), actor))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
					FieldErrorItem error = e.getFieldErrors().get(0);
					assertThat(error.field()).isEqualTo("file");
					assertThat(error.code()).isEqualTo("ENCRYPTED");
					assertThat(error.message()).contains("실패로 기록");
				});

		ArgumentCaptor<UploadBatchWrite> captor = ArgumentCaptor.forClass(UploadBatchWrite.class);
		verify(failureRecorder).record(captor.capture(), eq(actor));
		UploadBatchWrite failed = captor.getValue();
		assertThat(failed.getStatus()).isEqualTo("FAILED");
		assertThat(failed.getFailureReason()).isEqualTo("ENCRYPTED");
		assertThat(failed.getStorageRoot()).isNull();
		assertThat(failed.getStorageKey()).isNull();
		assertThat(failed.getFileSha256()).isEqualTo(SHA);
		assertThat(failed.getRequestKey()).isEqualTo("key-4");
		verify(fileStore, never()).promote(any(), any(), any());
		verify(fileStore).deleteQuietly(TEMP);
		verify(mapper, never()).insert(any());
	}

	@Test
	void failureRecordErrorStillAnswersWithRejection() throws Exception {
		when(inspector.inspect(TEMP)).thenThrow(new WorkbookRejectedException(WorkbookRejectedException.Reason.UNREADABLE));
		doThrow(new IllegalStateException("db down")).when(failureRecorder).record(any(), any());

		assertThatThrownBy(() -> service.upload(command("key-5", false), file(), actor))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
					assertThat(e.getFieldErrors().get(0).code()).isEqualTo("UNREADABLE");
					assertThat(e.getFieldErrors().get(0).message()).doesNotContain("실패로 기록");
				});
	}

	@Test
	void sameRequestKeyOfFailedUploadAnswersSameRejection() {
		UploadBatchRow failed = row("FAILED", actor.userId(), month);
		failed.setFailureReason("MACRO_NOT_ALLOWED");
		when(mapper.selectByRequestKey("key-6")).thenReturn(failed);

		assertThatThrownBy(() -> service.upload(command("key-6", false), file(), actor))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
					assertThat(e.getFieldErrors().get(0).code()).isEqualTo("MACRO_NOT_ALLOWED");
				});
		verifyNoInteractions(fileStore, inspector, failureRecorder);
	}

	// ------------------------------------------------------------------ 가상 값

	private UploadCommand command(String requestKey, boolean confirmOtherMonth) {
		return new UploadCommand(month, null, requestKey, confirmOtherMonth);
	}

	private static MockMultipartFile file() {
		return new MockMultipartFile("file", "가상 공지.xlsx",
				"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", new byte[2048]);
	}

	private static UploadBatchRow row(String status, UUID createdBy, String reportMonth) {
		UploadBatchRow row = new UploadBatchRow();
		row.setId(UUID.randomUUID());
		row.setKind("ADVISORY");
		row.setReportMonth(reportMonth);
		row.setOriginalFilename("가상 공지.xlsx");
		row.setFileSize(2048);
		row.setFileSha256(SHA);
		row.setStatus(status);
		row.setCreatedBy(createdBy);
		row.setCreatedByLogin("operator");
		row.setCreatedAt(OffsetDateTime.now());
		return row;
	}

	private static UploadBatchRow rowOf(UploadBatchWrite write, UUID id) {
		UploadBatchRow row = row(write.getStatus(), write.getActorId(), write.getReportMonth());
		row.setId(id);
		row.setDuplicateOf(write.getDuplicateOf());
		row.setFailureReason(write.getFailureReason());
		return row;
	}

}
