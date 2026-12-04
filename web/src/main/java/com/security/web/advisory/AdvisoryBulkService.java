package com.security.web.advisory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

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
import com.security.web.security.ActorContext;

/**
 * 추출 검토 일괄 처리(sub01 SCR-04, D-067): 여러 공지를 한 번에 검토 완료 저장(검토 요청)하거나 보류한다.
 * <ul>
 * <li>건마다 {@link AdvisoryDraftService}의 건별 메서드를 따로 호출한다. 건별 메서드가 각자 트랜잭션·row_version 확인·
 * 판정 재계산·감사를 하므로 한 건이 실패해도 다른 건은 반영된다. 이 클래스는 트랜잭션을 열지 않는다.</li>
 * <li>화면이 "저장 가능"이라고 보낸 판단은 믿지 않는다. 판정은 건별 메서드가 서버에서 다시 계산한다.</li>
 * <li>한 번에 {@value #MAX_ITEMS}건까지. 같은 판을 두 번 넣으면 거부한다.</li>
 * </ul>
 */
@Service
public class AdvisoryBulkService {

	static final int MAX_ITEMS = 100;
	static final int MAX_NOTE = 1000;

	private static final Logger log = LoggerFactory.getLogger(AdvisoryBulkService.class);

	private final AdvisoryDraftService draftService;

	public AdvisoryBulkService(AdvisoryDraftService draftService) {
		this.draftService = draftService;
	}

	@PreAuthorize("hasRole('OPERATOR')")
	public BulkResult apply(BulkCommand command, ActorContext actor) {
		String note = DraftRules.blankToNull(command.note());
		validate(command, note);
		List<BulkItemResult> results = new ArrayList<>();
		int succeeded = 0;
		for (BulkItem item : command.items()) {
			BulkItemResult result = applyOne(command.action(), item, note, actor);
			succeeded += result.ok() ? 1 : 0;
			results.add(result);
		}
		return new BulkResult(command.action(), command.items().size(), succeeded,
				command.items().size() - succeeded, results);
	}

	private BulkItemResult applyOne(BulkAction action, BulkItem item, String note, ActorContext actor) {
		DecisionCommand decision = new DecisionCommand(item.expectedRowVersion(), note);
		try {
			DraftView view = switch (action) {
				case SUBMIT -> draftService.submit(item.revisionId(), decision, actor);
				case DEFER -> draftService.defer(item.revisionId(), decision, actor);
			};
			return new BulkItemResult(item.revisionId(), true, null, view.state().rowVersion(), List.of());
		} catch (BusinessException e) {
			return new BulkItemResult(item.revisionId(), false, e.getErrorCode().name(), null, e.getFieldErrors());
		} catch (RuntimeException e) {
			// 예상하지 못한 오류도 그 건만 실패로 돌려준다. 이미 반영한 건은 되돌리지 않으므로 나머지를 계속 처리한다.
			log.error("Bulk advisory review item failed: action={}, revisionId={}", action, item.revisionId(), e);
			return new BulkItemResult(item.revisionId(), false, ErrorCode.INTERNAL_ERROR.name(), null,
					List.of(new FieldErrorItem("item", "ERROR", "처리하지 못했습니다. 잠시 뒤 이 건만 다시 시도해 주세요.")));
		}
	}

	private static void validate(BulkCommand command, String note) {
		List<FieldErrorItem> errors = new ArrayList<>();
		if (command.action() == null) {
			errors.add(new FieldErrorItem("action", "REQUIRED", "처리 종류를 고르세요."));
		}
		if (command.items().isEmpty()) {
			errors.add(new FieldErrorItem("items", "REQUIRED", "처리할 공지를 하나 이상 고르세요."));
		} else if (command.items().size() > MAX_ITEMS) {
			errors.add(new FieldErrorItem("items", "TOO_MANY", "한 번에 " + MAX_ITEMS + "건까지 처리할 수 있습니다."));
		} else {
			Set<UUID> seen = new HashSet<>();
			for (BulkItem item : command.items()) {
				if (item == null || item.revisionId() == null || item.expectedRowVersion() == null) {
					errors.add(new FieldErrorItem("items", "INVALID", "처리할 공지 정보가 올바르지 않습니다."));
					break;
				}
				if (!seen.add(item.revisionId())) {
					errors.add(new FieldErrorItem("items", "DUPLICATE", "같은 공지가 두 번 있습니다."));
					break;
				}
			}
		}
		if (command.action() == BulkAction.DEFER && note == null) {
			errors.add(new FieldErrorItem("note", "REQUIRED", "보류 사유를 입력해 주세요."));
		}
		if (note != null && note.length() > MAX_NOTE) {
			errors.add(new FieldErrorItem("note", "TOO_LONG", MAX_NOTE + "자 이내로 입력해 주세요."));
		}
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, "bulk review rejected", errors);
		}
	}

}
