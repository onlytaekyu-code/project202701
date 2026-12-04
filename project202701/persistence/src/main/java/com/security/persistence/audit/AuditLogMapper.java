package com.security.persistence.audit;

import org.apache.ibatis.annotations.Mapper;

/**
 * audit_logs 영속화. SQL은 같은 패키지 경로의 AuditLogMapper.xml에 있다.
 * <p>
 * 감사 로그는 append-only다. 수정, 삭제 메서드를 두지 않는다(DB 트리거도 거부한다).
 * 조회(UI-19)는 DEV-08 WP-08-04에서 권한·마스킹 계약과 함께 추가한다.
 */
@Mapper
public interface AuditLogMapper {

	int insert(AuditEntry entry);

}
