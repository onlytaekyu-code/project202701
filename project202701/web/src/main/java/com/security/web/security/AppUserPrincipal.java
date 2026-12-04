package com.security.web.security;

import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.security.common.code.RoleCode;

/**
 * 로그인 사용자. 세션(SecurityContext)에 보관된다.
 * <p>
 * 인증이 끝나면 {@link #eraseCredentials()}로 비밀번호 해시를 지운다(ProviderManager 기본 동작).
 * 화면에는 표시 이름과 로그인 ID만 내보낸다. {@link #toString()}은 해시를 포함하지 않는다.
 * 권한은 직접 부여된 역할만 담는다. 상위 역할의 포함 관계(D-023)는 RoleHierarchy가 판단한다.
 */
public final class AppUserPrincipal implements UserDetails, CredentialsContainer {

	@Serial
	private static final long serialVersionUID = 1L;

	static final String ROLE_PREFIX = "ROLE_";

	private final UUID userId;
	private final String loginId;
	private final String displayName;
	private final boolean enabled;
	private final boolean accountNonLocked;
	private final List<RoleCode> roles;
	private final List<GrantedAuthority> authorities;
	private String passwordHash;

	public AppUserPrincipal(UUID userId, String loginId, String displayName, String passwordHash, boolean enabled,
			boolean accountNonLocked, List<RoleCode> roles) {
		this.userId = Objects.requireNonNull(userId, "userId");
		this.loginId = Objects.requireNonNull(loginId, "loginId");
		this.displayName = Objects.requireNonNull(displayName, "displayName");
		this.passwordHash = passwordHash;
		this.enabled = enabled;
		this.accountNonLocked = accountNonLocked;
		this.roles = List.copyOf(roles);
		this.authorities = this.roles.stream()
				.map(role -> (GrantedAuthority) new SimpleGrantedAuthority(ROLE_PREFIX + role.name()))
				.toList();
	}

	public UUID getUserId() {
		return userId;
	}

	public String getLoginId() {
		return loginId;
	}

	public String getDisplayName() {
		return displayName;
	}

	/** 직접 부여된 역할. */
	public List<RoleCode> getRoles() {
		return roles;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return authorities;
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	@Override
	public String getUsername() {
		return loginId;
	}

	@Override
	public boolean isAccountNonExpired() {
		return true;
	}

	@Override
	public boolean isAccountNonLocked() {
		return accountNonLocked;
	}

	@Override
	public boolean isCredentialsNonExpired() {
		return true;
	}

	@Override
	public boolean isEnabled() {
		return enabled;
	}

	@Override
	public void eraseCredentials() {
		this.passwordHash = null;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof AppUserPrincipal that && userId.equals(that.userId);
	}

	@Override
	public int hashCode() {
		return userId.hashCode();
	}

	@Override
	public String toString() {
		return "AppUserPrincipal[userId=" + userId + ", loginId=" + loginId + ", roles=" + roles + "]";
	}

}
