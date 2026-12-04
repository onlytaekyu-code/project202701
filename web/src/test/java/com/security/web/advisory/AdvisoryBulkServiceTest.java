package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.web.advisory.DraftViews.BulkAction;
import com.security.web.advisory.DraftViews.BulkCommand;
import com.security.web.advisory.DraftViews.BulkItem;
import com.security.web.advisory.DraftViews.BulkItemResult;
import com.security.web.advisory.DraftViews.BulkResult;
import com.security.web.advisory.DraftViews.DecisionCommand;
import com.security.web.advisory.DraftViews.DraftView;
import com.security.web.advisory.DraftViews.ReviewState;
import com.security.web.security.ActorContext;

/**
 * 추출 검토 일괄 처리(D-067): 건별로 따로 반영하고, 실패한 건은 이유와 함께 돌려주며 나머지는 계속 처리한다.
 * 판정은 건별 서비스가 다시 계산하므로 여기서는 호출·결과 조립·입력 검사만 확인한다(가상 값).
 */
class AdvisoryBulkServiceTest {

	private final AdvisoryDraftService draftService = mock(AdvisoryDraftService.class);
	private final AdvisoryBulkService service = new AdvisoryBulkService(draftService);
	private final ActorContext actor = new ActorContext(UUID.randomUUID(), "operator", "127.0.0.1", "trace-1");

	@Test
	void submitsEachItemAndReportsBlockedItemWithoutStoppingOthers() {
		UUID ok = UUID.randomUUID();
		UUID blocked = UUID.randomUUID();
		UUID conflict = UUID.randomUUID();
		when(draftService.submit(eq(ok), any(), eq(actor))).thenReturn(view(ok, 8));
		when(draftService.submit(eq(blocked), any(), eq(actor))).thenThrow(new BusinessException(
				ErrorCode.VALIDATION_FAILED, "submit rejected",
				List.of(new FieldErrorItem("products[0].productId", "REQUIRED", "표준 제품을 연결해 주세요."))));
		when(draftService.submit(eq(conflict), any(), eq(actor)))
				.thenThrow(new BusinessException(ErrorCode.REVISION_CONFLICT, "row version mismatch"));

		BulkResult result = service.apply(new BulkCommand(BulkAction.SUBMIT,
				List.of(new BulkItem(blocked, 3), new BulkItem(ok, 7), new BulkItem(conflict, 1)), " 원문 대조 완료 "),
				actor);

		assertThat(result.requested()).isEqualTo(3);
		assertThat(result.succeeded()).isEqualTo(1);
		assertThat(result.failed()).isEqualTo(2);
		assertThat(result.results()).extracting(BulkItemResult::revisionId).containsExactly(blocked, ok, conflict);
		assertThat(result.results().get(0).code()).isEqualTo("VALIDATION_FAILED");
		assertThat(result.results().get(0).errors()).extracting(FieldErrorItem::field)
				.containsExactly("products[0].productId");
		assertThat(result.results().get(1).ok()).isTrue();
		assertThat(result.results().get(1).rowVersion()).isEqualTo(8);
		assertThat(result.results().get(2).code()).isEqualTo("REVISION_CONFLICT");

		ArgumentCaptor<DecisionCommand> captor = ArgumentCaptor.forClass(DecisionCommand.class);
		verify(draftService).submit(eq(ok), captor.capture(), eq(actor));
		assertThat(captor.getValue().expectedRowVersion()).isEqualTo(7);
		assertThat(captor.getValue().reason()).isEqualTo("원문 대조 완료");
	}

	@Test
	void unexpectedErrorFailsOnlyThatItem() {
		UUID broken = UUID.randomUUID();
		UUID ok = UUID.randomUUID();
		when(draftService.defer(eq(broken), any(), eq(actor))).thenThrow(new IllegalStateException("virtual failure"));
		when(draftService.defer(eq(ok), any(), eq(actor))).thenReturn(view(ok, 2));

		BulkResult result = service.apply(new BulkCommand(BulkAction.DEFER,
				List.of(new BulkItem(broken, 1), new BulkItem(ok, 1)), "첨부 확인 필요"), actor);

		assertThat(result.results()).extracting(BulkItemResult::ok).containsExactly(false, true);
		assertThat(result.results().get(0).code()).isEqualTo("INTERNAL_ERROR");
	}

	@Test
	void deferNeedsReason() {
		assertRejected(new BulkCommand(BulkAction.DEFER, List.of(new BulkItem(UUID.randomUUID(), 1)), "  "),
				"note:REQUIRED");
	}

	@Test
	void rejectsEmptyTooManyDuplicateAndIncompleteItems() {
		UUID id = UUID.randomUUID();
		assertRejected(new BulkCommand(BulkAction.SUBMIT, List.of(), null), "items:REQUIRED");
		List<BulkItem> many = new ArrayList<>();
		for (int i = 0; i <= AdvisoryBulkService.MAX_ITEMS; i++) {
			many.add(new BulkItem(UUID.randomUUID(), 1));
		}
		assertRejected(new BulkCommand(BulkAction.SUBMIT, many, null), "items:TOO_MANY");
		assertRejected(new BulkCommand(BulkAction.SUBMIT, List.of(new BulkItem(id, 1), new BulkItem(id, 1)), null),
				"items:DUPLICATE");
		assertRejected(new BulkCommand(BulkAction.SUBMIT, List.of(new BulkItem(id, null)), null), "items:INVALID");
		assertRejected(new BulkCommand(null, List.of(new BulkItem(id, 1)), null), "action:REQUIRED");
		verifyNoInteractions(draftService);
	}

	// ------------------------------------------------------------------ 가상 값

	private void assertRejected(BulkCommand command, String expected) {
		assertThatThrownBy(() -> service.apply(command, actor)).isInstanceOfSatisfying(BusinessException.class, e -> {
			assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
			assertThat(e.getFieldErrors()).extracting(err -> err.field() + ":" + err.code()).contains(expected);
		});
	}

	private static DraftView view(UUID revisionId, int rowVersion) {
		ReviewState state = new ReviewState(revisionId, UUID.randomUUID(), 1, UUID.randomUUID(), null,
				"REVIEW_REQUIRED", rowVersion, null, "확인", false, false, null, null, null, null, null, null, null,
				null, null, null, false, null, 0, "가상 기관");
		return new DraftView(state, null, null, null, null, List.of(), List.of(), List.of(), List.of(), null, null,
				null);
	}

}
