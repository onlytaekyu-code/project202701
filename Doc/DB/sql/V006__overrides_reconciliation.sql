-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V006__overrides_reconciliation.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V006 수동 보정(M)·보정 이력, 정합성 상태·정합성 이력
-- 관련: DEV-01 WP-01-01, FR-032~035, 기획안 v0.4 §6, 설계서 v1.4 §4.2·§4.3, D-011(계산 로직은 DEV-06), D-012
-- 원칙: 자동 관측(A)은 불변, 수동 보정(M)은 별도 저장, 유효 관리값(E)은 활성 M 우선.
--       필드당 활성 보정은 하나. 보정 해제는 이력을 지우지 않고 active=false로 바꾼다(§6.4).
--       비교·검토·신선도·탐지 상태는 서로 독립 관리한다(CLAUDE.md §4-5).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 수동 보정
-- ---------------------------------------------------------------------
CREATE TABLE os_overrides (
    id                  uuid PRIMARY KEY DEFAULT uuidv7(),
    asset_id            uuid NOT NULL REFERENCES assets (id),
    field_code          text NOT NULL,
    manual_value        jsonb NOT NULL,
    base_observation_id uuid REFERENCES os_observations (id),
    active              boolean NOT NULL DEFAULT true,
    revision            bigint NOT NULL DEFAULT 0,
    author              uuid NOT NULL REFERENCES users (id),
    reason              text NOT NULL,
    source              text NOT NULL,
    request_key         text NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    deactivated_at      timestamptz,
    deactivated_by      uuid REFERENCES users (id),
    CONSTRAINT uq_os_overrides_request_key UNIQUE (request_key),
    CONSTRAINT ck_os_overrides_field_code CHECK (field_code IN ('OS_NAME', 'OS_VERSION', 'KERNEL', 'ARCH')),
    CONSTRAINT ck_os_overrides_value CHECK (pg_column_size(manual_value) <= 4096),
    CONSTRAINT ck_os_overrides_reason_len CHECK (char_length(reason) BETWEEN 1 AND 1000),
    CONSTRAINT ck_os_overrides_source CHECK (source IN ('WEB', 'XLSX')),
    CONSTRAINT ck_os_overrides_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_os_overrides_deactivation CHECK (
        (active AND deactivated_at IS NULL AND deactivated_by IS NULL)
        OR (NOT active AND deactivated_at IS NOT NULL AND deactivated_by IS NOT NULL)),
    CONSTRAINT ck_os_overrides_revision CHECK (revision >= 0)
);

COMMENT ON TABLE os_overrides IS 'OS 필드 수동 보정(M). 필드당 활성 1건, 해제는 active=false';
COMMENT ON COLUMN os_overrides.base_observation_id IS '보정 시점에 기준으로 본 자동 관측. 관측이 없으면 NULL(수동 등록)';

CREATE UNIQUE INDEX uq_os_overrides_active_field ON os_overrides (asset_id, field_code) WHERE active;
CREATE INDEX ix_os_overrides_asset ON os_overrides (asset_id);

CREATE TABLE installation_overrides (
    id                  uuid PRIMARY KEY DEFAULT uuidv7(),
    installation_id     uuid NOT NULL REFERENCES installations (id),
    field_code          text NOT NULL,
    manual_value        jsonb NOT NULL,
    base_observation_id uuid REFERENCES observations (id),
    active              boolean NOT NULL DEFAULT true,
    revision            bigint NOT NULL DEFAULT 0,
    author              uuid NOT NULL REFERENCES users (id),
    reason              text NOT NULL,
    source              text NOT NULL,
    request_key         text NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    deactivated_at      timestamptz,
    deactivated_by      uuid REFERENCES users (id),
    CONSTRAINT uq_installation_overrides_request_key UNIQUE (request_key),
    CONSTRAINT ck_installation_overrides_field_code CHECK (field_code IN ('VERSION', 'INSTALL_PATH', 'RUNNING_STATE')),
    CONSTRAINT ck_installation_overrides_value CHECK (pg_column_size(manual_value) <= 4096),
    CONSTRAINT ck_installation_overrides_reason_len CHECK (char_length(reason) BETWEEN 1 AND 1000),
    CONSTRAINT ck_installation_overrides_source CHECK (source IN ('WEB', 'XLSX')),
    CONSTRAINT ck_installation_overrides_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_installation_overrides_deactivation CHECK (
        (active AND deactivated_at IS NULL AND deactivated_by IS NULL)
        OR (NOT active AND deactivated_at IS NOT NULL AND deactivated_by IS NOT NULL)),
    CONSTRAINT ck_installation_overrides_revision CHECK (revision >= 0)
);

COMMENT ON TABLE installation_overrides IS '설치 인스턴스 필드 수동 보정(M). 필드당 활성 1건, 해제는 active=false';

CREATE UNIQUE INDEX uq_installation_overrides_active_field ON installation_overrides (installation_id, field_code) WHERE active;
CREATE INDEX ix_installation_overrides_installation ON installation_overrides (installation_id);

-- 보정 내용은 불변. 허용되는 변경은 활성 해제(active true→false)와 그에 따른 revision 증가뿐이다.
-- 재수정(REEDIT)은 기존 보정 해제 + 새 보정 행 생성으로 처리한다.
CREATE FUNCTION tg_overrides_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    v_old jsonb;
    v_new jsonb;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'P27_OVERRIDE_IMMUTABLE: overrides cannot be deleted'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF NOT OLD.active THEN
        RAISE EXCEPTION 'P27_OVERRIDE_IMMUTABLE: inactive override % cannot change', OLD.id
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    v_old := to_jsonb(OLD) - ARRAY['active', 'revision', 'deactivated_at', 'deactivated_by'];
    v_new := to_jsonb(NEW) - ARRAY['active', 'revision', 'deactivated_at', 'deactivated_by'];
    IF v_old <> v_new THEN
        RAISE EXCEPTION 'P27_OVERRIDE_IMMUTABLE: override content cannot change; deactivate and create a new override'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF NEW.revision <= OLD.revision THEN
        RAISE EXCEPTION 'P27_OVERRIDE_REVISION: revision must increase'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tr_os_overrides_guard BEFORE UPDATE OR DELETE ON os_overrides
    FOR EACH ROW EXECUTE FUNCTION tg_overrides_guard();
CREATE TRIGGER tr_os_overrides_no_truncate BEFORE TRUNCATE ON os_overrides
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_installation_overrides_guard BEFORE UPDATE OR DELETE ON installation_overrides
    FOR EACH ROW EXECUTE FUNCTION tg_overrides_guard();
CREATE TRIGGER tr_installation_overrides_no_truncate BEFORE TRUNCATE ON installation_overrides
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 2. 보정 이력 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE override_events (
    id             uuid PRIMARY KEY DEFAULT uuidv7(),
    subject_type   text NOT NULL,
    subject_id     uuid NOT NULL,
    override_id    uuid NOT NULL,
    field_code     text NOT NULL,
    event_type     text NOT NULL,
    previous_value jsonb,
    next_value     jsonb,
    actor          uuid NOT NULL REFERENCES users (id),
    source         text NOT NULL,
    reason         text NOT NULL,
    request_key    text NOT NULL,
    correlation_id text,
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_override_events_subject_type CHECK (subject_type IN ('OS', 'INSTALLATION')),
    CONSTRAINT ck_override_events_field_code CHECK (
        (subject_type = 'OS' AND field_code IN ('OS_NAME', 'OS_VERSION', 'KERNEL', 'ARCH'))
        OR (subject_type = 'INSTALLATION' AND field_code IN ('VERSION', 'INSTALL_PATH', 'RUNNING_STATE'))),
    CONSTRAINT ck_override_events_event_type CHECK (event_type IN ('CREATED', 'REEDITED', 'DEACTIVATED', 'LINKED', 'UNLINKED')),
    CONSTRAINT ck_override_events_source CHECK (source IN ('WEB', 'XLSX')),
    CONSTRAINT ck_override_events_reason_len CHECK (char_length(reason) BETWEEN 1 AND 1000),
    CONSTRAINT ck_override_events_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_override_events_values_size CHECK (
        (previous_value IS NULL OR pg_column_size(previous_value) <= 4096)
        AND (next_value IS NULL OR pg_column_size(next_value) <= 4096))
);

COMMENT ON TABLE override_events IS '보정 생성·재수정·해제·연결 이력(수정자/사유/출처/시각). append-only';
COMMENT ON COLUMN override_events.override_id IS 'subject_type에 따라 os_overrides 또는 installation_overrides의 ID';

CREATE INDEX ix_override_events_subject ON override_events (subject_type, subject_id, occurred_at DESC);
CREATE INDEX ix_override_events_actor ON override_events (actor, occurred_at DESC);

CREATE TRIGGER tr_override_events_append_only BEFORE UPDATE OR DELETE ON override_events
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_override_events_no_truncate BEFORE TRUNCATE ON override_events
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 3. 정합성 상태 (필드 단위 projection, 상태 변경 시 upsert)
-- ---------------------------------------------------------------------
CREATE TABLE reconciliation (
    subject_type         text NOT NULL,
    subject_id           uuid NOT NULL,
    field_code           text NOT NULL,
    comparison_state     text NOT NULL,
    review_state         text NOT NULL DEFAULT 'NONE',
    observation_id       uuid,
    override_id          uuid,
    override_revision    bigint,
    has_manual_override  boolean NOT NULL DEFAULT false,
    ever_manually_edited boolean NOT NULL DEFAULT false,
    checked_at           timestamptz NOT NULL DEFAULT now(),
    revision             bigint NOT NULL DEFAULT 0,
    CONSTRAINT pk_reconciliation PRIMARY KEY (subject_type, subject_id, field_code),
    CONSTRAINT ck_reconciliation_subject_type CHECK (subject_type IN ('OS', 'INSTALLATION')),
    CONSTRAINT ck_reconciliation_field_code CHECK (
        (subject_type = 'OS' AND field_code IN ('OS_NAME', 'OS_VERSION', 'KERNEL', 'ARCH'))
        OR (subject_type = 'INSTALLATION' AND field_code IN ('VERSION', 'INSTALL_PATH', 'RUNNING_STATE'))),
    CONSTRAINT ck_reconciliation_comparison_state CHECK (comparison_state IN (
        'AUTO_ONLY', 'MATCH', 'MISMATCH', 'MANUAL_ONLY', 'UNVERIFIABLE')),
    CONSTRAINT ck_reconciliation_review_state CHECK (review_state IN ('NONE', 'PENDING', 'ACKNOWLEDGED')),
    -- 상태별 최소 근거: 보정 관련 상태는 활성 보정이 있어야 하고, 보정 사실은 사라지지 않는다
    CONSTRAINT ck_reconciliation_manual_flags CHECK (
        (has_manual_override = (override_id IS NOT NULL))
        AND (NOT has_manual_override OR ever_manually_edited)
        AND (comparison_state NOT IN ('MATCH', 'MISMATCH', 'MANUAL_ONLY') OR has_manual_override)
        AND (comparison_state <> 'AUTO_ONLY' OR (NOT has_manual_override AND observation_id IS NOT NULL))
        AND (comparison_state NOT IN ('MATCH', 'MISMATCH') OR observation_id IS NOT NULL)
        AND (override_id IS NULL) = (override_revision IS NULL)),
    CONSTRAINT ck_reconciliation_revision CHECK (revision >= 0)
);

COMMENT ON TABLE reconciliation IS '필드별 비교·검토 상태 projection. 계산 로직은 DEV-06 서비스(D-011)';
COMMENT ON COLUMN reconciliation.observation_id IS '비교 기준 자동 관측 ID(subject_type에 따라 os_observations 또는 observations)';
COMMENT ON COLUMN reconciliation.ever_manually_edited IS '한 번이라도 수동 보정된 적이 있으면 true. 일치해도 유지';

CREATE INDEX ix_reconciliation_states ON reconciliation (subject_type, comparison_state, review_state);

-- ---------------------------------------------------------------------
-- 4. 정합성 이력 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE reconciliation_events (
    id                    uuid PRIMARY KEY DEFAULT uuidv7(),
    subject_type          text NOT NULL,
    subject_id            uuid NOT NULL,
    field_code            text NOT NULL,
    event_type            text NOT NULL,
    from_comparison_state text,
    to_comparison_state   text NOT NULL,
    from_review_state     text,
    to_review_state       text NOT NULL,
    basis                 jsonb NOT NULL,
    actor                 uuid REFERENCES users (id),
    reason                text,
    request_key           text,
    occurred_at           timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_reconciliation_events_subject_type CHECK (subject_type IN ('OS', 'INSTALLATION')),
    CONSTRAINT ck_reconciliation_events_event_type CHECK (event_type IN (
        'STATE_CHANGED', 'KEEP_MANUAL', 'ACCEPT_AUTO', 'REEDIT', 'REOPENED')),
    CONSTRAINT ck_reconciliation_events_states CHECK (
        (from_comparison_state IS NULL OR from_comparison_state IN ('AUTO_ONLY', 'MATCH', 'MISMATCH', 'MANUAL_ONLY', 'UNVERIFIABLE'))
        AND to_comparison_state IN ('AUTO_ONLY', 'MATCH', 'MISMATCH', 'MANUAL_ONLY', 'UNVERIFIABLE')
        AND (from_review_state IS NULL OR from_review_state IN ('NONE', 'PENDING', 'ACKNOWLEDGED'))
        AND to_review_state IN ('NONE', 'PENDING', 'ACKNOWLEDGED')),
    -- 작업자 검토 처리는 행위자·사유·요청 키가 필요하다. 시스템 재계산(STATE_CHANGED, REOPENED)은 actor 없음 허용
    CONSTRAINT ck_reconciliation_events_review_actor CHECK (
        event_type IN ('STATE_CHANGED', 'REOPENED')
        OR (actor IS NOT NULL AND reason IS NOT NULL AND char_length(reason) BETWEEN 1 AND 1000
            AND request_key IS NOT NULL)),
    CONSTRAINT ck_reconciliation_events_basis CHECK (jsonb_typeof(basis) = 'object' AND pg_column_size(basis) <= 4096),
    CONSTRAINT ck_reconciliation_events_request_key_len CHECK (request_key IS NULL OR char_length(request_key) BETWEEN 8 AND 128)
);

COMMENT ON TABLE reconciliation_events IS '정합성 상태 전이·검토 처리 이력. basis에 기준 관측 ID·보정 revision 보존. append-only';

CREATE INDEX ix_reconciliation_events_subject ON reconciliation_events (subject_type, subject_id, field_code, occurred_at DESC);

CREATE TRIGGER tr_reconciliation_events_append_only BEFORE UPDATE OR DELETE ON reconciliation_events
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_reconciliation_events_no_truncate BEFORE TRUNCATE ON reconciliation_events
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();
