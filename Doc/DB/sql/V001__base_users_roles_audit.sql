-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V001__base_users_roles_audit.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V001 공통 기반: 공통 트리거 함수, 사용자·역할, 업무 설정, 감사 로그
-- 대상 DB: project202701 (sub01 침해예방 취약점 관리, 새로 구성, D-038)
-- 관련: sub01 DEV-00, sub01 §2.2(권한)·§6.1, D-036, D-038
-- 기준: 이전 계획 migration(db/migration-legacy)의 V001 + V009(함수 search_path) + V010(로그인 잠금)
--       적용 결과와 같은 구조로 만든다. 다른 점은 역할 설명 문구(sub01 §2.2)뿐이다.
-- 스키마: Flyway spring.flyway.schemas=app 이므로 객체는 app 스키마에 생성된다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- 예외 수정(2026-12-03, D-054): 기본 키 기본값 uuidv7()(PostgreSQL 18 전용)을 gen_uuid_v7()(V001 정의, PostgreSQL 13 이상)로 바꿨다. 이전 파일로 만든 DB는 다시 구성한다(DB 환경 명세 8절).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 공통 트리거 함수
-- ---------------------------------------------------------------------

-- append-only 테이블의 UPDATE/DELETE/TRUNCATE를 거부한다(감사·이력 보호).
-- 함수는 정의할 때 search_path를 고정한다(기존 V009 규칙).
CREATE FUNCTION tg_reject_modification() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = app, pg_temp
AS $$
BEGIN
    RAISE EXCEPTION 'P27_APPEND_ONLY: % on %.% is not allowed', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'object_not_in_prerequisite_state';
END;
$$;

COMMENT ON FUNCTION tg_reject_modification() IS 'append-only 테이블 보호: UPDATE/DELETE/TRUNCATE 거부';

-- 기본 키 UUIDv7 생성(D-054). PostgreSQL 18 내장 uuidv7()과 같은 형식(RFC 9562 version 7)을
-- PostgreSQL 13 이상에서 만든다. 내장 함수와 이름을 다르게 두어 18에서도 이 함수를 쓴다(버전과 관계없이 같은 동작).
-- 앞 48비트는 Unix epoch 밀리초, 나머지는 gen_random_uuid()(PostgreSQL 13 내장)의 난수다.
-- gen_random_uuid()가 variant(10)와 version 4(0100)를 이미 두므로 version 자리(바이트 6 상위 4비트,
-- set_bit 번호 52~55)의 52·53 비트를 켜서 0111(7)로 만든다.
-- 같은 밀리초 안의 생성 순서는 보장하지 않는다. id는 정렬의 마지막 보조 키로만 쓴다(시간 순서는 created_at).
CREATE FUNCTION gen_uuid_v7() RETURNS uuid
    LANGUAGE sql
    VOLATILE
    SET search_path = app, pg_temp
AS $$
    SELECT encode(
        set_bit(
            set_bit(
                overlay(uuid_send(gen_random_uuid())
                        PLACING substring(int8send(floor(extract(epoch FROM clock_timestamp()) * 1000)::bigint) FROM 3)
                        FROM 1 FOR 6),
                52, 1),
            53, 1),
        'hex')::uuid;
$$;

COMMENT ON FUNCTION gen_uuid_v7() IS '기본 키 UUIDv7 생성(PostgreSQL 13 이상 호환, D-054)';
-- 일반 함수는 PUBLIC EXECUTE를 회수한다(데이터 사전 1절). 기본값은 INSERT하는 계정 권한으로 실행되므로
-- 웹 계정의 EXECUTE는 V002에서 준다.
REVOKE EXECUTE ON FUNCTION gen_uuid_v7() FROM PUBLIC;

-- ---------------------------------------------------------------------
-- 2. 사용자·역할
-- ---------------------------------------------------------------------

-- 역할 코드표. sub01 §2.2(ADMIN/OPERATOR/VIEWER)와 기존 인증 체계의 AUDITOR(D-033-6).
-- 역할 포함 관계(ADMIN > OPERATOR > VIEWER)는 애플리케이션이 적용한다(D-023).
CREATE TABLE roles (
    code        text PRIMARY KEY,
    name        text NOT NULL,
    description text NOT NULL,
    CONSTRAINT ck_roles_code CHECK (code IN ('VIEWER', 'OPERATOR', 'ADMIN', 'AUDITOR')),
    CONSTRAINT ck_roles_name_len CHECK (char_length(name) BETWEEN 1 AND 50),
    CONSTRAINT ck_roles_description_len CHECK (char_length(description) BETWEEN 1 AND 200)
);

COMMENT ON TABLE roles IS '역할 코드표';

INSERT INTO roles (code, name, description) VALUES
    ('VIEWER',   '조회자', '허용 범위 읽기 및 허용된 보고서 조회'),
    ('OPERATOR', '작업자', '공지·점검 대상 등록, 추출 검토, 점검, 조치, 보고서'),
    ('ADMIN',    '관리자', '공통코드·제품별칭·양식 관리, 계정·업무 설정'),
    ('AUDITOR',  '감사자', '감사 로그 조회');

-- 사용자 계정. 비밀번호는 해시만 저장한다(평문 저장 금지, BCrypt cost 12, D-020).
-- 해시가 없는 계정은 활성화할 수 없다.
CREATE TABLE users (
    id                  uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    login_id            text NOT NULL,
    display_name        text NOT NULL,
    password_hash       text,
    enabled             boolean NOT NULL DEFAULT false,
    password_changed_at timestamptz,
    last_login_at       timestamptz,
    failed_login_count  integer NOT NULL DEFAULT 0,
    locked_until        timestamptz,
    revision            bigint NOT NULL DEFAULT 0,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_login_id UNIQUE (login_id),
    -- 로그인 ID는 소문자로 정규화하여 저장한다(대소문자 중복 방지)
    CONSTRAINT ck_users_login_id_format CHECK (login_id ~ '^[a-z0-9][a-z0-9._-]{2,63}$'),
    CONSTRAINT ck_users_display_name_len CHECK (char_length(display_name) BETWEEN 1 AND 100),
    CONSTRAINT ck_users_password_hash_len CHECK (password_hash IS NULL OR char_length(password_hash) BETWEEN 20 AND 512),
    CONSTRAINT ck_users_enabled_requires_hash CHECK (NOT enabled OR password_hash IS NOT NULL),
    CONSTRAINT ck_users_revision CHECK (revision >= 0),
    CONSTRAINT ck_users_failed_login_count CHECK (failed_login_count BETWEEN 0 AND 1000)
);

COMMENT ON TABLE users IS '사용자 계정. 운영 SSO/MFA는 유보';
COMMENT ON COLUMN users.password_hash IS '비밀번호 해시. 평문·가역 암호화 저장 금지';
COMMENT ON COLUMN users.failed_login_count IS '연속 로그인 실패 횟수. 성공 또는 잠금 시 0으로 되돌린다(D-022)';
COMMENT ON COLUMN users.locked_until IS '로그인 잠금 해제 시각. NULL 또는 지난 시각이면 잠금 아님(D-022)';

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

-- 민감정보 없는 업무 설정만 저장한다. 비밀·자격증명·수집기 로컬 정책은 두지 않는다.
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

COMMENT ON TABLE app_settings IS '민감정보 없는 업무 설정(키-값). 비밀 저장 금지';

-- ---------------------------------------------------------------------
-- 4. 감사 로그 (append-only)
-- ---------------------------------------------------------------------

-- 업무 변경과 같은 트랜잭션에서 기록한다(CLAUDE.md §8.2).
-- 비밀번호·토큰·공지 원문·파일 경로는 detail에 넣지 않는다.
CREATE TABLE audit_logs (
    id             uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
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
    -- action/object_type 목록은 기능별로 늘어나므로 형식만 제한하고 값 목록은 Java enum으로 관리한다
    CONSTRAINT ck_audit_logs_action_format CHECK (action ~ '^[A-Z][A-Z0-9_]{2,63}$'),
    CONSTRAINT ck_audit_logs_object_type_format CHECK (object_type ~ '^[A-Z][A-Z0-9_]{2,63}$'),
    CONSTRAINT ck_audit_logs_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE', 'DENIED')),
    -- 사용자 행위가 아니면(시스템 등) actor_label로 주체를 남긴다
    CONSTRAINT ck_audit_logs_actor_label_len CHECK (char_length(actor_label) BETWEEN 1 AND 100),
    CONSTRAINT ck_audit_logs_object_id_len CHECK (object_id IS NULL OR char_length(object_id) <= 128),
    CONSTRAINT ck_audit_logs_correlation_id_len CHECK (correlation_id IS NULL OR char_length(correlation_id) <= 64),
    CONSTRAINT ck_audit_logs_request_key_len CHECK (request_key IS NULL OR char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_audit_logs_detail_size CHECK (detail IS NULL OR pg_column_size(detail) <= 16384)
);

COMMENT ON TABLE audit_logs IS '감사 로그. append-only(UPDATE/DELETE/TRUNCATE 트리거 거부)';
COMMENT ON COLUMN audit_logs.actor_label IS '행위 주체 표시값(사용자 로그인 ID 또는 SYSTEM 등)';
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
