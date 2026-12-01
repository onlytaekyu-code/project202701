package com.security.persistence.user;

import java.util.List;
import java.util.UUID;

/**
 * 로그인 인증에 필요한 사용자 정보(users + user_roles).
 * <p>
 * 비밀번호 해시를 담으므로 로그·응답·화면에 이 객체를 그대로 내보내지 않는다. {@link #toString()}은 해시를 포함하지 않는다.
 * 잠금 여부({@code locked})는 DB 시각 기준으로 조회 시 계산한다(V010, D-022).
 */
public class LoginAccount {

	private UUID id;
	private String loginId;
	private String displayName;
	private String passwordHash;
	private boolean enabled;
	private boolean locked;
	private List<String> roleCodes = List.of();

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public String getLoginId() {
		return loginId;
	}

	public void setLoginId(String loginId) {
		this.loginId = loginId;
	}

	public String getDisplayName() {
		return displayName;
	}

	public void setDisplayName(String displayName) {
		this.displayName = displayName;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public boolean isLocked() {
		return locked;
	}

	public void setLocked(boolean locked) {
		this.locked = locked;
	}

	public List<String> getRoleCodes() {
		return roleCodes;
	}

	public void setRoleCodes(List<String> roleCodes) {
		this.roleCodes = (roleCodes == null) ? List.of() : List.copyOf(roleCodes);
	}

	@Override
	public String toString() {
		return "LoginAccount[id=" + id + ", loginId=" + loginId + ", enabled=" + enabled + ", locked=" + locked + "]";
	}

}
