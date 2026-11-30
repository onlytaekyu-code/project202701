-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V001__base_users_roles_audit.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V001 공통 기반: 공통 트리거 함수, 사용자·역할, 업무 설정, 감사 로그
-- 관련: DEV-01 WP-01-01, 기획안 v0.4 §7, D-011(uuidv7, text+CHECK), D-012(코드 값)
-- 스키마: Flyway spring.flyway.schemas=app 이므로 객체는 app 스키마에 생성된다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 공통 트리거 함수
-- ---------------------------------------------------------------------

-- append-only 테이블의 UPDATE/DELETE/TRUNCATE를 거부한다.
-- 원본 관측·이력·감사 기록은 어떤 계정으로도 수정·삭제할 수 없다(BL, CLAUDE.md §4-5).
CREATE FUNCTION tg_reject_modification() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'P27_APPEND_ONLY: % on %.% is not allowed', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'object_not_in_prerequisite_state';
END;
$$;

COMMENT ON FUNCTION tg_reject_modification() IS 'append-only 테이블 보호: UPDATE/DELETE/TRUNCATE 거부';

-- ---------------------------------------------------------------------
-- 2. 사용자·역할
-- ---------------------------------------------------------------------

-- 역할 코드표. 프로토타입 권한 설계(설계서 v1.4 §1): VIEWER/OPERATOR/ADMIN/AUDITOR
CREATE TABLE roles (
    code        text PRIMARY KEY,
    name        text NOT NULL,
    description text NOT NULL,
    CONSTRAINT ck_roles_code CHECK (code IN ('VIEWER', 'OPERATOR', 'ADMIN', 'AUDITOR')),
    CONSTRAINT ck_roles_name_len CHECK (char_length(name) BETWEEN 1 AND 50),
    CONSTRAINT ck_roles_description_len CHECK (char_length(description) BETWEEN 1 AND 200)
);

COMMENT ON TABLE roles IS '역할 코드표 (D-011 초기 데이터 대상)';

INSERT INTO roles (code, name, description) VALUES
    ('VIEWER',   '조회자',   '조회 및 허용된 내보내기'),
    ('OPERATOR', '작업자',   '자산 관리, 수동 보정, 판단 기록, 수집 요청'),
    ('ADMIN',    '관리자',   '규칙 활성화, 일정, 기본 계정 및 업무 설정'),
    ('AUDITOR',  '감사자',   '감사 로그 조회');

-- 개발용 개별 계정. 비밀번호는 해시만 저장한다(평문 저장 금지, CLAUDE.md §9.1).
-- 해시 방식은 DEV-02 인증 구현 시 결정한다. 해시가 없는 계정은 활성화할 수 없다.
CREATE TABLE users (
    id                  uuid PRIMARY KEY DEFAULT uuidv7(),
    login_id            text NOT NULL,
    display_name        text NOT NULL,
    password_hash       text,
    enabled             boolean NOT NULL DEFAULT false,
    password_changed_at timestamptz,
    last_login_at       timestamptz,
    revision            bigint NOT NULL DEFAULT 0,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_login_id UNIQUE (login_id),
    -- 로그인 ID는 소문자로 정규화하여 저장한다(대소문자 중복 방지)
    CONSTRAINT ck_users_login_id_format CHECK (login_id ~ '^[a-z0-9][a-z0-9._-]{2,63}$'),
    CONSTRAINT ck_users_display_name_len CHECK (char_length(display_name) BETWEEN 1 AND 100),
    CONSTRAINT ck_users_password_hash_len CHECK (password_hash IS NULL OR char_length(password_hash) BETWEEN 20 AND 512),
    CONSTRAINT ck_users_enabled_requires_hash CHECK (NOT enabled OR password_hash IS NOT NULL),
    CONSTRAINT ck_users_revision CHECK (revision >= 0)
);

COMMENT ON TABLE users IS '개발용 사용자 계정. 운영 SSO/MFA는 유보(DEC-11)';
COMMENT ON COLUMN users.password_hash IS '비밀번호 해시. 평문·가역 암호화 저장 금지';

CREATE TABLE user_roles (
    user_id    uuid NOT NULL REFERENCES users (id),
    role_code  text NOT NULL REFERENCES roles (code),
    granted_at timestamptz NOT NULL DEFAULT now(),
    granted_by uuid REFERENCES users (id),
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role_code)
);

COMMENT ON TABLE user_roles IS '사용자-역할 매핑. 부여·회수 이력은 audit_logs에 기록한다';

CREATE INDEX ix_user_roles_role_code ON user_roles (role_code);

-- ---------------------------------------------------------------------
-- 3. 업무 설정
-- ---------------------------------------------------------------------

-- 민감정보 없는 업무 설정만 저장한다. 수집기 비밀·허용 경로·명령 카탈로그·네트워크 정책은
-- 수집기 로컬 정책이며 여기에 두지 않는다(설계서 v1.4 UI-20).
CREATE TABLE app_settings (
    setting_key text PRIMARY KEY,
    value_json  jsonb NOT NULL,
    description text NOT NULL,
    revision    bigint NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid REFERENCES users (id),
    CONSTRAINT ck_app_settings_key_format CHECK (setting_key ~ '^[a-z][a-z0-9]*(\.[a-z][a-z0-9-]*){1,4}$'),
    CONSTRAINT ck_app_settings_value_size CHECK (pg_column_size(value_json) <= 8192),
    CONSTRAINT ck_app_settings_description_len CHECK (char_length(description) BETWEEN 1 AND 200),
    CONSTRAINT ck_app_settings_revision CHECK (revision >= 0)
);

COMMENT ON TABLE app_settings IS '민감정보 없는 업무 설정(키-값). 비밀·수집기 정책 저장 금지';

-- ---------------------------------------------------------------------
-- 4. 감사 로그 (append-only)
-- ---------------------------------------------------------------------

-- 업무 변경과 같은 트랜잭션에서 기록한다(CLAUDE.md §8.2).
-- 비밀번호·토큰·원격 출력 원문은 detail에 넣지 않는다(T-14).
CREATE TABLE audit_logs (
    id             uuid PRIMARY KEY DEFAULT uuidv7(),
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    actor_user_id  uuid REFERENCES users (id),
    actor_label    text NOT NULL,
    action         text NOT NULL,
    object_type    text NOT NULL,
    object_id      text,
    outcome        text NOT NULL,
    source_ip      inet,
    correlation_id text,
    request_key    text,
    detail         jsonb,
    -- action/object_type 목록은 기능별로 늘어나므로 형식만 제한하고 값 목록은 Java enum으로 관리(D-012)
    CONSTRAINT ck_audit_logs_action_format CHECK (action ~ '^[A-Z][A-Z0-9_]{2,63}$'),
    CONSTRAINT ck_audit_logs_object_type_format CHECK (object_type ~ '^[A-Z][A-Z0-9_]{2,63}$'),
    CONSTRAINT ck_audit_logs_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE', 'DENIED')),
    -- 사용자 행위가 아니면(수집기·시스템) actor_label로 주체를 남긴다
    CONSTRAINT ck_audit_logs_actor_label_len CHECK (char_length(actor_label) BETWEEN 1 AND 100),
    CONSTRAINT ck_audit_logs_object_id_len CHECK (object_id IS NULL OR char_length(object_id) <= 128),
    CONSTRAINT ck_audit_logs_correlation_id_len CHECK (correlation_id IS NULL OR char_length(correlation_id) <= 64),
    CONSTRAINT ck_audit_logs_request_key_len CHECK (request_key IS NULL OR char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_audit_logs_detail_size CHECK (detail IS NULL OR pg_column_size(detail) <= 16384)
);

COMMENT ON TABLE audit_logs IS '감사 로그. append-only(UPDATE/DELETE/TRUNCATE 트리거 거부)';
COMMENT ON COLUMN audit_logs.actor_label IS '행위 주체 표시값(사용자 로그인 ID 또는 COLLECTOR:<worker>, SYSTEM 등)';
COMMENT ON COLUMN audit_logs.correlation_id IS '요청 traceId';
COMMENT ON COLUMN audit_logs.detail IS '민감정보를 제거한 부가 정보';

CREATE INDEX ix_audit_logs_occurred_at ON audit_logs (occurred_at);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_user_id, occurred_at);
CREATE INDEX ix_audit_logs_object ON audit_logs (object_type, object_id, occurred_at);

CREATE TRIGGER tr_audit_logs_append_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_audit_logs_no_truncate
    BEFORE TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();
