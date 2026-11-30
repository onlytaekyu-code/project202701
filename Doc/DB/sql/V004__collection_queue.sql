-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V004__collection_queue.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V004 수집 큐: 워커, 일정, 작업, 실행, 수집 범위
-- 관련: DEV-01 WP-01-01, FR-003/004/010/011/036, 기획안 v0.4 §8.2·§8.3, D-012, T-10/11/12/34
-- 원칙: 웹과 수집기는 이 테이블로만 연계한다(BL-04/05). 작업 요청에는 명령·스크립트·주소·비밀이 없다.
--       stale worker 결과는 lease token fencing으로 거부한다(CLAUDE.md §8.2).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 수집기 워커
-- ---------------------------------------------------------------------
CREATE TABLE workers (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    worker_name       text NOT NULL,
    engine_version    text NOT NULL,
    capabilities      jsonb NOT NULL DEFAULT '{}'::jsonb,
    health            text NOT NULL DEFAULT 'ACTIVE',
    active_jobs       integer NOT NULL DEFAULT 0,
    started_at        timestamptz NOT NULL DEFAULT now(),
    last_heartbeat_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_workers_name UNIQUE (worker_name),
    CONSTRAINT ck_workers_name_format CHECK (worker_name ~ '^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$'),
    CONSTRAINT ck_workers_engine_version_len CHECK (char_length(engine_version) BETWEEN 1 AND 64),
    CONSTRAINT ck_workers_capabilities CHECK (jsonb_typeof(capabilities) = 'object' AND pg_column_size(capabilities) <= 8192),
    CONSTRAINT ck_workers_health CHECK (health IN ('ACTIVE', 'DRAINING', 'STOPPED')),
    CONSTRAINT ck_workers_active_jobs CHECK (active_jobs >= 0)
);

COMMENT ON TABLE workers IS '수집기 워커 상태. heartbeat 만료 여부는 last_heartbeat_at으로 계산';

-- ---------------------------------------------------------------------
-- 2. 수집 일정 (기본 비활성, 운영 주기 미확정 DEC-09)
-- ---------------------------------------------------------------------
CREATE TABLE collection_schedules (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    target_type text NOT NULL,
    asset_id    uuid REFERENCES assets (id),
    group_key   text,
    job_type    text NOT NULL DEFAULT 'BASIC',
    cadence     text NOT NULL,
    enabled     boolean NOT NULL DEFAULT false,
    next_run_at timestamptz,
    revision    bigint NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid REFERENCES users (id),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid REFERENCES users (id),
    CONSTRAINT ck_collection_schedules_target_type CHECK (target_type IN ('ASSET', 'GROUP')),
    CONSTRAINT ck_collection_schedules_target CHECK (
        (target_type = 'ASSET' AND asset_id IS NOT NULL AND group_key IS NULL)
        OR (target_type = 'GROUP' AND asset_id IS NULL AND group_key IS NOT NULL)),
    CONSTRAINT ck_collection_schedules_group_key CHECK (group_key IS NULL OR group_key ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$'),
    CONSTRAINT ck_collection_schedules_job_type CHECK (job_type IN ('BASIC', 'CONNECTION_TEST', 'RULE_TEST', 'DEEP')),
    CONSTRAINT ck_collection_schedules_deep_reserved CHECK (job_type <> 'DEEP'),
    CONSTRAINT ck_collection_schedules_cadence CHECK (cadence IN ('DAILY', 'WEEKLY')),
    CONSTRAINT ck_collection_schedules_next_run CHECK (NOT enabled OR next_run_at IS NOT NULL),
    CONSTRAINT ck_collection_schedules_revision CHECK (revision >= 0)
);

COMMENT ON TABLE collection_schedules IS '정기 수집 일정. 스케줄 기본 OFF(enabled=false)';

CREATE INDEX ix_collection_schedules_due ON collection_schedules (next_run_at) WHERE enabled;

-- ---------------------------------------------------------------------
-- 3. 수집 작업
-- ---------------------------------------------------------------------
CREATE TABLE scan_jobs (
    id               uuid PRIMARY KEY DEFAULT uuidv7(),
    asset_id         uuid NOT NULL REFERENCES assets (id),
    endpoint_id      uuid NOT NULL,
    job_type         text NOT NULL,
    ruleset_id       uuid REFERENCES rule_sets (id),
    mode             text NOT NULL,
    priority         text NOT NULL DEFAULT 'NORMAL',
    request_key      text NOT NULL,
    status           text NOT NULL DEFAULT 'PENDING',
    cancel_requested boolean NOT NULL DEFAULT false,
    worker_id        uuid REFERENCES workers (id),
    lease_token      uuid,
    lease_until      timestamptz,
    heartbeat_at     timestamptz,
    attempt          integer NOT NULL DEFAULT 0,
    max_attempts     integer NOT NULL DEFAULT 3,
    next_retry_at    timestamptz,
    error_code       text,
    error_detail     text,
    schedule_id      uuid REFERENCES collection_schedules (id),
    requested_by     uuid REFERENCES users (id),
    created_at       timestamptz NOT NULL DEFAULT now(),
    started_at       timestamptz,
    finished_at      timestamptz,
    updated_at       timestamptz NOT NULL DEFAULT now(),
    -- endpoint는 같은 자산의 것이어야 한다(다른 호스트 접속·결과 오귀속 방지)
    CONSTRAINT fk_scan_jobs_endpoint FOREIGN KEY (endpoint_id, asset_id) REFERENCES asset_endpoints (id, asset_id),
    -- 같은 요청 키의 반복 요청은 같은 작업으로 처리(이중 클릭 방지, T-34)
    CONSTRAINT uq_scan_jobs_request_key UNIQUE (request_key),
    CONSTRAINT ck_scan_jobs_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_scan_jobs_job_type CHECK (job_type IN ('BASIC', 'CONNECTION_TEST', 'RULE_TEST', 'DEEP')),
    -- DEEP은 구조만 예약. 기능 구현 시 새 migration으로 이 제약을 제거한다(D-012)
    CONSTRAINT ck_scan_jobs_deep_reserved CHECK (job_type <> 'DEEP'),
    CONSTRAINT ck_scan_jobs_mode CHECK (mode IN ('MOCK', 'REAL')),
    CONSTRAINT ck_scan_jobs_priority CHECK (priority IN ('NORMAL', 'HIGH', 'URGENT')),
    CONSTRAINT ck_scan_jobs_status CHECK (status IN (
        'PENDING', 'RUNNING', 'RETRY_PENDING', 'SUCCESS', 'FAILED', 'TIMEOUT', 'CANCELLED')),
    CONSTRAINT ck_scan_jobs_attempt CHECK (attempt >= 0 AND max_attempts BETWEEN 1 AND 10 AND attempt <= max_attempts),
    CONSTRAINT ck_scan_jobs_running_lease CHECK (
        status <> 'RUNNING'
        OR (worker_id IS NOT NULL AND lease_token IS NOT NULL AND lease_until IS NOT NULL AND started_at IS NOT NULL)),
    CONSTRAINT ck_scan_jobs_retry_at CHECK (status <> 'RETRY_PENDING' OR next_retry_at IS NOT NULL),
    CONSTRAINT ck_scan_jobs_finished CHECK (
        (status IN ('SUCCESS', 'FAILED', 'TIMEOUT', 'CANCELLED')) = (finished_at IS NOT NULL)),
    CONSTRAINT ck_scan_jobs_error_code CHECK (error_code IS NULL OR error_code IN (
        'CONFIG_REQUIRED', 'POLICY_DENIED', 'HOST_KEY_MISMATCH', 'TLS_ERROR', 'AUTH_FAILED',
        'PERMISSION_DENIED', 'CONNECTION_TIMEOUT', 'NETWORK_ERROR', 'PROBE_TIMEOUT', 'LIMIT_EXCEEDED',
        'PARSE_ERROR', 'UNSUPPORTED', 'DB_ERROR', 'LEASE_LOST', 'CANCELLED')),
    CONSTRAINT ck_scan_jobs_failure_code CHECK (status NOT IN ('FAILED', 'TIMEOUT') OR error_code IS NOT NULL),
    -- 오류 상세는 비밀·원격 출력 원문을 제거한 요약만 저장
    CONSTRAINT ck_scan_jobs_error_detail_len CHECK (error_detail IS NULL OR char_length(error_detail) <= 2000)
);

COMMENT ON TABLE scan_jobs IS 'DB 작업 큐. PENDING→RUNNING→SUCCESS/FAILED/TIMEOUT/CANCELLED, RETRY_PENDING→PENDING';
COMMENT ON COLUMN scan_jobs.lease_token IS 'claim마다 새로 발급. 결과 저장 시 현재 값과 일치해야 한다(fencing)';
COMMENT ON COLUMN scan_jobs.cancel_requested IS '웹의 취소 요청 플래그. 워커가 확인 후 CANCELLED로 종료';

-- 동일 자산은 한 번에 하나의 활성 작업만(§8.2)
CREATE UNIQUE INDEX uq_scan_jobs_active_per_asset ON scan_jobs (asset_id)
    WHERE status IN ('PENDING', 'RUNNING', 'RETRY_PENDING');
-- claim 조회용(우선순위·재시도 시각). 실제 정렬 규칙은 수집기 Mapper에서 고정
CREATE INDEX ix_scan_jobs_claim ON scan_jobs (status, priority, next_retry_at, created_at)
    WHERE status IN ('PENDING', 'RETRY_PENDING');
CREATE INDEX ix_scan_jobs_lease ON scan_jobs (lease_until) WHERE status = 'RUNNING';
CREATE INDEX ix_scan_jobs_asset_created ON scan_jobs (asset_id, created_at DESC);

-- 상태 전이 규칙과 종료 상태 불변을 모든 계정에 강제한다.
CREATE FUNCTION tg_scan_jobs_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'P27_JOB_IMMUTABLE: scan jobs cannot be deleted'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF OLD.status IN ('SUCCESS', 'FAILED', 'TIMEOUT', 'CANCELLED') THEN
        RAISE EXCEPTION 'P27_JOB_IMMUTABLE: finished job % cannot change', OLD.id
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF NEW.id <> OLD.id OR NEW.asset_id <> OLD.asset_id OR NEW.endpoint_id <> OLD.endpoint_id
       OR NEW.job_type <> OLD.job_type OR NEW.mode <> OLD.mode OR NEW.request_key <> OLD.request_key
       OR NEW.ruleset_id IS DISTINCT FROM OLD.ruleset_id OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'P27_JOB_IMMUTABLE: request columns cannot change'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF NEW.status <> OLD.status AND NOT (
           (OLD.status = 'PENDING'       AND NEW.status IN ('RUNNING', 'CANCELLED'))
        OR (OLD.status = 'RUNNING'       AND NEW.status IN ('SUCCESS', 'FAILED', 'TIMEOUT', 'CANCELLED', 'RETRY_PENDING'))
        OR (OLD.status = 'RETRY_PENDING' AND NEW.status IN ('PENDING', 'CANCELLED'))) THEN
        RAISE EXCEPTION 'P27_JOB_STATE: invalid transition % -> %', OLD.status, NEW.status
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    -- 취소 요청은 되돌릴 수 없다
    IF OLD.cancel_requested AND NOT NEW.cancel_requested THEN
        RAISE EXCEPTION 'P27_JOB_STATE: cancel request cannot be withdrawn'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

CREATE TRIGGER tr_scan_jobs_guard
    BEFORE UPDATE OR DELETE ON scan_jobs
    FOR EACH ROW EXECUTE FUNCTION tg_scan_jobs_guard();

-- ---------------------------------------------------------------------
-- 4. 수집 실행 (작업 시도 단위)
-- ---------------------------------------------------------------------
CREATE TABLE scan_runs (
    id               uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id           uuid NOT NULL REFERENCES scan_jobs (id),
    attempt_no       integer NOT NULL,
    lease_token      uuid NOT NULL,
    worker_id        uuid NOT NULL REFERENCES workers (id),
    mode             text NOT NULL,
    started_at       timestamptz NOT NULL DEFAULT now(),
    finished_at      timestamptz,
    outcome          text,
    error_code       text,
    engine_version   text NOT NULL,
    policy_version   text NOT NULL,
    coverage_summary jsonb,
    CONSTRAINT uq_scan_runs_job_attempt UNIQUE (job_id, attempt_no),
    CONSTRAINT ck_scan_runs_attempt CHECK (attempt_no >= 1),
    CONSTRAINT ck_scan_runs_mode CHECK (mode IN ('MOCK', 'REAL')),
    CONSTRAINT ck_scan_runs_outcome CHECK (outcome IS NULL OR outcome IN (
        'SUCCESS', 'PARTIAL_SUCCESS', 'FAILED', 'TIMEOUT', 'CANCELLED', 'ABANDONED')),
    CONSTRAINT ck_scan_runs_finished CHECK ((outcome IS NULL) = (finished_at IS NULL)),
    CONSTRAINT ck_scan_runs_error_code CHECK (error_code IS NULL OR error_code IN (
        'CONFIG_REQUIRED', 'POLICY_DENIED', 'HOST_KEY_MISMATCH', 'TLS_ERROR', 'AUTH_FAILED',
        'PERMISSION_DENIED', 'CONNECTION_TIMEOUT', 'NETWORK_ERROR', 'PROBE_TIMEOUT', 'LIMIT_EXCEEDED',
        'PARSE_ERROR', 'UNSUPPORTED', 'DB_ERROR', 'LEASE_LOST', 'CANCELLED')),
    CONSTRAINT ck_scan_runs_versions_len CHECK (
        char_length(engine_version) BETWEEN 1 AND 64 AND char_length(policy_version) BETWEEN 1 AND 64),
    CONSTRAINT ck_scan_runs_coverage_summary CHECK (coverage_summary IS NULL OR pg_column_size(coverage_summary) <= 16384)
);

COMMENT ON TABLE scan_runs IS '작업 시도별 실행 기록. 종료(outcome 확정) 후 불변';
COMMENT ON COLUMN scan_runs.outcome IS 'PARTIAL_SUCCESS는 일부 범위만 성공. ABANDONED는 lease 상실로 결과 폐기';

CREATE INDEX ix_scan_runs_job ON scan_runs (job_id);
CREATE INDEX ix_scan_runs_started ON scan_runs (started_at);

-- 실행 결과를 쓸 수 있는지 확인한다(fencing). 확인한 작업의 자산 ID를 돌려준다.
-- 실행이 열려 있고(outcome 미확정) 작업의 현재 lease_token과 실행의 lease_token이 같아야 한다.
-- 작업 행을 FOR SHARE로 잠가, 쓰는 트랜잭션이 끝날 때까지 다른 트랜잭션의 lease 회수·재할당을 대기시킨다.
CREATE FUNCTION assert_run_writable(p_run_id uuid) RETURNS uuid
    LANGUAGE plpgsql AS $$
DECLARE
    v_run_token uuid;
    v_outcome   text;
    v_job_token uuid;
    v_status    text;
    v_asset_id  uuid;
BEGIN
    SELECT r.lease_token, r.outcome, j.lease_token, j.status, j.asset_id
      INTO v_run_token, v_outcome, v_job_token, v_status, v_asset_id
      FROM scan_runs r JOIN scan_jobs j ON j.id = r.job_id
     WHERE r.id = p_run_id
       FOR SHARE OF j;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'P27_RUN_NOT_FOUND: run % does not exist', p_run_id
            USING ERRCODE = 'foreign_key_violation';
    END IF;
    IF v_outcome IS NOT NULL THEN
        RAISE EXCEPTION 'P27_RUN_CLOSED: run % is already finished', p_run_id
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF v_status <> 'RUNNING' OR v_job_token IS DISTINCT FROM v_run_token THEN
        RAISE EXCEPTION 'P27_LEASE_LOST: run % no longer holds the job lease', p_run_id
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    RETURN v_asset_id;
END;
$$;

COMMENT ON FUNCTION assert_run_writable(uuid) IS '수집 결과 쓰기 fencing 검사. stale worker 결과 거부(T-11)';

CREATE FUNCTION tg_scan_runs_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    v_job_token  uuid;
    v_status     text;
    v_mode       text;
    v_worker_id  uuid;
    v_attempt    integer;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'P27_RUN_IMMUTABLE: scan runs cannot be deleted'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF TG_OP = 'INSERT' THEN
        -- 실행은 작업의 현재 lease를 가진 워커만 연다. 모드·워커·시도 번호는 작업과 같아야 한다
        SELECT lease_token, status, mode, worker_id, attempt
          INTO v_job_token, v_status, v_mode, v_worker_id, v_attempt
          FROM scan_jobs WHERE id = NEW.job_id
           FOR SHARE;
        IF v_status IS DISTINCT FROM 'RUNNING' OR v_job_token IS DISTINCT FROM NEW.lease_token THEN
            RAISE EXCEPTION 'P27_LEASE_LOST: job % is not leased by this token', NEW.job_id
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
        -- 모의/실제 데이터 혼합 방지(CLAUDE.md §4-1, T-29)
        IF NEW.mode <> v_mode OR NEW.worker_id <> v_worker_id OR NEW.attempt_no <> v_attempt THEN
            RAISE EXCEPTION 'P27_RUN_MISMATCH: run mode/worker/attempt must match job %', NEW.job_id
                USING ERRCODE = 'object_not_in_prerequisite_state';
        END IF;
        RETURN NEW;
    END IF;
    -- UPDATE
    IF OLD.outcome IS NOT NULL THEN
        RAISE EXCEPTION 'P27_RUN_IMMUTABLE: finished run % cannot change', OLD.id
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF NEW.id <> OLD.id OR NEW.job_id <> OLD.job_id OR NEW.attempt_no <> OLD.attempt_no
       OR NEW.lease_token <> OLD.lease_token OR NEW.worker_id <> OLD.worker_id
       OR NEW.mode <> OLD.mode OR NEW.started_at <> OLD.started_at THEN
        RAISE EXCEPTION 'P27_RUN_IMMUTABLE: identity columns cannot change'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    -- ABANDONED 기록(lease 상실 정리)을 제외한 종료·갱신은 현재 lease 보유가 필요하다
    IF NEW.outcome IS DISTINCT FROM 'ABANDONED' THEN
        PERFORM assert_run_writable(OLD.id);
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tr_scan_runs_guard
    BEFORE INSERT OR UPDATE OR DELETE ON scan_runs
    FOR EACH ROW EXECUTE FUNCTION tg_scan_runs_guard();

CREATE TRIGGER tr_scan_runs_no_truncate
    BEFORE TRUNCATE ON scan_runs
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- 규칙 시험 실행 참조(V003에서 선언한 컬럼)
ALTER TABLE detection_rule_versions
    ADD CONSTRAINT fk_detection_rule_versions_tested_run FOREIGN KEY (tested_run_id) REFERENCES scan_runs (id);

-- ---------------------------------------------------------------------
-- 5. 수집 범위 결과 (append-only)
-- ---------------------------------------------------------------------
-- 미발견은 탐색 범위 내 결과일 뿐 미설치 확정이 아니다. 범위별 성공·실패를 남긴다(FR-008, T-04).
CREATE TABLE scan_coverage (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    run_id      uuid NOT NULL REFERENCES scan_runs (id),
    probe_id    text NOT NULL,
    scope       text NOT NULL,
    outcome     text NOT NULL,
    reason_code text,
    observed_at timestamptz NOT NULL,
    CONSTRAINT ck_scan_coverage_probe_id CHECK (probe_id ~ '^[A-Z][A-Z0-9_.-]{0,63}$'),
    CONSTRAINT ck_scan_coverage_scope CHECK (scope IN (
        'OS_INFO', 'PACKAGES', 'PROCESSES', 'LISTENING_PORTS', 'REGISTRY_UNINSTALL', 'HOTFIX', 'FILE_SCAN')),
    CONSTRAINT ck_scan_coverage_outcome CHECK (outcome IN ('COMPLETE', 'PARTIAL', 'FAILED', 'SKIPPED', 'NOT_SUPPORTED')),
    CONSTRAINT ck_scan_coverage_reason_code CHECK (reason_code IS NULL OR reason_code IN (
        'CONFIG_REQUIRED', 'POLICY_DENIED', 'HOST_KEY_MISMATCH', 'TLS_ERROR', 'AUTH_FAILED',
        'PERMISSION_DENIED', 'CONNECTION_TIMEOUT', 'NETWORK_ERROR', 'PROBE_TIMEOUT', 'LIMIT_EXCEEDED',
        'PARSE_ERROR', 'UNSUPPORTED', 'DB_ERROR', 'LEASE_LOST', 'CANCELLED')),
    CONSTRAINT ck_scan_coverage_reason_required CHECK (outcome IN ('COMPLETE') OR reason_code IS NOT NULL)
);

COMMENT ON TABLE scan_coverage IS '실행별 수집 범위 결과. append-only';

CREATE INDEX ix_scan_coverage_run ON scan_coverage (run_id);

-- 실행 하위 결과 삽입 시 fencing과 자산 일치를 검사한다.
-- 관측·이벤트의 자산은 실행이 속한 작업의 자산과 같아야 한다(다른 자산으로 결과 오귀속 방지).
CREATE FUNCTION tg_run_child_insert_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    v_job_asset uuid;
    v_row_asset uuid;
BEGIN
    v_job_asset := assert_run_writable(NEW.run_id);
    IF TG_TABLE_NAME IN ('os_observations', 'change_events') THEN
        v_row_asset := (to_jsonb(NEW) ->> 'asset_id')::uuid;
    ELSIF TG_TABLE_NAME = 'observations' THEN
        SELECT asset_id INTO v_row_asset FROM installations WHERE id = (to_jsonb(NEW) ->> 'installation_id')::uuid;
    ELSE
        RETURN NEW;
    END IF;
    IF v_row_asset IS DISTINCT FROM v_job_asset THEN
        RAISE EXCEPTION 'P27_RUN_ASSET_MISMATCH: % row asset does not match run job asset', TG_TABLE_NAME
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    RETURN NEW;
END;
$$;

COMMENT ON FUNCTION tg_run_child_insert_guard() IS '실행 하위 결과(범위·증거·관측·변경 이벤트) 삽입 시 fencing·자산 일치 검사';

CREATE TRIGGER tr_scan_coverage_fencing
    BEFORE INSERT ON scan_coverage
    FOR EACH ROW EXECUTE FUNCTION tg_run_child_insert_guard();

CREATE TRIGGER tr_scan_coverage_append_only
    BEFORE UPDATE OR DELETE ON scan_coverage
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_scan_coverage_no_truncate
    BEFORE TRUNCATE ON scan_coverage
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();
