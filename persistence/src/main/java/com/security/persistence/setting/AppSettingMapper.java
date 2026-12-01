package com.security.persistence.setting;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * app_settings 조회(WP-02-01: 보안 설정 값 읽기, D-022). SQL은 같은 패키지 경로의 AppSettingMapper.xml에 있다.
 * <p>
 * 설정 등록·수정(revision, 감사)은 UI-20(WP-08-04)에서 추가한다.
 */
@Mapper
public interface AppSettingMapper {

	/**
	 * 주어진 키의 값(JSON 원문)을 읽는다. 없는 키는 결과에 포함되지 않는다.
	 *
	 * @param keys 서버 코드의 고정 키 목록(외부 입력 아님). 비어 있으면 안 된다.
	 */
	List<AppSettingValue> selectValues(@Param("keys") List<String> keys);

}
