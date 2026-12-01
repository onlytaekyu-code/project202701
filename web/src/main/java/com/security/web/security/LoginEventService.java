package com.security.web.security;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.security.common.code.AuditAction;
import com.security.common.code.AuditObjectType;
import com.security.common.code.AuditOutcome;
import com.security.persistence.audit.AuditDetail;
import com.security.persistence.audit.AuditEntry;
import com.security.persistence.audit.AuditService;
import com.security.persistence.user.UserLoginMapper;

/**
 * 로그인·로그아웃·접근 거부의 계정 상태 갱신과 감사 기록(UI-00 "실패 감사", T-33).
 * <p>
 * 계정 상태 갱신(실패 횟수, 잠금, 마지막 로그인)과 감사 기록을 한 트랜잭션으로 처리한다.
 * 비밀번호, 세션 ID, CSRF 토큰은 감사 로그에 넣지 않는다.
 */
@Service
public class LoginEventService {

	/** 로그인 실패 사유(감사 detail.reason). 화면에는 구분하지 않고 같은 문구를 보인다. */
	public enum FailureReason {
		BAD_CREDENTIALS,
		LOCKED,
		DISABLED,
		ERROR
	}

	/** 형식이 맞지 않는 로그인 ID 입력의 감사 행위자 표시. 입력 원문은 남기지 않는다. */
	static final String UNKNOWN_ACTOR = "ANONYMOUS";

	private final UserLoginMapper userLoginMapper;
	private final AuditService auditService;

	public LoginEventService(UserLoginMapper userLoginMapper, AuditService auditService) {
		this.userLoginMapper = userLoginMapper;
		this.auditService = auditService;
	}

	@Transactional
	public void recordSuccess(AppUserPrincipal principal, String clientIp, String traceId) {
		int updated = userLoginMapper.updateLoginSuccess(principal.getUserId());
		if (updated != 1) {
			throw new IllegalStateException("login account was not updated");
		}
		auditService.record(AuditEntry.builder(AuditAction.LOGIN, AuditObjectType.SESSION, AuditOutcome.SUCCESS)
				.actorUser(principal.getUserId(), principal.getLoginId())
				.objectId(principal.getUserId())
				.sourceIp(clientIp)
				.correlationId(traceId)
				.build());
	}

	/**
	 * 로그인 실패. 비밀번호 불일치면 연속 실패 횟수를 늘리고 설정 횟수에 도달하면 잠근다.
	 *
	 * @param loginId 정규화된 로그인 ID. 형식이 맞지 않는 입력이면 null
	 */
	@Transactional
	public void recordFailure(String loginId, FailureReason reason, SecuritySettings settings, String clientIp,
			String traceId) {
		boolean lockedNow = false;
		if (reason == FailureReason.BAD_CREDENTIALS && loginId != null) {
			int updated = userLoginMapper.updateLoginFailure(loginId, settings.maxLoginFailures(),
					settings.lockMinutes());
			lockedNow = updated == 1 && userLoginMapper.selectLockedNow(loginId);
		}
		AuditDetail.Builder detail = AuditDetail.builder().put("reason", reason.name());
		if (lockedNow) {
			detail.put("lockedMinutes", settings.lockMinutes());
		}
		auditService.record(AuditEntry.builder(AuditAction.LOGIN, AuditObjectType.SESSION, AuditOutcome.FAILURE)
				.actorLabel(loginId == null ? UNKNOWN_ACTOR : loginId)
				.sourceIp(clientIp)
				.correlationId(traceId)
				.detail(detail.build())
				.build());
	}

	@Transactional
	public void recordLogout(AppUserPrincipal principal, String clientIp, String traceId) {
		auditService.record(AuditEntry.builder(AuditAction.LOGOUT, AuditObjectType.SESSION, AuditOutcome.SUCCESS)
				.actorUser(principal.getUserId(), principal.getLoginId())
				.objectId(principal.getUserId())
				.sourceIp(clientIp)
				.correlationId(traceId)
				.build());
	}

	/** 로그인 사용자의 권한 거부(403). 경로만 남기고 쿼리 문자열은 남기지 않는다. */
	@Transactional
	public void recordAccessDenied(AppUserPrincipal principal, String method, String path, String clientIp,
			String traceId) {
		auditService.record(AuditEntry.builder(AuditAction.ACCESS, AuditObjectType.API, AuditOutcome.DENIED)
				.actorUser(principal.getUserId(), principal.getLoginId())
				.objectId(path)
				.sourceIp(clientIp)
				.correlationId(traceId)
				.detail(AuditDetail.builder().put("method", method).build())
				.build());
	}

}
