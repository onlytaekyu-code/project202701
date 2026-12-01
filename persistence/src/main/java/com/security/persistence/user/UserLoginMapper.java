package com.security.persistence.user;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 로그인 인증용 users·user_roles 영속화(UI-00, WP-02-01). SQL은 같은 패키지 경로의 UserLoginMapper.xml에 있다.
 * <p>
 * 계정 생성·수정·역할 부여는 UI-20(WP-08-04)에서 별도 Mapper로 추가한다(D-018).
 * 로그인 ID는 호출 측에서 소문자로 정규화하고 형식을 확인한 뒤 전달한다.
 */
@Mapper
public interface UserLoginMapper {

	/** 로그인 ID로 계정을 찾는다. 없으면 null. 역할은 {@link #selectRoleCodes(UUID)}로 따로 읽는다. */
	LoginAccount selectByLoginId(@Param("loginId") String loginId);

	List<String> selectRoleCodes(@Param("userId") UUID userId);

	/** 로그인 성공: 실패 횟수·잠금을 초기화하고 마지막 로그인 시각을 남긴다. */
	int updateLoginSuccess(@Param("userId") UUID userId);

	/**
	 * 비밀번호 불일치: 연속 실패 횟수를 1 늘리고, {@code maxFailures}에 도달하면 {@code lockMinutes}분 잠그고 횟수를 0으로 되돌린다.
	 * 활성 계정이고 현재 잠겨 있지 않을 때만 갱신한다. 하나의 UPDATE로 처리해 동시 실패에도 횟수가 어긋나지 않는다.
	 *
	 * @return 갱신 행 수(없는 계정, 비활성, 이미 잠긴 계정이면 0)
	 */
	int updateLoginFailure(@Param("loginId") String loginId, @Param("maxFailures") int maxFailures,
			@Param("lockMinutes") int lockMinutes);

	/** 이번 실패로 잠겼는지 확인한다(감사 기록용). */
	boolean selectLockedNow(@Param("loginId") String loginId);

}
