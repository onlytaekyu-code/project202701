package com.security.web.inventory;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.common.error.BusinessException;
import com.security.common.error.ErrorCode;
import com.security.common.error.FieldErrorItem;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.inventory.InventoryRows.HistoryRow;
import com.security.persistence.type.JsonbValue;
import com.security.web.inventory.InventoryModels.HistoryView;
import com.security.web.security.ActorContext;

import tools.jackson.databind.json.JsonMapper;

/**
 * 조직·자산·공통코드 서비스가 함께 쓰는 도구: 이력 값(jsonb) 만들기, 감사 기록, 공통 검사.
 * 감사 detail에는 ID·코드·상태만 넣고 이름·메모 같은 업무 원문은 넣지 않는다(이력 테이블에 남김).
 */
@Component
class InventorySupport {

	static final int HISTORY_LIMIT = 50;

	private final AuditService auditService;
	private final JsonMapper jsonMapper;

	InventorySupport(AuditService auditService, JsonMapper jsonMapper) {
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
	}

	JsonbValue json(Map<String, ?> map) {
		return map == null ? null : new JsonbValue(jsonMapper.writeValueAsString(map));
	}

	void audit(ActorContext actor, AuditAction action, AuditObjectType type, Object id, AuditDetail detail) {
		AuditEntry.Builder builder = actor.audit(AuditEntry.builder(action, type, AuditOutcome.SUCCESS)).detail(detail);
		if (id instanceof UUID uuid) {
			builder.objectId(uuid);
		} else if (id != null) {
			builder.objectId(String.valueOf(id));
		}
		auditService.record(builder.build());
	}

	static List<HistoryView> history(List<HistoryRow> rows) {
		return rows.stream()
				.map(h -> new HistoryView(h.id, h.changeType, h.beforeValue == null ? null : h.beforeValue.json(),
						h.afterValue == null ? null : h.afterValue.json(), h.reason, h.source, h.changedByLogin,
						h.changedAt))
				.toList();
	}

	static void requireRowVersion(Integer expected, int actual) {
		if (expected == null || expected != actual) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, "row version mismatch");
		}
	}

	static void requireNoErrors(List<FieldErrorItem> errors, String logDetail) {
		if (!errors.isEmpty()) {
			throw new BusinessException(ErrorCode.VALIDATION_FAILED, logDetail, errors);
		}
	}

	static void requireUpdated(int count, String logDetail) {
		if (count != 1) {
			throw new BusinessException(ErrorCode.REVISION_CONFLICT, logDetail);
		}
	}

	static BusinessException notFound(String what) {
		return new BusinessException(ErrorCode.NOT_FOUND, what);
	}

	static BusinessException duplicate(String field, String message) {
		return new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "duplicate " + field,
				List.of(new FieldErrorItem(field, "DUPLICATE", message)));
	}

	static BusinessException stateConflict(String field, String code, String message) {
		return new BusinessException(ErrorCode.STATE_CONFLICT, code, List.of(new FieldErrorItem(field, code, message)));
	}

}
