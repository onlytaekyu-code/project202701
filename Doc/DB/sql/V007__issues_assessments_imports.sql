-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V007__issues_assessments_imports.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V007 보안 이슈·조건·후보 검색 스냅샷, 영향 판단·조치, 엑셀 batch, 저장 필터
-- 관련: DEV-01 WP-01-01, FR-002/026~028/030/035, 기획안 v0.4 §6.4·§9·§11, D-012, T-03/16/25/26/31/34
-- 원칙: 검색 결과는 영향 후보이며 최종 판단은 관리자가 근거와 함께 기록한다(BL-07).
--       자동값 또는 관리값 중 하나라도 조건을 만족하면 후보에서 누락하지 않는다(CLAUDE.md §4-6).
--       xlsx는 교환 수단이며 DB가 원본이다. 검증·미리보기·확정은 원자적이다(CLAUDE.md §4-7).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 보안 이슈와 조건
-- ---------------------------------------------------------------------
CREATE TABLE security_issues (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    external_id        text,
    title              text NOT NULL,
    source_url         text NOT NULL,
    state              text NOT NULL DEFAULT 'NEW',
    owner_name         text,
    condition_revision integer NOT NULL DEFAULT 1,
    revision           bigint NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid REFERENCES users (id),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    updated_by         uuid REFERENCES users (id),
    CONSTRAINT ck_security_issues_external_id CHECK (external_id IS NULL OR external_id ~ '^[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}$'),
    CONSTRAINT ck_security_issues_title_len CHECK (char_length(title) BETWEEN 1 AND 300),
    -- 출처 URL은 표시·근거용이다. 웹 서버가 이 주소를 호출하지 않는다(SSRF 방지, CLAUDE.md §9.1)
    CONSTRAINT ck_security_issues_source_url CHECK (char_length(source_url) <= 2000 AND source_url ~ '^https?://[^[:space:]]+$'),
    CONSTRAINT ck_security_issues_state CHECK (state IN ('NEW', 'INVESTIGATING', 'COMPLETED', 'CLOSED')),
    -- 담당자는 시스템 사용자가 아닐 수 있어 users FK를 두지 않는다(D-015)
    CONSTRAINT ck_security_issues_owner_name CHECK (
        owner_name IS NULL
        OR (char_length(owner_name) BETWEEN 1 AND 100 AND owner_name = btrim(owner_name) AND owner_name !~ '[[:cntrl:]]')),
    CONSTRAINT ck_security_issues_condition_revision CHECK (condition_revision >= 1),
    CONSTRAINT ck_security_issues_revision CHECK (revision >= 0)
);

COMMENT ON TABLE security_issues IS '신규 보안 이슈(조사 기준). 취약점 DB 자체 운영은 범위 밖';
COMMENT ON COLUMN security_issues.condition_revision IS '현재 조건 세트 revision. 조건 변경 시 증가하고 이전 조건은 보존';

CREATE UNIQUE INDEX uq_security_issues_external_id ON security_issues (lower(external_id)) WHERE external_id IS NOT NULL;
CREATE INDEX ix_security_issues_state ON security_issues (state);

-- 조건은 revision 단위 불변 기록. 검색 스냅샷이 어떤 조건으로 실행됐는지 재현한다.
CREATE TABLE issue_conditions (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    issue_id           uuid NOT NULL REFERENCES security_issues (id),
    condition_revision integer NOT NULL,
    product_id         uuid NOT NULL REFERENCES software_products (id),
    version_scheme     text NOT NULL,
    lower_bound        text,
    lower_inclusive    boolean NOT NULL DEFAULT true,
    upper_bound        text,
    upper_inclusive    boolean NOT NULL DEFAULT false,
    os_family          text,
    env                text,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid REFERENCES users (id),
    CONSTRAINT ck_issue_conditions_revision CHECK (condition_revision >= 1),
    CONSTRAINT ck_issue_conditions_version_scheme CHECK (version_scheme IN (
        'RPM', 'DPKG', 'DOTTED_NUMERIC', 'JAVA', 'SEMVER', 'WINDOWS_BUILD', 'AIX_LPP', 'SOLARIS_PKG', 'HPUX_SW', 'OPAQUE')),
    CONSTRAINT ck_issue_conditions_bounds CHECK (
        (lower_bound IS NULL OR char_length(lower_bound) BETWEEN 1 AND 200)
        AND (upper_bound IS NULL OR char_length(upper_bound) BETWEEN 1 AND 200)),
    CONSTRAINT ck_issue_conditions_os_family CHECK (os_family IS NULL OR os_family IN ('LINUX', 'UNIX', 'WINDOWS')),
    CONSTRAINT ck_issue_conditions_env CHECK (env IS NULL OR env IN ('DEV', 'TEST', 'PROD'))
);

COMMENT ON TABLE issue_conditions IS '이슈 영향 조건(제품·비교 체계·버전 구간). revision 단위 불변';

CREATE INDEX ix_issue_conditions_issue ON issue_conditions (issue_id, condition_revision);

CREATE TRIGGER tr_issue_conditions_append_only BEFORE UPDATE OR DELETE ON issue_conditions
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_issue_conditions_no_truncate BEFORE TRUNCATE ON issue_conditions
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 2. 후보 검색 스냅샷 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE issue_search_runs (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    issue_id           uuid NOT NULL REFERENCES security_issues (id),
    condition_revision integer NOT NULL,
    source_mode        text NOT NULL DEFAULT 'BOTH',
    query_at           timestamptz NOT NULL DEFAULT now(),
    requested_by       uuid NOT NULL REFERENCES users (id),
    request_key        text NOT NULL,
    candidate_count    integer NOT NULL DEFAULT 0,
    needs_review_count integer NOT NULL DEFAULT 0,
    CONSTRAINT uq_issue_search_runs_request_key UNIQUE (request_key),
    CONSTRAINT ck_issue_search_runs_source_mode CHECK (source_mode IN ('BOTH', 'AUTO', 'EFFECTIVE')),
    CONSTRAINT ck_issue_search_runs_counts CHECK (candidate_count >= 0 AND needs_review_count >= 0),
    CONSTRAINT ck_issue_search_runs_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128)
);

COMMENT ON TABLE issue_search_runs IS '이슈 조건 검색 스냅샷. 기본 BOTH(자동/관리 중 하나라도 일치하면 후보)';

CREATE INDEX ix_issue_search_runs_issue ON issue_search_runs (issue_id, query_at DESC);

CREATE TRIGGER tr_issue_search_runs_append_only BEFORE UPDATE OR DELETE ON issue_search_runs
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_issue_search_runs_no_truncate BEFORE TRUNCATE ON issue_search_runs
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

CREATE TABLE issue_candidates (
    id                   uuid PRIMARY KEY DEFAULT uuidv7(),
    search_run_id        uuid NOT NULL REFERENCES issue_search_runs (id),
    asset_id             uuid NOT NULL REFERENCES assets (id),
    installation_id      uuid,
    match_state          text NOT NULL,
    reasons              text[] NOT NULL,
    basis_observation_id uuid REFERENCES observations (id),
    basis_override_id    uuid REFERENCES installation_overrides (id),
    auto_value           text,
    effective_value      text,
    CONSTRAINT fk_issue_candidates_installation FOREIGN KEY (installation_id, asset_id)
        REFERENCES installations (id, asset_id),
    CONSTRAINT ck_issue_candidates_match_state CHECK (match_state IN ('CANDIDATE', 'NEEDS_REVIEW')),
    CONSTRAINT ck_issue_candidates_reasons CHECK (
        cardinality(reasons) BETWEEN 1 AND 7
        AND reasons <@ ARRAY['AUTO_MATCH', 'EFFECTIVE_MATCH', 'SOURCE_CONFLICT', 'NOT_COMPARABLE',
                             'BACKPORT_CHECK', 'STALE', 'UNVERIFIABLE']::text[]),
    CONSTRAINT ck_issue_candidates_values_len CHECK (
        (auto_value IS NULL OR char_length(auto_value) <= 200)
        AND (effective_value IS NULL OR char_length(effective_value) <= 200))
);

COMMENT ON TABLE issue_candidates IS '검색 스냅샷의 후보·확인 필요 항목. 한 대상이 두 목록에 모두 있을 수 있다';
COMMENT ON COLUMN issue_candidates.reasons IS '후보/확인 필요 사유 코드 목록(D-012)';

-- 같은 스냅샷에서 같은 대상·같은 목록은 한 번만
CREATE UNIQUE INDEX uq_issue_candidates_target ON issue_candidates (search_run_id, asset_id, installation_id, match_state) NULLS NOT DISTINCT;
CREATE INDEX ix_issue_candidates_installation ON issue_candidates (installation_id);

CREATE TRIGGER tr_issue_candidates_append_only BEFORE UPDATE OR DELETE ON issue_candidates
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_issue_candidates_no_truncate BEFORE TRUNCATE ON issue_candidates
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 3. 영향 판단·조치 (판단과 조치는 독립, FR-027)
-- ---------------------------------------------------------------------
CREATE TABLE assessments (
    id                    uuid PRIMARY KEY DEFAULT uuidv7(),
    issue_id              uuid NOT NULL REFERENCES security_issues (id),
    asset_id              uuid NOT NULL REFERENCES assets (id),
    installation_id       uuid,
    basis_search_run_id   uuid REFERENCES issue_search_runs (id),
    impact_state          text NOT NULL DEFAULT 'NEEDS_REVIEW',
    action_state          text NOT NULL DEFAULT 'NOT_STARTED',
    reason                text,
    evidence              jsonb,
    verification_evidence jsonb,
    owner_name            text,
    due_at                timestamptz,
    revision              bigint NOT NULL DEFAULT 0,
    created_at            timestamptz NOT NULL DEFAULT now(),
    created_by            uuid NOT NULL REFERENCES users (id),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    updated_by            uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_assessments_target UNIQUE NULLS NOT DISTINCT (issue_id, asset_id, installation_id),
    -- 설치를 지정하면 같은 자산의 설치여야 한다
    CONSTRAINT fk_assessments_installation FOREIGN KEY (installation_id, asset_id)
        REFERENCES installations (id, asset_id),
    CONSTRAINT ck_assessments_impact_state CHECK (impact_state IN ('NEEDS_REVIEW', 'POTENTIALLY_AFFECTED', 'AFFECTED', 'NOT_AFFECTED')),
    CONSTRAINT ck_assessments_action_state CHECK (action_state IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'RISK_ACCEPTED')),
    CONSTRAINT ck_assessments_owner_name CHECK (
        owner_name IS NULL
        OR (char_length(owner_name) BETWEEN 1 AND 100 AND owner_name = btrim(owner_name) AND owner_name !~ '[[:cntrl:]]')),
    CONSTRAINT ck_assessments_reason_len CHECK (reason IS NULL OR char_length(reason) BETWEEN 1 AND 4000),
    -- 근거 없는 판단 확정 금지: 확인 필요 외의 판단은 근거가 있어야 한다(UI-10-F03, BL-07)
    CONSTRAINT ck_assessments_impact_reason CHECK (impact_state = 'NEEDS_REVIEW' OR reason IS NOT NULL),
    -- 조치 완료는 재검증 증거가 있어야 한다(T-16). 자동 완료 금지
    CONSTRAINT ck_assessments_completed_evidence CHECK (action_state <> 'COMPLETED' OR verification_evidence IS NOT NULL),
    CONSTRAINT ck_assessments_evidence_size CHECK (
        (evidence IS NULL OR pg_column_size(evidence) <= 16384)
        AND (verification_evidence IS NULL OR pg_column_size(verification_evidence) <= 16384)),
    CONSTRAINT ck_assessments_revision CHECK (revision >= 0)
);

COMMENT ON TABLE assessments IS '이슈별 대상 영향 판단·조치 현재 상태. 변경 이력은 assessment_events';
COMMENT ON COLUMN assessments.impact_state IS 'AFFECTED는 관리자 근거 필수(D-012). 자동 취약 확정 금지';

CREATE INDEX ix_assessments_issue_state ON assessments (issue_id, impact_state, action_state);
CREATE INDEX ix_assessments_asset ON assessments (asset_id);

CREATE TABLE assessment_events (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    assessment_id     uuid NOT NULL REFERENCES assessments (id),
    from_impact_state text,
    to_impact_state   text NOT NULL,
    from_action_state text,
    to_action_state   text NOT NULL,
    reason            text NOT NULL,
    evidence          jsonb,
    actor             uuid NOT NULL REFERENCES users (id),
    request_key       text NOT NULL,
    occurred_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_assessment_events_request_key UNIQUE (request_key),
    CONSTRAINT ck_assessment_events_states CHECK (
        (from_impact_state IS NULL OR from_impact_state IN ('NEEDS_REVIEW', 'POTENTIALLY_AFFECTED', 'AFFECTED', 'NOT_AFFECTED'))
        AND to_impact_state IN ('NEEDS_REVIEW', 'POTENTIALLY_AFFECTED', 'AFFECTED', 'NOT_AFFECTED')
        AND (from_action_state IS NULL OR from_action_state IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'RISK_ACCEPTED'))
        AND to_action_state IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'RISK_ACCEPTED')),
    CONSTRAINT ck_assessment_events_reason_len CHECK (char_length(reason) BETWEEN 1 AND 4000),
    CONSTRAINT ck_assessment_events_evidence_size CHECK (evidence IS NULL OR pg_column_size(evidence) <= 16384),
    CONSTRAINT ck_assessment_events_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128)
);

COMMENT ON TABLE assessment_events IS '판단·조치·재검증 이력. append-only';

CREATE INDEX ix_assessment_events_assessment ON assessment_events (assessment_id, occurred_at DESC);

CREATE TRIGGER tr_assessment_events_append_only BEFORE UPDATE OR DELETE ON assessment_events
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();
CREATE TRIGGER tr_assessment_events_no_truncate BEFORE TRUNCATE ON assessment_events
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 4. 엑셀 업로드 batch
-- ---------------------------------------------------------------------
-- 업로드 파일 자체는 DB에 저장하지 않는다. 검증된 행 payload와 오류만 보관하고 만료 후 확정 불가.
CREATE TABLE import_batches (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    template_type     text NOT NULL,
    template_version  text NOT NULL,
    owner_user_id     uuid NOT NULL REFERENCES users (id),
    status            text NOT NULL DEFAULT 'UPLOADED',
    original_filename text NOT NULL,
    file_sha256       text NOT NULL,
    file_size_bytes   bigint NOT NULL,
    row_count         integer NOT NULL DEFAULT 0,
    error_count       integer NOT NULL DEFAULT 0,
    warning_count     integer NOT NULL DEFAULT 0,
    commit_request_key text,
    expires_at        timestamptz NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now(),
    validated_at      timestamptz,
    committed_at      timestamptz,
    revision          bigint NOT NULL DEFAULT 0,
    CONSTRAINT uq_import_batches_commit_request_key UNIQUE (commit_request_key),
    CONSTRAINT ck_import_batches_template_type CHECK (template_type IN (
        'ASSET', 'OS_OVERRIDE', 'SOFTWARE', 'RULE', 'PRODUCT', 'ISSUE', 'ASSESSMENT')),
    CONSTRAINT ck_import_batches_template_version CHECK (template_version ~ '^[0-9]{1,3}(\.[0-9]{1,3}){0,2}$'),
    CONSTRAINT ck_import_batches_status CHECK (status IN (
        'UPLOADED', 'VALIDATED', 'VALIDATION_FAILED', 'COMMITTED', 'EXPIRED', 'CANCELLED', 'FAILED')),
    -- 표시용 원본 파일명(경로 제거). 서버 저장 파일명으로 사용하지 않는다(경로 조작 방지)
    CONSTRAINT ck_import_batches_filename CHECK (
        char_length(original_filename) BETWEEN 1 AND 255 AND original_filename !~ '[/\\[:cntrl:]]'),
    CONSTRAINT ck_import_batches_sha256 CHECK (file_sha256 ~ '^[0-9a-f]{64}$'),
    -- 개발 기본값 10 MiB, 5000행(설계서 v1.4 §5). 상한 변경은 설정과 새 migration으로 함께 검토
    CONSTRAINT ck_import_batches_file_size CHECK (file_size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT ck_import_batches_counts CHECK (
        row_count BETWEEN 0 AND 5000 AND error_count BETWEEN 0 AND row_count AND warning_count BETWEEN 0 AND row_count),
    CONSTRAINT ck_import_batches_validated CHECK (status IN ('UPLOADED', 'CANCELLED', 'FAILED', 'EXPIRED') OR validated_at IS NOT NULL),
    -- 오류가 있는 batch는 확정할 수 없다(REV-07)
    CONSTRAINT ck_import_batches_committed CHECK (
        (status = 'COMMITTED') = (committed_at IS NOT NULL)
        AND (status <> 'COMMITTED' OR (error_count = 0 AND commit_request_key IS NOT NULL))),
    CONSTRAINT ck_import_batches_commit_key_len CHECK (commit_request_key IS NULL OR char_length(commit_request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_import_batches_revision CHECK (revision >= 0)
);

COMMENT ON TABLE import_batches IS '엑셀 업로드 검증·확정 단위. 파일 원본은 저장하지 않음, 만료 후 확정 불가';

CREATE INDEX ix_import_batches_owner ON import_batches (owner_user_id, created_at DESC);
CREATE INDEX ix_import_batches_expires ON import_batches (expires_at) WHERE status IN ('UPLOADED', 'VALIDATED');

CREATE TABLE import_rows (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    batch_id          uuid NOT NULL REFERENCES import_batches (id),
    row_no            integer NOT NULL,
    operation         text NOT NULL,
    status            text NOT NULL,
    target_id         uuid,
    expected_revision bigint,
    validated_payload jsonb,
    errors            jsonb,
    CONSTRAINT uq_import_rows_batch_row UNIQUE (batch_id, row_no),
    CONSTRAINT ck_import_rows_row_no CHECK (row_no BETWEEN 1 AND 100000),
    CONSTRAINT ck_import_rows_operation CHECK (operation IN ('CREATE', 'UPDATE', 'DEACTIVATE', 'OVERRIDE', 'CREATE_MANUAL')),
    CONSTRAINT ck_import_rows_status CHECK (status IN ('VALID', 'WARNING', 'ERROR', 'CONFLICT')),
    -- 신규는 ID 공란, 기존 대상 변경은 ID와 기대 revision 필수(설계서 v1.4 §5)
    CONSTRAINT ck_import_rows_target CHECK (
        (operation IN ('CREATE', 'CREATE_MANUAL') AND target_id IS NULL)
        OR (operation NOT IN ('CREATE', 'CREATE_MANUAL') AND target_id IS NOT NULL AND expected_revision IS NOT NULL)
        OR status IN ('ERROR', 'CONFLICT')),
    CONSTRAINT ck_import_rows_payload CHECK (
        (validated_payload IS NULL OR pg_column_size(validated_payload) <= 32768)
        AND (errors IS NULL OR pg_column_size(errors) <= 8192)),
    CONSTRAINT ck_import_rows_error_detail CHECK (status NOT IN ('ERROR', 'CONFLICT', 'WARNING') OR errors IS NOT NULL)
);

COMMENT ON TABLE import_rows IS '엑셀 행별 검증 결과. 오류행 다운로드 근거';

-- ---------------------------------------------------------------------
-- 5. 저장된 검색 조건
-- ---------------------------------------------------------------------
CREATE TABLE saved_filters (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    owner_user_id uuid NOT NULL REFERENCES users (id),
    screen_code   text NOT NULL,
    name          text NOT NULL,
    filter_json   jsonb NOT NULL,
    revision      bigint NOT NULL DEFAULT 0,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_saved_filters_screen_code CHECK (screen_code ~ '^UI-[0-9]{2}$'),
    CONSTRAINT ck_saved_filters_name_len CHECK (char_length(name) BETWEEN 1 AND 100),
    -- 필터는 허용 필드 조건값만 저장한다. SQL 조각 저장 금지(CLAUDE.md §8.1)
    CONSTRAINT ck_saved_filters_json CHECK (jsonb_typeof(filter_json) = 'object' AND pg_column_size(filter_json) <= 8192),
    CONSTRAINT ck_saved_filters_revision CHECK (revision >= 0)
);

COMMENT ON TABLE saved_filters IS '사용자별 저장 검색 조건(민감정보·SQL 조각 저장 금지)';

CREATE UNIQUE INDEX uq_saved_filters_owner_screen_name ON saved_filters (owner_user_id, screen_code, lower(name));
