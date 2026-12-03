-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V002__runtime_role_grants.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V002 런타임 계정 최소 권한: p27_web
-- 대상 DB: project202701 (sub01 침해예방 취약점 관리, 새로 구성, D-038)
-- 관련: sub01 DEV-00, D-017(권한 원칙), D-036, D-038
-- 기준: 이전 계획 migration(db/migration-legacy)의 V008 2.1절(사용자·설정·감사) + V010(로그인 잠금 컬럼)에서
--       웹 계정에 준 권한과 같다.
-- 원칙:
--   1. 테이블 전체 권한을 주지 않고 필요한 명령·컬럼만 허용한다. 목록에 없는 컬럼은 DB 기본값만 쓴다
--      (id, created_at, occurred_at 등은 애플리케이션이 지정할 수 없다).
--   2. DELETE는 user_roles(역할 회수)에만 준다.
--   3. 수집기 계정은 없다(sub01에 DB 접속 수집기 없음).
--   4. 보호 트리거(append-only)는 권한과 별개로 모든 계정에 적용된다.
-- 전제: 초기 구성(Doc/DB/sql/00_bootstrap.sql)으로 p27_web 계정, project202701 CONNECT, app USAGE가 있어야 한다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 권한 변경은 새 migration으로 추가한다.
-- 예외 수정(2026-12-03, D-054): 기본 키 함수 gen_uuid_v7()의 EXECUTE 권한을 추가했다. 이전 파일로 만든 DB는 다시 구성한다(DB 환경 명세 8절).
-- =====================================================================

-- 기준 상태: 기존 테이블 권한을 모두 회수하고 아래에서 다시 부여한다.
REVOKE ALL ON ALL TABLES IN SCHEMA app FROM PUBLIC, p27_web;

-- 기본 키 기본값 함수(V001, D-054). 웹 계정이 INSERT할 때 기본값으로 실행된다.
GRANT EXECUTE ON FUNCTION gen_uuid_v7() TO p27_web;

-- 사용자·역할
GRANT SELECT ON roles TO p27_web;

GRANT SELECT ON users TO p27_web;
GRANT INSERT (login_id, display_name, password_hash, enabled, password_changed_at) ON users TO p27_web;
-- 로그인 기록(last_login_at, failed_login_count, locked_until)은 revision·updated_at을 바꾸지 않고 갱신한다(D-022)
GRANT UPDATE (display_name, password_hash, enabled, password_changed_at, last_login_at,
              failed_login_count, locked_until, revision, updated_at)
    ON users TO p27_web;

GRANT SELECT, DELETE ON user_roles TO p27_web;
GRANT INSERT (user_id, role_code, granted_by) ON user_roles TO p27_web;

-- 업무 설정
GRANT SELECT ON app_settings TO p27_web;
GRANT INSERT (setting_key, value_json, description, updated_by) ON app_settings TO p27_web;
GRANT UPDATE (value_json, description, revision, updated_at, updated_by) ON app_settings TO p27_web;

-- 감사 로그: 기록 시각(occurred_at)과 id는 DB가 정한다.
GRANT SELECT ON audit_logs TO p27_web;
GRANT INSERT (actor_user_id, actor_label, action, object_type, object_id, outcome,
              source_ip, correlation_id, request_key, detail) ON audit_logs TO p27_web;
