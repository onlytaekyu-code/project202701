-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V009__function_search_path.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V009 함수 search_path 고정
-- 관련: DEV-01 WP-01-01/02, D-011-4(보호 트리거), T-32(백업·복구)
-- 결함: V001~V007의 트리거·검사 함수가 테이블 이름을 스키마 없이 쓴다(예: scan_jobs).
--       실행 계정의 search_path가 app이 아니면(관리자 계정, pg_dump 복원 등) 트리거가
--       "relation does not exist"(42P01)로 실패한다. 2026-11-30 개발자 확인 중 발견.
-- 조치: 모든 함수에 search_path = app, pg_temp를 고정한다. 함수 본문과 동작은 바꾸지 않는다.
--       pg_temp를 마지막에 두어 임시 객체가 업무 테이블을 가리지 못하게 한다.
--       request_scan_job_cancel(V008)은 이미 고정되어 있어 대상이 아니다.
-- 규칙: 이후 새로 만드는 함수는 정의할 때 SET search_path = app, pg_temp를 붙인다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다.
-- =====================================================================

ALTER FUNCTION app.tg_reject_modification() SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_detection_rule_versions_guard() SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_rule_set_members_guard() SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_rule_sets_guard() SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_scan_jobs_guard() SET search_path = app, pg_temp;
ALTER FUNCTION app.assert_run_writable(uuid) SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_scan_runs_guard() SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_run_child_insert_guard() SET search_path = app, pg_temp;
ALTER FUNCTION app.tg_overrides_guard() SET search_path = app, pg_temp;
