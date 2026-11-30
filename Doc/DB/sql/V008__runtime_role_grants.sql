-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V008__runtime_role_grants.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V008 런타임 계정 최소 권한: p27_web, p27_collector
-- 관련: DEV-01 WP-01-02, 기획안 v0.4 §7(역할별 권한), D-008(계정), D-011-4(GRANT + 보호 트리거), D-017, T-28
-- 원칙:
--   1. 테이블 전체 권한을 주지 않고 필요한 명령·컬럼만 허용한다. 목록에 없는 컬럼은 DB 기본값만 쓴다
--      (id, created_at, occurred_at 등은 애플리케이션이 지정할 수 없다).
--   2. p27_web은 관측 원본(scan_runs, scan_coverage, evidence, os_observations, observations,
--      change_events, latest_*)에 쓰기 권한이 없고, scan_jobs에는 INSERT만 있다.
--      작업 취소는 request_scan_job_cancel() 함수로만 한다(상태 직접 변경 불가).
--   3. p27_collector는 보정(os_overrides, installation_overrides, override_events)에 쓰기 권한이 없다.
--      정합성 이벤트는 행위자·사유 없는 컬럼만 쓸 수 있어 사용자 검토 이벤트를 만들 수 없다.
--   4. DELETE는 user_roles(역할 회수), rule_set_members(DRAFT 묶음 편집), saved_filters(본인 필터)에만 준다.
--   5. 보호 트리거(append-only, 상태 전이, fencing)는 권한과 별개로 모든 계정에 적용된다.
-- 전제: 초기 구성(Doc/DB/sql/00_bootstrap.sql)으로 p27_web, p27_collector 역할과 app USAGE가 있어야 한다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 권한 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 0. 기준 상태: 런타임 계정의 기존 테이블 권한을 모두 회수하고 아래에서 다시 부여한다.
-- ---------------------------------------------------------------------
REVOKE ALL ON ALL TABLES IN SCHEMA app FROM PUBLIC, p27_web, p27_collector;

-- 호출 가능한 일반 함수는 PUBLIC 기본 EXECUTE를 회수하고 필요한 계정에만 준다.
-- (트리거 함수는 트리거로만 실행되므로 대상이 아니다.)
REVOKE EXECUTE ON FUNCTION assert_run_writable(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION assert_run_writable(uuid) TO p27_collector;

-- ---------------------------------------------------------------------
-- 1. 작업 취소 함수 (p27_web 전용)
-- ---------------------------------------------------------------------
-- 웹은 scan_jobs 상태를 직접 바꿀 수 없다. 취소만 이 함수로 요청한다.
--   - PENDING / RETRY_PENDING: 바로 CANCELLED로 종료한다.
--   - RUNNING: cancel_requested만 설정한다. 수집기가 확인한 뒤 종료한다(기획안 v0.4 §8.2).
--   - 종료된 작업: 변경하지 않는다.
-- 반환: CANCELLED | CANCEL_REQUESTED | NOT_CANCELLABLE, 작업이 없으면 NULL.
-- 수집기의 claim(FOR UPDATE SKIP LOCKED)과 같은 행 잠금을 사용하므로 claim과 동시에 실행되어도
-- 한쪽만 반영된다. 상태 전이 트리거(tg_scan_jobs_guard)는 이 함수에도 적용된다.
-- 권한 검사와 감사 기록은 웹 서비스가 같은 트랜잭션에서 수행한다.
CREATE FUNCTION request_scan_job_cancel(p_job_id uuid) RETURNS text
    LANGUAGE plpgsql
    SECURITY DEFINER
    SET search_path = app, pg_temp
AS $$
DECLARE
    v_status text;
BEGIN
    SELECT status INTO v_status FROM app.scan_jobs WHERE id = p_job_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;
    IF v_status IN ('PENDING', 'RETRY_PENDING') THEN
        UPDATE app.scan_jobs
           SET status = 'CANCELLED', cancel_requested = true, error_code = 'CANCELLED', finished_at = now()
         WHERE id = p_job_id;
        RETURN 'CANCELLED';
    ELSIF v_status = 'RUNNING' THEN
        UPDATE app.scan_jobs SET cancel_requested = true WHERE id = p_job_id AND NOT cancel_requested;
        RETURN 'CANCEL_REQUESTED';
    END IF;
    RETURN 'NOT_CANCELLABLE';
END;
$$;

COMMENT ON FUNCTION request_scan_job_cancel(uuid) IS '웹 전용 작업 취소 요청. 대기 작업은 즉시 취소, 실행 중 작업은 취소 요청 플래그만 설정';

REVOKE EXECUTE ON FUNCTION request_scan_job_cancel(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION request_scan_job_cancel(uuid) TO p27_web;

-- ---------------------------------------------------------------------
-- 2. p27_web
-- ---------------------------------------------------------------------

-- 2.1 사용자·설정·감사 (V001)
GRANT SELECT ON roles TO p27_web;

GRANT SELECT ON users TO p27_web;
GRANT INSERT (login_id, display_name, password_hash, enabled, password_changed_at) ON users TO p27_web;
GRANT UPDATE (display_name, password_hash, enabled, password_changed_at, last_login_at, revision, updated_at)
    ON users TO p27_web;

GRANT SELECT, DELETE ON user_roles TO p27_web;
GRANT INSERT (user_id, role_code, granted_by) ON user_roles TO p27_web;

GRANT SELECT ON app_settings TO p27_web;
GRANT INSERT (setting_key, value_json, description, updated_by) ON app_settings TO p27_web;
GRANT UPDATE (value_json, description, revision, updated_at, updated_by) ON app_settings TO p27_web;

-- 감사 로그: 기록 시각(occurred_at)과 id는 DB가 정한다.
GRANT SELECT ON audit_logs TO p27_web;
GRANT INSERT (actor_user_id, actor_label, action, object_type, object_id, outcome,
              source_ip, correlation_id, request_key, detail) ON audit_logs TO p27_web;

-- 2.2 자산·제품·설치 (V002)
GRANT SELECT ON assets TO p27_web;
GRANT INSERT (name, address, os_family, env, owner_name, criticality, description, created_by, updated_by)
    ON assets TO p27_web;
GRANT UPDATE (name, address, os_family, env, owner_name, criticality, description,
              active, deactivated_at, deactivated_reason, revision, updated_at, updated_by)
    ON assets TO p27_web;

-- endpoint의 os_family는 자산 변경 시 FK ON UPDATE CASCADE로만 바뀐다.
GRANT SELECT ON asset_endpoints TO p27_web;
GRANT INSERT (asset_id, os_family, protocol, port, network_zone, credential_ref, identity_fingerprint,
              identity_verified_at, identity_verified_by, authorization_ref, enabled, created_by, updated_by)
    ON asset_endpoints TO p27_web;
GRANT UPDATE (protocol, port, network_zone, credential_ref, identity_fingerprint, identity_verified_at,
              identity_verified_by, authorization_ref, enabled, revision, updated_at, updated_by)
    ON asset_endpoints TO p27_web;

GRANT SELECT ON software_products TO p27_web;
GRANT INSERT (vendor, canonical_name, category, version_scheme, support_level, description, created_by, updated_by)
    ON software_products TO p27_web;
GRANT UPDATE (vendor, canonical_name, category, version_scheme, support_level, description,
              revision, updated_at, updated_by)
    ON software_products TO p27_web;

GRANT SELECT ON product_aliases TO p27_web;
GRANT INSERT (product_id, alias, scheme, mapping_revision, approved_flag, approved_at, approved_by, created_by)
    ON product_aliases TO p27_web;
GRANT UPDATE (product_id, mapping_revision, approved_flag, approved_at, approved_by) ON product_aliases TO p27_web;

-- 설치: 웹은 수동 등록(origin=MANUAL)과 상태·연결만 바꾼다. 자동 관측 속성(package_id, install_path,
-- first_seen_at)은 수집기만 갱신한다. 값 수정은 보정(installation_overrides)으로 한다.
GRANT SELECT ON installations TO p27_web;
GRANT INSERT (asset_id, product_id, origin, locator_key, package_id, install_path, lifecycle,
              linked_installation_id, created_by, updated_by)
    ON installations TO p27_web;
GRANT UPDATE (lifecycle, linked_installation_id, revision, updated_at, updated_by) ON installations TO p27_web;

GRANT SELECT ON exposure_evidence TO p27_web;
GRANT INSERT (asset_id, installation_id, exposure_type, claim, source, confidence, evidence_note, checked_at, recorded_by)
    ON exposure_evidence TO p27_web;

-- 2.3 탐지 규칙 (V003)
GRANT SELECT ON detection_rules TO p27_web;
GRANT INSERT (product_id, os_family, name, description, created_by, updated_by) ON detection_rules TO p27_web;
GRANT UPDATE (name, description, revision, updated_at, updated_by) ON detection_rules TO p27_web;

-- 새 버전은 항상 DRAFT로 생성된다(state 컬럼 INSERT 불가). 본문 변경 가능 여부와 전이는 트리거가 검사한다.
GRANT SELECT ON detection_rule_versions TO p27_web;
GRANT INSERT (rule_id, version_no, schema_version, rule_body, limits_profile, author)
    ON detection_rule_versions TO p27_web;
GRANT UPDATE (schema_version, rule_body, limits_profile, state, validated_at, tested_at, tested_run_id,
              activated_at, activated_by, disabled_at, disabled_by)
    ON detection_rule_versions TO p27_web;

-- rule_set_members 트리거가 rule_sets를 FOR SHARE로 읽으므로 rule_sets UPDATE 권한이 함께 필요하다.
GRANT SELECT ON rule_sets TO p27_web;
GRANT INSERT (name, created_by) ON rule_sets TO p27_web;
GRANT UPDATE (name, state, activated_at, activated_by, retired_at) ON rule_sets TO p27_web;

GRANT SELECT, INSERT, DELETE ON rule_set_members TO p27_web;

-- 2.4 수집 큐 (V004): 웹은 작업 생성과 조회만 한다.
GRANT SELECT ON workers TO p27_web;

GRANT SELECT ON collection_schedules TO p27_web;
GRANT INSERT (target_type, asset_id, group_key, job_type, cadence, enabled, next_run_at, created_by, updated_by)
    ON collection_schedules TO p27_web;
GRANT UPDATE (target_type, asset_id, group_key, job_type, cadence, enabled, next_run_at, revision, updated_at, updated_by)
    ON collection_schedules TO p27_web;

-- 상태·lease·시도 횟수 컬럼은 INSERT 목록에 없으므로 새 작업은 항상 PENDING으로 생성된다.
GRANT SELECT ON scan_jobs TO p27_web;
GRANT INSERT (asset_id, endpoint_id, job_type, ruleset_id, mode, priority, request_key, schedule_id, requested_by)
    ON scan_jobs TO p27_web;

GRANT SELECT ON scan_runs, scan_coverage TO p27_web;

-- 2.5 자동 관측 원본·projection (V005): 조회만
GRANT SELECT ON evidence, os_observations, observations, latest_os, latest_installation, change_events TO p27_web;

-- 2.6 수동 보정·정합성 (V006)
-- 보정은 생성과 해제(active, revision, deactivated_*)만 가능하다. 내용 변경은 트리거가 거부한다.
GRANT SELECT ON os_overrides TO p27_web;
GRANT INSERT (asset_id, field_code, manual_value, base_observation_id, author, reason, source, request_key)
    ON os_overrides TO p27_web;
GRANT UPDATE (active, revision, deactivated_at, deactivated_by) ON os_overrides TO p27_web;

GRANT SELECT ON installation_overrides TO p27_web;
GRANT INSERT (installation_id, field_code, manual_value, base_observation_id, author, reason, source, request_key)
    ON installation_overrides TO p27_web;
GRANT UPDATE (active, revision, deactivated_at, deactivated_by) ON installation_overrides TO p27_web;

GRANT SELECT ON override_events TO p27_web;
GRANT INSERT (subject_type, subject_id, override_id, field_code, event_type, previous_value, next_value,
              actor, source, reason, request_key, correlation_id)
    ON override_events TO p27_web;

GRANT SELECT ON reconciliation TO p27_web;
GRANT INSERT (subject_type, subject_id, field_code, comparison_state, review_state, observation_id, override_id,
              override_revision, has_manual_override, ever_manually_edited, checked_at)
    ON reconciliation TO p27_web;
GRANT UPDATE (comparison_state, review_state, observation_id, override_id, override_revision,
              has_manual_override, ever_manually_edited, checked_at, revision)
    ON reconciliation TO p27_web;

GRANT SELECT ON reconciliation_events TO p27_web;
GRANT INSERT (subject_type, subject_id, field_code, event_type, from_comparison_state, to_comparison_state,
              from_review_state, to_review_state, basis, actor, reason, request_key)
    ON reconciliation_events TO p27_web;

-- 2.7 이슈·판단·엑셀·저장 필터 (V007)
GRANT SELECT ON security_issues TO p27_web;
GRANT INSERT (external_id, title, source_url, state, owner_name, created_by, updated_by) ON security_issues TO p27_web;
GRANT UPDATE (external_id, title, source_url, state, owner_name, condition_revision, revision, updated_at, updated_by)
    ON security_issues TO p27_web;

GRANT SELECT ON issue_conditions TO p27_web;
GRANT INSERT (issue_id, condition_revision, product_id, version_scheme, lower_bound, lower_inclusive,
              upper_bound, upper_inclusive, os_family, env, created_by)
    ON issue_conditions TO p27_web;

GRANT SELECT ON issue_search_runs TO p27_web;
GRANT INSERT (issue_id, condition_revision, source_mode, requested_by, request_key, candidate_count, needs_review_count)
    ON issue_search_runs TO p27_web;

GRANT SELECT ON issue_candidates TO p27_web;
GRANT INSERT (search_run_id, asset_id, installation_id, match_state, reasons, basis_observation_id,
              basis_override_id, auto_value, effective_value)
    ON issue_candidates TO p27_web;

GRANT SELECT ON assessments TO p27_web;
GRANT INSERT (issue_id, asset_id, installation_id, basis_search_run_id, impact_state, action_state, reason,
              evidence, verification_evidence, owner_name, due_at, created_by, updated_by)
    ON assessments TO p27_web;
GRANT UPDATE (basis_search_run_id, impact_state, action_state, reason, evidence, verification_evidence,
              owner_name, due_at, revision, updated_at, updated_by)
    ON assessments TO p27_web;

GRANT SELECT ON assessment_events TO p27_web;
GRANT INSERT (assessment_id, from_impact_state, to_impact_state, from_action_state, to_action_state,
              reason, evidence, actor, request_key)
    ON assessment_events TO p27_web;

GRANT SELECT ON import_batches TO p27_web;
GRANT INSERT (template_type, template_version, owner_user_id, original_filename, file_sha256, file_size_bytes,
              row_count, error_count, warning_count, expires_at)
    ON import_batches TO p27_web;
GRANT UPDATE (status, row_count, error_count, warning_count, commit_request_key, validated_at, committed_at, revision)
    ON import_batches TO p27_web;

GRANT SELECT ON import_rows TO p27_web;
GRANT INSERT (batch_id, row_no, operation, status, target_id, expected_revision, validated_payload, errors)
    ON import_rows TO p27_web;

GRANT SELECT, DELETE ON saved_filters TO p27_web;
GRANT INSERT (owner_user_id, screen_code, name, filter_json) ON saved_filters TO p27_web;
GRANT UPDATE (name, filter_json, revision, updated_at) ON saved_filters TO p27_web;

-- ---------------------------------------------------------------------
-- 3. p27_collector
-- ---------------------------------------------------------------------

-- 3.1 감사 (V001): 사용자 계정·접속 IP·요청 키 컬럼 없이 기록만 한다. 조회 권한 없음.
GRANT INSERT (actor_label, action, object_type, object_id, outcome, correlation_id, detail)
    ON audit_logs TO p27_collector;

-- 3.2 자산·제품·설치 (V002): 수집에 필요한 컬럼만 조회한다. 담당자·설명 등 업무 정보는 조회하지 않는다.
GRANT SELECT (id, name, address, os_family, env, active, revision) ON assets TO p27_collector;
GRANT SELECT (id, asset_id, os_family, protocol, port, network_zone, credential_ref, identity_fingerprint,
              identity_verified_at, authorization_ref, enabled, revision)
    ON asset_endpoints TO p27_collector;
GRANT SELECT ON software_products, product_aliases TO p27_collector;

-- 수집기는 자동 발견 설치(origin=AUTO)를 등록하고 자동 관측 속성만 갱신한다.
GRANT SELECT ON installations TO p27_collector;
GRANT INSERT (asset_id, product_id, origin, locator_key, package_id, install_path, lifecycle, first_seen_at)
    ON installations TO p27_collector;
GRANT UPDATE (package_id, install_path, lifecycle, first_seen_at, revision, updated_at) ON installations TO p27_collector;

GRANT INSERT (asset_id, installation_id, exposure_type, claim, source, confidence, evidence_note, checked_at)
    ON exposure_evidence TO p27_collector;

-- 3.3 탐지 규칙 (V003): 조회만
GRANT SELECT ON detection_rules, detection_rule_versions, rule_sets, rule_set_members TO p27_collector;

-- 3.4 수집 큐 (V004)
GRANT SELECT ON workers TO p27_collector;
GRANT INSERT (worker_name, engine_version, capabilities, health, active_jobs) ON workers TO p27_collector;
GRANT UPDATE (engine_version, capabilities, health, active_jobs, started_at, last_heartbeat_at) ON workers TO p27_collector;

GRANT SELECT ON collection_schedules TO p27_collector;

-- 작업 요청 컬럼과 취소 요청(cancel_requested)은 변경할 수 없다. claim·lease·종료 처리 컬럼만 갱신한다.
GRANT SELECT ON scan_jobs TO p27_collector;
GRANT UPDATE (status, worker_id, lease_token, lease_until, heartbeat_at, attempt, next_retry_at,
              error_code, error_detail, started_at, finished_at)
    ON scan_jobs TO p27_collector;

GRANT SELECT ON scan_runs TO p27_collector;
GRANT INSERT (job_id, attempt_no, lease_token, worker_id, mode, engine_version, policy_version, coverage_summary)
    ON scan_runs TO p27_collector;
GRANT UPDATE (finished_at, outcome, error_code, coverage_summary) ON scan_runs TO p27_collector;

GRANT SELECT ON scan_coverage TO p27_collector;
GRANT INSERT (run_id, probe_id, scope, outcome, reason_code, observed_at) ON scan_coverage TO p27_collector;

-- 3.5 자동 관측 원본·projection (V005): 원본은 INSERT만(append-only 트리거), projection은 갱신 가능
GRANT SELECT ON evidence TO p27_collector;
GRANT INSERT (run_id, probe_id, rule_version_id, scope, sanitized_metadata, content_hash, observed_at)
    ON evidence TO p27_collector;

GRANT SELECT ON os_observations TO p27_collector;
GRANT INSERT (run_id, asset_id, raw_os, raw_version, kernel, arch, source, confidence, evidence_id, observed_at)
    ON os_observations TO p27_collector;

GRANT SELECT ON observations TO p27_collector;
GRANT INSERT (run_id, installation_id, raw_version, normalized_version, version_scheme, epoch, release,
              running_state, evidence_id, confidence, observed_at)
    ON observations TO p27_collector;

GRANT SELECT ON latest_os TO p27_collector;
GRANT INSERT (asset_id, observation_id, last_success_at, last_attempt_at, last_run_id, detection_state, updated_at)
    ON latest_os TO p27_collector;
GRANT UPDATE (observation_id, last_success_at, last_attempt_at, last_run_id, detection_state, updated_at)
    ON latest_os TO p27_collector;

GRANT SELECT ON latest_installation TO p27_collector;
GRANT INSERT (installation_id, observation_id, last_success_at, last_attempt_at, last_run_id, detection_state, updated_at)
    ON latest_installation TO p27_collector;
GRANT UPDATE (observation_id, last_success_at, last_attempt_at, last_run_id, detection_state, updated_at)
    ON latest_installation TO p27_collector;

GRANT SELECT ON change_events TO p27_collector;
GRANT INSERT (asset_id, installation_id, subject_type, event_type, run_id, old_observation_id, new_observation_id, coverage)
    ON change_events TO p27_collector;

-- 3.6 수동 보정·정합성 (V006): 보정은 조회만(T-28). 정합성 projection은 재계산 결과를 반영한다.
GRANT SELECT ON os_overrides, installation_overrides TO p27_collector;

GRANT SELECT ON reconciliation TO p27_collector;
GRANT INSERT (subject_type, subject_id, field_code, comparison_state, review_state, observation_id, override_id,
              override_revision, has_manual_override, ever_manually_edited, checked_at)
    ON reconciliation TO p27_collector;
GRANT UPDATE (comparison_state, review_state, observation_id, override_id, override_revision,
              has_manual_override, ever_manually_edited, checked_at, revision)
    ON reconciliation TO p27_collector;

-- actor/reason/request_key 컬럼이 없으므로 STATE_CHANGED/REOPENED 이벤트만 만들 수 있다(CHECK 제약).
GRANT INSERT (subject_type, subject_id, field_code, event_type, from_comparison_state, to_comparison_state,
              from_review_state, to_review_state, basis)
    ON reconciliation_events TO p27_collector;

-- 3.7 이슈·판단·엑셀 (V007): 권한 없음
