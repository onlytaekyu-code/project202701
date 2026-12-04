-- =====================================================================
-- V011 회사·팀·시스템: company, organization_team, system_master, organization_history
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-03-01, SCR-07, §2.2·§6.1(company, organization_team, system_master), TC-07, D-063
-- 내용:
--   1. company·organization_team·system_master: 회사 > 팀 > 시스템 3단(D-063-2). 이름은 부모 범위 안에서 정규화 값으로 고유하다
--      (NFKC·소문자·공백 정리, 서비스 ProductNames와 같은 규칙).
--   2. 시스템 코드 SYS-000001: 시퀀스로 만든 불변 표시 코드. 웹 계정은 이 컬럼을 바꿀 수 없다(UPDATE 권한 없음).
--   3. 시스템 이관은 team_id만 바꾸며 ID·코드는 그대로다(D-063-2). 팀의 회사 이관은 없다(company_id UPDATE 권한 없음).
--   4. organization_history: 회사·팀·시스템 변경 이력(append-only). 하위 항목이 없을 때 관리자가 삭제할 수 있으므로(D-063-3)
--      대상 FK를 두지 않고 삭제 전 값도 이력에 남긴다.
-- 호환: PostgreSQL 13 이상(D-054). 기본 키 기본값은 V001의 gen_uuid_v7()을 쓴다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 회사
-- ---------------------------------------------------------------------
CREATE TABLE company (
    id          uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    name        text NOT NULL,
    name_norm   text NOT NULL,
    status      text NOT NULL DEFAULT 'ACTIVE',
    note        text,
    row_version integer NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid NOT NULL REFERENCES users (id),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_company_name UNIQUE (name_norm),
    CONSTRAINT ck_company_name CHECK (char_length(name) BETWEEN 1 AND 100 AND char_length(name_norm) BETWEEN 1 AND 100),
    CONSTRAINT ck_company_note CHECK (note IS NULL OR char_length(note) <= 1000),
    CONSTRAINT ck_company_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_company_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE company IS '점검 대상 회사(SCR-07). 이름은 정규화 값으로 고유(D-063)';
COMMENT ON COLUMN company.name_norm IS '정규화한 이름(NFKC·소문자·공백 정리)';
COMMENT ON COLUMN company.status IS 'ACTIVE 사용, INACTIVE 미사용(새 팀 등록 불가)';

-- ---------------------------------------------------------------------
-- 2. 팀
-- ---------------------------------------------------------------------
CREATE TABLE organization_team (
    id          uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    company_id  uuid NOT NULL REFERENCES company (id),
    name        text NOT NULL,
    name_norm   text NOT NULL,
    status      text NOT NULL DEFAULT 'ACTIVE',
    note        text,
    row_version integer NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid NOT NULL REFERENCES users (id),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_organization_team_name UNIQUE (company_id, name_norm),
    CONSTRAINT ck_organization_team_name CHECK (
        char_length(name) BETWEEN 1 AND 100 AND char_length(name_norm) BETWEEN 1 AND 100),
    CONSTRAINT ck_organization_team_note CHECK (note IS NULL OR char_length(note) <= 1000),
    CONSTRAINT ck_organization_team_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_organization_team_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE organization_team IS '회사 소속 팀(SCR-07). 회사 안에서 이름 고유. 팀의 회사 이관은 없다(D-063-2)';
COMMENT ON COLUMN organization_team.status IS 'ACTIVE 사용, INACTIVE 미사용(새 시스템 등록·이관 대상 불가)';

-- ---------------------------------------------------------------------
-- 3. 시스템
-- ---------------------------------------------------------------------
CREATE SEQUENCE system_code_seq AS integer MINVALUE 1 MAXVALUE 999999 NO CYCLE;

CREATE TABLE system_master (
    id          uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    team_id     uuid NOT NULL REFERENCES organization_team (id),
    system_code text NOT NULL DEFAULT ('SYS-' || lpad(nextval('system_code_seq')::text, 6, '0')),
    name        text NOT NULL,
    name_norm   text NOT NULL,
    environment text NOT NULL,
    status      text NOT NULL DEFAULT 'OPERATING',
    criticality text NOT NULL DEFAULT 'UNDECIDED',
    manager     text,
    note        text,
    status_reason text,
    row_version integer NOT NULL DEFAULT 0,
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid NOT NULL REFERENCES users (id),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_system_master_code UNIQUE (system_code),
    CONSTRAINT uq_system_master_name UNIQUE (team_id, name_norm),
    CONSTRAINT ck_system_master_code CHECK (system_code ~ '^SYS-[0-9]{6}$'),
    CONSTRAINT ck_system_master_name CHECK (
        char_length(name) BETWEEN 1 AND 100 AND char_length(name_norm) BETWEEN 1 AND 100),
    CONSTRAINT ck_system_master_environment CHECK (environment IN ('PROD', 'DEV', 'TEST', 'DR')),
    CONSTRAINT ck_system_master_status CHECK (status IN ('OPERATING', 'SUSPENDED', 'RETIRED')),
    CONSTRAINT ck_system_master_criticality CHECK (criticality IN ('HIGH', 'MEDIUM', 'LOW', 'UNDECIDED')),
    CONSTRAINT ck_system_master_text CHECK (
        coalesce(char_length(manager), 0) <= 100 AND coalesce(char_length(note), 0) <= 1000
        AND coalesce(char_length(status_reason), 0) <= 1000),
    CONSTRAINT ck_system_master_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE system_master IS '점검 대상 시스템(SCR-07). 이관(팀 변경)·이름 변경에도 ID·코드 불변(TC-07, D-063-2)';
COMMENT ON COLUMN system_master.system_code IS '표시 코드 SYS-000001(시퀀스, 불변)';
COMMENT ON COLUMN system_master.environment IS 'PROD 운영, DEV 개발, TEST 검증, DR';
COMMENT ON COLUMN system_master.status IS 'OPERATING 운영, SUSPENDED 중지, RETIRED 폐기(신규 점검 기본 제외, 과거 결과 조회 가능)';
COMMENT ON COLUMN system_master.criticality IS 'HIGH 상, MEDIUM 중, LOW 하, UNDECIDED 미정';
COMMENT ON COLUMN system_master.status_reason IS '마지막 중지·폐기 사유(이력에도 남음)';

CREATE INDEX ix_system_master_team ON system_master (team_id);
CREATE INDEX ix_system_master_status ON system_master (status);

-- ---------------------------------------------------------------------
-- 4. 조직 변경 이력(append-only)
-- ---------------------------------------------------------------------
CREATE TABLE organization_history (
    id           uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    object_type  text NOT NULL,
    object_id    uuid NOT NULL,
    change_type  text NOT NULL,
    before_value jsonb,
    after_value  jsonb,
    reason       text,
    changed_by   uuid NOT NULL REFERENCES users (id),
    changed_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_organization_history_object CHECK (object_type IN ('COMPANY', 'TEAM', 'SYSTEM')),
    CONSTRAINT ck_organization_history_type CHECK (change_type IN ('CREATE', 'UPDATE', 'MOVE', 'STATUS', 'DELETE')),
    CONSTRAINT ck_organization_history_values CHECK (before_value IS NOT NULL OR after_value IS NOT NULL),
    CONSTRAINT ck_organization_history_reason CHECK (reason IS NULL OR char_length(reason) <= 1000),
    CONSTRAINT ck_organization_history_size CHECK (
        coalesce(pg_column_size(before_value), 0) <= 16384 AND coalesce(pg_column_size(after_value), 0) <= 16384)
);

COMMENT ON TABLE organization_history IS '회사·팀·시스템 변경 이력(append-only). 대상 삭제 후에도 남도록 FK를 두지 않는다(D-063-3)';
COMMENT ON COLUMN organization_history.change_type IS 'CREATE, UPDATE(이름·속성), MOVE(시스템 이관), STATUS, DELETE';

CREATE INDEX ix_organization_history_object ON organization_history (object_type, object_id, changed_at);

CREATE TRIGGER tr_organization_history_append_only
    BEFORE UPDATE OR DELETE ON organization_history
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_organization_history_no_truncate
    BEFORE TRUNCATE ON organization_history
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 5. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT SELECT, DELETE ON company TO p27_web;
GRANT INSERT (name, name_norm, note, created_by, updated_by) ON company TO p27_web;
GRANT UPDATE (name, name_norm, note, status, row_version, updated_at, updated_by) ON company TO p27_web;

GRANT SELECT, DELETE ON organization_team TO p27_web;
GRANT INSERT (company_id, name, name_norm, note, created_by, updated_by) ON organization_team TO p27_web;
GRANT UPDATE (name, name_norm, note, status, row_version, updated_at, updated_by) ON organization_team TO p27_web;

GRANT USAGE ON SEQUENCE system_code_seq TO p27_web;
GRANT SELECT, DELETE ON system_master TO p27_web;
GRANT INSERT (team_id, name, name_norm, environment, criticality, manager, note, created_by, updated_by)
    ON system_master TO p27_web;
GRANT UPDATE (team_id, name, name_norm, environment, status, criticality, manager, note, status_reason, row_version,
              updated_at, updated_by)
    ON system_master TO p27_web;

GRANT SELECT ON organization_history TO p27_web;
GRANT INSERT (object_type, object_id, change_type, before_value, after_value, reason, changed_by)
    ON organization_history TO p27_web;
