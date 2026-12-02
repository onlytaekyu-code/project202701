-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V010__login_lockout.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V010 로그인 실패 잠금
-- 관련: DEV-02 WP-02-01, D-022(로그인 실패 잠금, UI-20 설정 항목), UI-00, T-33
-- 내용:
--   1. users에 연속 실패 횟수(failed_login_count)와 잠금 해제 시각(locked_until)을 추가한다.
--      기존 행은 기본값(0, NULL)으로 채워진다.
--   2. p27_web에 두 컬럼의 UPDATE 권한만 추가한다. 기존 V008 권한은 그대로다.
-- 동작(애플리케이션):
--   - 비밀번호가 틀리면 failed_login_count를 1 늘리고, 설정 횟수에 도달하면 locked_until을 정하고 0으로 되돌린다.
--   - 로그인에 성공하면 failed_login_count = 0, locked_until = NULL로 되돌린다.
--   - 잠금 여부는 DB 시각(now())과 locked_until을 비교해 판단한다.
--   - 로그인 기록 갱신은 업무 수정이 아니므로 revision, updated_at을 바꾸지 않는다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

ALTER TABLE users
    ADD COLUMN failed_login_count integer NOT NULL DEFAULT 0,
    ADD COLUMN locked_until timestamptz,
    ADD CONSTRAINT ck_users_failed_login_count CHECK (failed_login_count BETWEEN 0 AND 1000);

COMMENT ON COLUMN users.failed_login_count IS '연속 로그인 실패 횟수. 성공 또는 잠금 시 0으로 되돌린다(D-022)';
COMMENT ON COLUMN users.locked_until IS '로그인 잠금 해제 시각. NULL 또는 지난 시각이면 잠금 아님(D-022)';

GRANT UPDATE (failed_login_count, locked_until) ON users TO p27_web;
