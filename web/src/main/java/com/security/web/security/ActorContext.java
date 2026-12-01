package com.security.web.security;

import java.util.Objects;
import java.util.UUID;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.security.common.code.RoleCode;
import com.security.persistence.audit.AuditEntry;
import com.security.web.support.TraceIds;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 업무 변경 요청의 행위자 정보(감사 기록용): 로그인 사용자, 접속 IP, traceId.
 * <p>
 * 컨트롤러가 요청에서 만들어 서비스에 넘긴다. 사용자 ID와 로그인 ID는 세션의 인증 정보에서만 읽고 요청 본문 값을 쓰지 않는다.
 * 접속 IP는 소켓 주소만 쓴다(운영 프록시 미사용, D-024-5).
 *
 * @param userId   로그인 사용자 ID
 * @param loginId  로그인 ID(감사 actor_label)
 * @param clientIp 접속 IP
 * @param traceId  요청 traceId(감사 correlation_id)
 */
public record ActorContext(UUID userId, String loginId, String clientIp, String traceId) {

	private static final String ROLE_PREFIX = "ROLE_";

	public ActorContext {
		Objects.requireNonNull(userId, "userId");
		Objects.requireNonNull(loginId, "loginId");
	}

	/**
	 * 현재 로그인 사용자로 만든다.
	 *
	 * @throws InsufficientAuthenticationException 로그인 사용자가 아닐 때(보안 설정상 도달하지 않음)
	 */
	public static ActorContext from(HttpServletRequest request) {
		AppUserPrincipal principal = currentPrincipal();
		if (principal == null) {
			throw new InsufficientAuthenticationException("login required");
		}
		return new ActorContext(principal.getUserId(), principal.getLoginId(), request.getRemoteAddr(),
				TraceIds.fromRequest(request));
	}

	/** 현재 로그인 사용자. 없으면 null. */
	public static AppUserPrincipal currentPrincipal() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return (authentication != null && authentication.getPrincipal() instanceof AppUserPrincipal principal)
				? principal : null;
	}

	/**
	 * 현재 사용자가 역할 포함 관계(D-023)를 반영해 해당 역할을 가졌는지 확인한다.
	 * 화면 버튼 표시용이다. 실제 권한은 서비스의 {@code @PreAuthorize}가 검사한다.
	 */
	public static boolean currentUserHasRole(RoleHierarchy roleHierarchy, RoleCode role) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof AppUserPrincipal)) {
			return false;
		}
		String wanted = ROLE_PREFIX + role.name();
		for (GrantedAuthority authority : roleHierarchy.getReachableGrantedAuthorities(authentication.getAuthorities())) {
			if (wanted.equals(authority.getAuthority())) {
				return true;
			}
		}
		return false;
	}

	/** 이 행위자로 채운 감사 항목 builder. */
	public AuditEntry.Builder audit(AuditEntry.Builder builder) {
		return builder.actorUser(userId, loginId).sourceIp(clientIp).correlationId(traceId);
	}

}
