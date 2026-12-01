package com.security.persistence.audit;

import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 감사 로그 기록 서비스(웹·수집기 공용).
 * <p>
 * 트랜잭션 규칙(CLAUDE.md §8.2, 설계서 v1.4 §4.3):
 * <ul>
 * <li>{@link #record(AuditEntry)}: 업무 변경과 같은 트랜잭션에서 기록한다. 업무 트랜잭션이 없으면 예외가 나고,
 * 업무가 롤백되면 감사 기록도 함께 롤백된다. 성공한 업무 변경에는 반드시 이 메서드를 쓴다.</li>
 * <li>{@link #recordIndependently(AuditEntry)}: 별도 트랜잭션으로 즉시 기록한다. 업무가 실패·롤백되었거나
 * 업무 트랜잭션이 없는 결과(권한 거부, 로그인 실패, 충돌로 인한 실패 등)를 남길 때만 쓴다.
 * 호출 시점에 커넥션을 하나 더 사용한다.</li>
 * </ul>
 * 감사 기록에 실패하면 예외를 그대로 전달한다. 감사 없이 업무만 성공하는 상태를 만들지 않는다.
 */
@Service
public class AuditService {

	private final AuditLogMapper auditLogMapper;

	public AuditService(AuditLogMapper auditLogMapper) {
		this.auditLogMapper = auditLogMapper;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void record(AuditEntry entry) {
		insert(entry);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordIndependently(AuditEntry entry) {
		insert(entry);
	}

	private void insert(AuditEntry entry) {
		Objects.requireNonNull(entry, "entry");
		int inserted = auditLogMapper.insert(entry);
		if (inserted != 1) {
			throw new IllegalStateException("audit log insert affected " + inserted + " rows");
		}
	}

}
