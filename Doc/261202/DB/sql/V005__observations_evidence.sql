-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V005__observations_evidence.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V005 자동 관측(A) 원본·증거, 최신 관측 projection, 변경 이벤트
-- 관련: DEV-01 WP-01-01, FR-005/008/009/010/014/018, 기획안 v0.4 §6.1·§7, D-012, T-01/04/05/23
-- 원칙: 자동 관측은 불변 기록이다(CLAUDE.md §4-5). 실패·미발견·확인 불가를 미설치로 단정하지 않는다.
--       원본 버전 문자열은 그대로 보존하고 정규화 값은 별도 컬럼에 둔다(FR-014).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 증거 (append-only)
-- ---------------------------------------------------------------------
-- 무제한 stdout 원문이 아니라 비밀을 제거한 메타데이터와 해시만 저장한다(§6.1, T-14).
CREATE TABLE evidence (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    run_id             uuid NOT NULL REFERENCES scan_runs (id),
    probe_id           text NOT NULL,
    rule_version_id    uuid REFERENCES detection_rule_versions (id),
    scope              text NOT NULL,
    sanitized_metadata jsonb NOT NULL,
    content_hash       text NOT NULL,
    observed_at        timestamptz NOT NULL,
    CONSTRAINT ck_evidence_probe_id CHECK (probe_id ~ '^[A-Z][A-Z0-9_.-]{0,63}$'),
    CONSTRAINT ck_evidence_scope CHECK (scope IN (
        'OS_INFO', 'PACKAGES', 'PROCESSES', 'LISTENING_PORTS', 'REGISTRY_UNINSTALL', 'HOTFIX', 'FILE_SCAN')),
    CONSTRAINT ck_evidence_metadata CHECK (jsonb_typeof(sanitized_metadata) = 'object' AND pg_column_size(sanitized_metadata) <= 32768),
    -- SHA-256 hex
    CONSTRAINT ck_evidence_hash CHECK (content_hash ~ '^[0-9a-f]{64}$')
);

COMMENT ON TABLE evidence IS '관측 증거. 비밀 제거 메타데이터+해시만 저장, append-only';

CREATE INDEX ix_evidence_run ON evidence (run_id);

-- ---------------------------------------------------------------------
-- 2. OS 관측 원본 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE os_observations (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    run_id      uuid NOT NULL REFERENCES scan_runs (id),
    asset_id    uuid NOT NULL REFERENCES assets (id),
    raw_os      text,
    raw_version text,
    kernel      text,
    arch        text,
    source      text NOT NULL,
    confidence  text NOT NULL,
    evidence_id uuid REFERENCES evidence (id),
    observed_at timestamptz NOT NULL,
    CONSTRAINT ck_os_observations_lengths CHECK (
        (raw_os IS NULL OR char_length(raw_os) <= 200)
        AND (raw_version IS NULL OR char_length(raw_version) <= 200)
        AND (kernel IS NULL OR char_length(kernel) <= 200)
        AND (arch IS NULL OR char_length(arch) <= 50)),
    CONSTRAINT ck_os_observations_any_value CHECK (num_nonnulls(raw_os, raw_version, kernel, arch) > 0),
    CONSTRAINT ck_os_observations_source CHECK (source IN ('OS_RELEASE', 'UNAME', 'PACKAGE_MANAGER', 'WMI', 'REGISTRY', 'MOCK')),
    CONSTRAINT ck_os_observations_confidence CHECK (confidence IN ('CONFIRMED', 'INFERRED'))
);

COMMENT ON TABLE os_observations IS 'OS 자동 관측(A) 원본. 불변';

CREATE INDEX ix_os_observations_asset_observed ON os_observations (asset_id, observed_at DESC);
CREATE INDEX ix_os_observations_run ON os_observations (run_id);

-- ---------------------------------------------------------------------
-- 3. 설치 관측 원본 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE observations (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    run_id             uuid NOT NULL REFERENCES scan_runs (id),
    installation_id    uuid NOT NULL REFERENCES installations (id),
    raw_version        text NOT NULL,
    normalized_version text,
    version_scheme     text NOT NULL,
    epoch              integer,
    release            text,
    running_state      text NOT NULL DEFAULT 'UNKNOWN',
    evidence_id        uuid REFERENCES evidence (id),
    confidence         text NOT NULL,
    observed_at        timestamptz NOT NULL,
    CONSTRAINT ck_observations_raw_version_len CHECK (char_length(raw_version) BETWEEN 1 AND 200),
    CONSTRAINT ck_observations_normalized_len CHECK (normalized_version IS NULL OR char_length(normalized_version) <= 200),
    CONSTRAINT ck_observations_version_scheme CHECK (version_scheme IN (
        'RPM', 'DPKG', 'DOTTED_NUMERIC', 'JAVA', 'SEMVER', 'WINDOWS_BUILD', 'AIX_LPP', 'SOLARIS_PKG', 'HPUX_SW', 'OPAQUE')),
    CONSTRAINT ck_observations_epoch CHECK (epoch IS NULL OR epoch >= 0),
    CONSTRAINT ck_observations_release_len CHECK (release IS NULL OR char_length(release) <= 100),
    CONSTRAINT ck_observations_running_state CHECK (running_state IN ('RUNNING', 'NOT_RUNNING', 'UNKNOWN')),
    CONSTRAINT ck_observations_confidence CHECK (confidence IN ('CONFIRMED', 'INFERRED'))
);

COMMENT ON TABLE observations IS '설치 인스턴스 자동 관측(A) 원본. 원문 버전·비교 체계·epoch/release 보존, 불변';
COMMENT ON COLUMN observations.raw_version IS '수집 원문 버전(표시·근거용). 비교는 version_scheme별 비교기가 수행';

CREATE INDEX ix_observations_installation_observed ON observations (installation_id, observed_at DESC);
CREATE INDEX ix_observations_run ON observations (run_id);

-- 관측·증거 삽입 시 fencing 검사, 이후 수정·삭제 금지
CREATE TRIGGER tr_evidence_fencing BEFORE INSERT ON evidence
    FOR EACH ROW EXECUTE FUNCTION tg_run_child_insert_guard();
CREATE TRIGGER tr_evidence_append_only BEFORE UPDATE OR DELETE ON evidence
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_evidence_no_truncate BEFORE TRUNCATE ON evidence
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_os_observations_fencing BEFORE INSERT ON os_observations
    FOR EACH ROW EXECUTE FUNCTION tg_run_child_insert_guard();
CREATE TRIGGER tr_os_observations_append_only BEFORE UPDATE OR DELETE ON os_observations
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_os_observations_no_truncate BEFORE TRUNCATE ON os_observations
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_observations_fencing BEFORE INSERT ON observations
    FOR EACH ROW EXECUTE FUNCTION tg_run_child_insert_guard();
CREATE TRIGGER tr_observations_append_only BEFORE UPDATE OR DELETE ON observations
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_observations_no_truncate BEFORE TRUNCATE ON observations
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 4. 최신 관측 projection (수집기 전용 갱신, 이력으로 재구축 가능)
-- ---------------------------------------------------------------------
-- 신선도(FRESH/STALE/NEVER_COLLECTED)는 시간에 따라 변하므로 저장하지 않고
-- last_success_at과 설정 기준(app_settings)으로 조회 시 계산한다(설계서 v1.4 UI-07-F11 "서버 산출 값").
CREATE TABLE latest_os (
    asset_id        uuid PRIMARY KEY REFERENCES assets (id),
    observation_id  uuid REFERENCES os_observations (id),
    last_success_at timestamptz,
    last_attempt_at timestamptz NOT NULL,
    last_run_id     uuid REFERENCES scan_runs (id),
    detection_state text NOT NULL,
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_latest_os_detection_state CHECK (detection_state IN (
        'CONFIRMED', 'INFERRED', 'NOT_FOUND', 'UNVERIFIABLE', 'FAILED')),
    -- 성공 관측이 있으면 마지막 성공 시각이 있어야 한다. 실패해도 마지막 정상 관측은 유지한다
    CONSTRAINT ck_latest_os_success CHECK (observation_id IS NULL OR last_success_at IS NOT NULL)
);

COMMENT ON TABLE latest_os IS '자산별 최신 OS 관측 projection. 실패 시 마지막 정상 관측 보존(FR-010)';

CREATE TABLE latest_installation (
    installation_id uuid PRIMARY KEY REFERENCES installations (id),
    observation_id  uuid REFERENCES observations (id),
    last_success_at timestamptz,
    last_attempt_at timestamptz NOT NULL,
    last_run_id     uuid REFERENCES scan_runs (id),
    detection_state text NOT NULL,
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_latest_installation_detection_state CHECK (detection_state IN (
        'CONFIRMED', 'INFERRED', 'NOT_FOUND', 'UNVERIFIABLE', 'FAILED')),
    CONSTRAINT ck_latest_installation_success CHECK (observation_id IS NULL OR last_success_at IS NOT NULL)
);

COMMENT ON TABLE latest_installation IS '설치별 최신 관측 projection. 미발견은 범위 내 결과일 뿐 미설치 확정 아님';

CREATE INDEX ix_latest_installation_state ON latest_installation (detection_state);

-- ---------------------------------------------------------------------
-- 5. 변경 이벤트 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE change_events (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    asset_id           uuid NOT NULL REFERENCES assets (id),
    installation_id    uuid,
    subject_type       text NOT NULL,
    event_type         text NOT NULL,
    run_id             uuid NOT NULL REFERENCES scan_runs (id),
    old_observation_id uuid,
    new_observation_id uuid,
    coverage           jsonb,
    occurred_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_change_events_installation FOREIGN KEY (installation_id, asset_id)
        REFERENCES installations (id, asset_id),
    CONSTRAINT ck_change_events_subject_type CHECK (subject_type IN ('OS', 'INSTALLATION')),
    CONSTRAINT ck_change_events_subject CHECK (
        (subject_type = 'OS' AND installation_id IS NULL)
        OR (subject_type = 'INSTALLATION' AND installation_id IS NOT NULL)),
    CONSTRAINT ck_change_events_event_type CHECK (event_type IN (
        'NEW_INSTALLATION', 'VERSION_CHANGED', 'REMOVAL_CANDIDATE', 'REAPPEARED', 'OS_CHANGED', 'RUNNING_STATE_CHANGED')),
    CONSTRAINT ck_change_events_coverage CHECK (coverage IS NULL OR pg_column_size(coverage) <= 8192)
);

COMMENT ON TABLE change_events IS '신규·변경·삭제 후보 이벤트(FR-009). 관측 ID는 subject_type에 따라 os_observations 또는 observations를 가리킨다';

CREATE INDEX ix_change_events_asset_occurred ON change_events (asset_id, occurred_at DESC);
CREATE INDEX ix_change_events_installation ON change_events (installation_id) WHERE installation_id IS NOT NULL;

CREATE TRIGGER tr_change_events_fencing BEFORE INSERT ON change_events
    FOR EACH ROW EXECUTE FUNCTION tg_run_child_insert_guard();
CREATE TRIGGER tr_change_events_append_only BEFORE UPDATE OR DELETE ON change_events
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_change_events_no_truncate BEFORE TRUNCATE ON change_events
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();
