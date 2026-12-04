-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V014__upload_batch_failed.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V014 업로드 실패 기록: upload_batch FAILED 상태와 실패 사유
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 SCR-06("파일 처리 오류를 추적"), §4.4(업로드 FAILED), TC-03, D-039-3, D-040-10(변경), D-065
-- 내용:
--   1. 파일 내용 검사에서 거부된 업로드(XLSX 아님, 암호, 매크로, 손상, 내용 없음, 시트·행·열 한도 초과)를
--      FAILED 행으로 남긴다. 거부한 파일은 저장하지 않으므로 FAILED는 저장 위치·저장 키가 없다.
--   2. failure_reason: 거부 사유 코드(WorkbookRejectedException.Reason 이름). FAILED일 때만 있고 FAILED면 반드시 있다.
--   3. 기존 ck_upload_batch_duplicate(DUPLICATE 외에는 저장 파일 필수)를 FAILED도 파일 없음을 허용하는 제약으로 바꾼다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

ALTER TABLE upload_batch DROP CONSTRAINT ck_upload_batch_duplicate;

ALTER TABLE upload_batch
    ADD COLUMN failure_reason text,
    -- DUPLICATE: 원래 업로드를 가리키고 파일 없음. FAILED: 파일 없음(거부한 파일은 저장하지 않음).
    -- 나머지: 저장된 파일이 있어야 한다.
    ADD CONSTRAINT ck_upload_batch_file_presence CHECK (
        (status = 'DUPLICATE' AND duplicate_of IS NOT NULL AND storage_root IS NULL AND storage_key IS NULL)
        OR (status = 'FAILED' AND duplicate_of IS NULL AND storage_root IS NULL AND storage_key IS NULL)
        OR (status NOT IN ('DUPLICATE', 'FAILED') AND duplicate_of IS NULL
            AND storage_root IS NOT NULL AND storage_key IS NOT NULL)),
    ADD CONSTRAINT ck_upload_batch_failure_reason CHECK (
        (status = 'FAILED' AND failure_reason IN ('NOT_XLSX', 'ENCRYPTED', 'MACRO_NOT_ALLOWED', 'UNREADABLE', 'EMPTY',
            'TOO_MANY_SHEETS', 'TOO_MANY_ROWS', 'TOO_MANY_COLUMNS', 'TOO_LARGE', 'EMPTY_FILE'))
        OR (status <> 'FAILED' AND failure_reason IS NULL));

COMMENT ON COLUMN upload_batch.failure_reason IS 'FAILED일 때 파일 거부 사유 코드(NOT_XLSX, ENCRYPTED 등). 그 밖에는 NULL';
COMMENT ON COLUMN upload_batch.storage_root IS '업로드 당시 저장 위치(시스템 설정 storage.root-path). DUPLICATE·FAILED는 NULL';

-- 웹 계정 권한: 실패 사유 기록
GRANT INSERT (failure_reason) ON upload_batch TO p27_web;
