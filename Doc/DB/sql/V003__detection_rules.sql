-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V003__detection_rules.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V003 탐지 규칙·규칙 버전·규칙 묶음(ruleset)
-- 관련: DEV-01 WP-01-01, FR-022~025, 기획안 v0.4 §9, D-012
-- 원칙: 웹 규칙은 데이터다. 수집기 고정 엔진이 허용 프로브만 해석한다(BL-06).
--       규칙 수정은 새 버전 생성이며, 확정된 버전 본문은 변경할 수 없다.
-- =====================================================================

CREATE TABLE detection_rules (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    product_id  uuid NOT NULL REFERENCES software_products (id),
    os_family   text NOT NULL,
    name        text NOT NULL,
    description text,
    revision    bigint NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid REFERENCES users (id),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid REFERENCES users (id),
    CONSTRAINT ck_detection_rules_os_family CHECK (os_family IN ('LINUX', 'UNIX', 'WINDOWS')),
    CONSTRAINT ck_detection_rules_name_len CHECK (char_length(name) BETWEEN 1 AND 150),
    CONSTRAINT ck_detection_rules_description_len CHECK (description IS NULL OR char_length(description) <= 1000),
    CONSTRAINT ck_detection_rules_revision CHECK (revision >= 0)
);

COMMENT ON TABLE detection_rules IS '탐지 규칙 헤더(제품·OS군 단위)';

CREATE UNIQUE INDEX uq_detection_rules_product_os_name ON detection_rules (product_id, os_family, lower(name));

CREATE TABLE detection_rule_versions (
    id             uuid PRIMARY KEY DEFAULT uuidv7(),
    rule_id        uuid NOT NULL REFERENCES detection_rules (id),
    version_no     integer NOT NULL,
    schema_version integer NOT NULL,
    rule_body      jsonb NOT NULL,
    limits_profile text NOT NULL,
    state          text NOT NULL DEFAULT 'DRAFT',
    author         uuid NOT NULL REFERENCES users (id),
    validated_at   timestamptz,
    tested_at      timestamptz,
    tested_run_id  uuid,
    activated_at   timestamptz,
    activated_by   uuid REFERENCES users (id),
    disabled_at    timestamptz,
    disabled_by    uuid REFERENCES users (id),
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_detection_rule_versions_no UNIQUE (rule_id, version_no),
    CONSTRAINT ck_detection_rule_versions_no CHECK (version_no >= 1),
    CONSTRAINT ck_detection_rule_versions_schema CHECK (schema_version >= 1),
    -- 규칙 본문 크기 상한. 구조·안전성 검증은 웹 서비스와 수집기 엔진이 각각 수행(FR-023)
    CONSTRAINT ck_detection_rule_versions_body CHECK (jsonb_typeof(rule_body) = 'object' AND pg_column_size(rule_body) <= 65536),
    CONSTRAINT ck_detection_rule_versions_limits CHECK (limits_profile ~ '^[A-Z][A-Z0-9_]{0,31}$'),
    CONSTRAINT ck_detection_rule_versions_state CHECK (state IN ('DRAFT', 'VALIDATED', 'TESTED', 'ACTIVE', 'DISABLED', 'RETIRED')),
    -- 단계 전이 근거: 검증 → 시험 → 활성. 미시험 규칙 활성화 금지(T-13)
    -- 초안을 검증 없이 폐기(RETIRED)하는 경우는 허용
    CONSTRAINT ck_detection_rule_versions_validated CHECK (
        state = 'DRAFT' OR validated_at IS NOT NULL OR (state = 'RETIRED' AND activated_at IS NULL)),
    CONSTRAINT ck_detection_rule_versions_tested CHECK (
        state IN ('DRAFT', 'VALIDATED') OR (tested_at IS NOT NULL AND tested_run_id IS NOT NULL)
        OR (state = 'RETIRED' AND activated_at IS NULL)),
    CONSTRAINT ck_detection_rule_versions_activated CHECK (
        state <> 'ACTIVE' OR (activated_at IS NOT NULL AND activated_by IS NOT NULL)),
    CONSTRAINT ck_detection_rule_versions_disabled CHECK (
        state <> 'DISABLED' OR (disabled_at IS NOT NULL AND disabled_by IS NOT NULL))
);

COMMENT ON TABLE detection_rule_versions IS '규칙 버전. 본문 불변, 상태 DRAFT→VALIDATED→TESTED→ACTIVE→DISABLED/RETIRED';
COMMENT ON COLUMN detection_rule_versions.rule_body IS '구조화 규칙(JSONB). 카탈로그 프로브 ID·허용 경로 프로필·안전 패턴만 포함';
COMMENT ON COLUMN detection_rule_versions.tested_run_id IS '지정 개발 서버 시험 실행(scan_runs.id). FK는 V004에서 추가';

-- 규칙당 활성 버전은 하나. 롤백은 이전 버전을 다시 활성화하는 방식
CREATE UNIQUE INDEX uq_detection_rule_versions_active ON detection_rule_versions (rule_id) WHERE state = 'ACTIVE';
CREATE INDEX ix_detection_rule_versions_state ON detection_rule_versions (state);

-- 확정된 버전의 본문·식별 필드는 변경할 수 없다. 상태 전이 관련 컬럼만 갱신 허용.
-- DRAFT 상태에서는 본문 수정을 허용한다(검증 전 초안).
CREATE FUNCTION tg_detection_rule_versions_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'P27_RULE_VERSION_IMMUTABLE: rule versions cannot be deleted'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF NEW.id <> OLD.id OR NEW.rule_id <> OLD.rule_id OR NEW.version_no <> OLD.version_no
       OR NEW.author <> OLD.author OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'P27_RULE_VERSION_IMMUTABLE: identity columns cannot change'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF OLD.state <> 'DRAFT'
       AND (NEW.rule_body IS DISTINCT FROM OLD.rule_body
            OR NEW.schema_version <> OLD.schema_version
            OR NEW.limits_profile <> OLD.limits_profile) THEN
        RAISE EXCEPTION 'P27_RULE_VERSION_IMMUTABLE: body of a validated version cannot change; create a new version'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    -- 허용 전이만 통과. DRAFT로 되돌려 본문을 고친 뒤 재활성화하는 우회를 막는다.
    -- 롤백은 DISABLED 버전을 다시 ACTIVE로 바꾸는 방식(FR-025)
    IF NEW.state <> OLD.state AND NOT (
           (OLD.state = 'DRAFT'     AND NEW.state IN ('VALIDATED', 'RETIRED'))
        OR (OLD.state = 'VALIDATED' AND NEW.state IN ('TESTED', 'RETIRED'))
        OR (OLD.state = 'TESTED'    AND NEW.state IN ('ACTIVE', 'RETIRED'))
        OR (OLD.state = 'ACTIVE'    AND NEW.state = 'DISABLED')
        OR (OLD.state = 'DISABLED'  AND NEW.state IN ('ACTIVE', 'RETIRED'))) THEN
        RAISE EXCEPTION 'P27_RULE_VERSION_STATE: invalid transition % -> %', OLD.state, NEW.state
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tr_detection_rule_versions_guard
    BEFORE UPDATE OR DELETE ON detection_rule_versions
    FOR EACH ROW EXECUTE FUNCTION tg_detection_rule_versions_guard();

-- 규칙 묶음: 수집 작업이 참조하는 고정 규칙 버전 집합. DRAFT 이후 구성원 변경 금지.
CREATE TABLE rule_sets (
    id           uuid PRIMARY KEY DEFAULT uuidv7(),
    name         text NOT NULL,
    state        text NOT NULL DEFAULT 'DRAFT',
    created_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid REFERENCES users (id),
    activated_at timestamptz,
    activated_by uuid REFERENCES users (id),
    retired_at   timestamptz,
    CONSTRAINT ck_rule_sets_name_len CHECK (char_length(name) BETWEEN 1 AND 150),
    CONSTRAINT ck_rule_sets_state CHECK (state IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    CONSTRAINT ck_rule_sets_activated CHECK (state = 'DRAFT' OR activated_at IS NOT NULL),
    CONSTRAINT ck_rule_sets_retired CHECK (state <> 'RETIRED' OR retired_at IS NOT NULL)
);

COMMENT ON TABLE rule_sets IS '불변 규칙 묶음. 작업은 생성 시점의 ruleset을 고정 참조';

CREATE TABLE rule_set_members (
    rule_set_id     uuid NOT NULL REFERENCES rule_sets (id),
    rule_version_id uuid NOT NULL REFERENCES detection_rule_versions (id),
    CONSTRAINT pk_rule_set_members PRIMARY KEY (rule_set_id, rule_version_id)
);

COMMENT ON TABLE rule_set_members IS '규칙 묶음 구성 버전. 묶음이 DRAFT일 때만 추가·삭제 가능';

CREATE INDEX ix_rule_set_members_version ON rule_set_members (rule_version_id);

CREATE FUNCTION tg_rule_set_members_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    v_set_id uuid;
    v_state  text;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        RAISE EXCEPTION 'P27_RULE_SET_IMMUTABLE: members cannot be updated'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    v_set_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.rule_set_id ELSE NEW.rule_set_id END;
    SELECT state INTO v_state FROM rule_sets WHERE id = v_set_id FOR SHARE;
    IF v_state IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'P27_RULE_SET_IMMUTABLE: members of a non-draft rule set cannot change'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

CREATE TRIGGER tr_rule_set_members_guard
    BEFORE INSERT OR UPDATE OR DELETE ON rule_set_members
    FOR EACH ROW EXECUTE FUNCTION tg_rule_set_members_guard();

-- 묶음 이름 등은 변경 가능하나 ACTIVE/RETIRED에서 DRAFT로 되돌릴 수 없다
CREATE FUNCTION tg_rule_sets_guard() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'P27_RULE_SET_IMMUTABLE: rule sets cannot be deleted'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF OLD.state <> 'DRAFT' AND NEW.state = 'DRAFT' THEN
        RAISE EXCEPTION 'P27_RULE_SET_STATE: cannot return to DRAFT'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    IF OLD.state = 'RETIRED' AND NEW.state <> 'RETIRED' THEN
        RAISE EXCEPTION 'P27_RULE_SET_STATE: retired rule set cannot be reactivated'
            USING ERRCODE = 'object_not_in_prerequisite_state';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tr_rule_sets_guard
    BEFORE UPDATE OR DELETE ON rule_sets
    FOR EACH ROW EXECUTE FUNCTION tg_rule_sets_guard();
