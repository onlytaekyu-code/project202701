package com.security.web.security;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

import com.security.common.code.RoleCode;
import com.security.persistence.user.LoginAccount;
import com.security.persistence.user.UserLoginMapper;

/**
 * 로그인 계정 조회(UI-00). DaoAuthenticationProvider가 사용한다.
 * <p>
 * 비활성(enabled=false)·잠금 계정도 조회해 돌려주며, 거부는 Spring Security 계정 상태 검사(DisabledException,
 * LockedException)가 한다. 없는 계정과 비밀번호 불일치는 같은 오류(BadCredentialsException)로 처리된다.
 */
@Component
public class AppUserDetailsService implements UserDetailsService {

	private static final Logger log = LoggerFactory.getLogger(AppUserDetailsService.class);

	private final UserLoginMapper userLoginMapper;

	public AppUserDetailsService(UserLoginMapper userLoginMapper) {
		this.userLoginMapper = userLoginMapper;
	}

	@Override
	public UserDetails loadUserByUsername(String username) {
		String loginId = LoginIds.normalize(username);
		if (loginId == null) {
			throw new UsernameNotFoundException("login id not found");
		}
		LoginAccount account = userLoginMapper.selectByLoginId(loginId);
		if (account == null) {
			throw new UsernameNotFoundException("login id not found");
		}
		List<RoleCode> roles = toRoles(userLoginMapper.selectRoleCodes(account.getId()));
		return new AppUserPrincipal(account.getId(), account.getLoginId(), account.getDisplayName(),
				account.getPasswordHash(), account.isEnabled(), !account.isLocked(), roles);
	}

	/** DB CHECK(ck_roles_code)로 값이 제한되지만, 코드와 DB가 어긋나면 알 수 없는 역할은 버리고(권한 축소) 경고를 남긴다. */
	private static List<RoleCode> toRoles(List<String> codes) {
		List<RoleCode> roles = new ArrayList<>(codes.size());
		for (String code : codes) {
			try {
				roles.add(RoleCode.valueOf(code));
			} catch (IllegalArgumentException e) {
				log.warn("Unknown role code ignored");
			}
		}
		return roles;
	}

}
