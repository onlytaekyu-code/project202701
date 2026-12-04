package com.security.persistence.setting;

import java.util.List;
import java.util.UUID;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.security.persistence.type.JsonbValue;

/**
 * app_settings 조회·수정. SQL은 같은 패키지 경로의 AppSettingMapper.xml에 있다.
 * <p>
 * 키는 서버 코드의 고정 상수만 쓴다(외부 입력 아님). 수정은 revision 확인과 감사를 거친다(시스템 설정, D-039-2).
 */
@Mapper
public interface AppSettingMapper {

	/**
	 * 주어진 키의 값(JSON 원문)을 읽는다. 없는 키는 결과에 포함되지 않는다.
	 *
	 * @param keys 서버 코드의 고정 키 목록(외부 입력 아님). 비어 있으면 안 된다.
	 */
	List<AppSettingValue> selectValues(@Param("keys") List<String> keys);

	/** 한 키의 값과 revision. 없으면 null. */
	AppSettingRow selectSetting(@Param("key") String key);

	/** 한 키를 수정용으로 잠그고 읽는다(같은 트랜잭션 안). 없으면 null. */
	AppSettingRow selectSettingForUpdate(@Param("key") String key);

	/** 새 키를 추가한다(revision 0). 같은 키가 이미 있으면 DuplicateKeyException. */
	int insertSetting(@Param("key") String key, @Param("value") JsonbValue value,
			@Param("description") String description, @Param("actorId") UUID actorId);

	/** expectedRevision이 맞을 때만 값을 바꾸고 revision을 올린다. 반영된 행 수(0이면 충돌). */
	int updateSetting(@Param("key") String key, @Param("value") JsonbValue value,
			@Param("expectedRevision") long expectedRevision, @Param("actorId") UUID actorId);

}
