-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V003__upload_batch.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V003 업로드 기록(upload_batch): 공지 XLSX 원본 수신·분석
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-01-01, SCR-02, §4.4(업로드 상태), §6.1(upload_batch), §6.2(멱등), TC-01·TC-03, D-027, D-039
-- 내용:
--   1. 업로드 시도 1건 = 1행. 같은 파일(SHA-256)과 같은 기준월은 다시 적재하지 않고 DUPLICATE 행으로 남긴다(D-039-3).
--   2. 원본 파일은 DB 밖 저장소에 두고 저장 위치(storage_root)와 저장 키(storage_key)만 기록한다.
--      저장 위치는 업로드 때 값을 함께 기록해 시스템 설정에서 경로를 바꿔도 예전 파일을 찾을 수 있게 한다(D-039-2).
--   3. 원본 파일명은 표시용이다. 파일 접근에 쓰지 않는다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- 예외 수정(2026-12-03, D-054): 기본 키 기본값 uuidv7()(PostgreSQL 18 전용)을 gen_uuid_v7()(V001 정의, PostgreSQL 13 이상)로 바꿨다. 이전 파일로 만든 DB는 다시 구성한다(DB 환경 명세 8절).
-- =====================================================================

CREATE TABLE upload_batch (
    id                uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    kind              text NOT NULL,
    report_month      text NOT NULL,
    original_filename text NOT NULL,
    file_size         bigint NOT NULL,
    file_sha256       text NOT NULL,
    storage_root      text,
    storage_key       text,
    status            text NOT NULL,
    duplicate_of      uuid REFERENCES upload_batch (id),
    note              text,
    sheet_summary     jsonb,
    request_key       text NOT NULL,
    revision          bigint NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    created_by        uuid NOT NULL REFERENCES users (id),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    updated_by        uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_upload_batch_request_key UNIQUE (request_key),
    CONSTRAINT ck_upload_batch_kind CHECK (kind IN ('ADVISORY')),
    CONSTRAINT ck_upload_batch_report_month CHECK (report_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT ck_upload_batch_filename CHECK (
        char_length(original_filename) BETWEEN 1 AND 255 AND original_filename !~ '[[:cntrl:]]'),
    -- 업로드 상한 20MB(D-035-5)
    CONSTRAINT ck_upload_batch_file_size CHECK (file_size BETWEEN 1 AND 20971520),
    CONSTRAINT ck_upload_batch_sha256 CHECK (file_sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_upload_batch_status CHECK (
        status IN ('RECEIVED', 'MAPPED', 'PREVIEWED', 'COMMITTED', 'FAILED', 'DUPLICATE')),
    -- DUPLICATE만 원래 업로드를 가리키고 파일을 따로 저장하지 않는다. 나머지는 저장된 파일이 있어야 한다.
    CONSTRAINT ck_upload_batch_duplicate CHECK (
        (status = 'DUPLICATE' AND duplicate_of IS NOT NULL AND storage_root IS NULL AND storage_key IS NULL)
        OR (status <> 'DUPLICATE' AND duplicate_of IS NULL AND storage_root IS NOT NULL AND storage_key IS NOT NULL)),
    CONSTRAINT ck_upload_batch_storage_root_len CHECK (storage_root IS NULL OR char_length(storage_root) BETWEEN 1 AND 500),
    -- 저장 키는 서버가 만든 상대 경로(예: advisory/2026/05/<uuid>.xlsx). 상위 경로(..)나 절대 경로를 허용하지 않는다.
    CONSTRAINT ck_upload_batch_storage_key CHECK (
        storage_key IS NULL OR storage_key ~ '^advisory/[0-9]{4}/[0-9]{2}/[0-9a-f-]{36}\.xlsx$'),
    CONSTRAINT ck_upload_batch_note_len CHECK (note IS NULL OR char_length(note) BETWEEN 1 AND 500),
    -- 시트 20개 x 헤더 후보 3개(셀 50개, 셀 40자) 상한을 담을 크기. 서비스가 이보다 작게 줄인다.
    CONSTRAINT ck_upload_batch_sheet_summary_size CHECK (sheet_summary IS NULL OR pg_column_size(sheet_summary) <= 262144),
    CONSTRAINT ck_upload_batch_request_key_len CHECK (char_length(request_key) BETWEEN 8 AND 128),
    CONSTRAINT ck_upload_batch_revision CHECK (revision >= 0)
);

COMMENT ON TABLE upload_batch IS '업로드 기록(공지 XLSX). 시도 1건 = 1행, 같은 파일·기준월 재업로드는 DUPLICATE';
COMMENT ON COLUMN upload_batch.report_month IS '기준월 YYYY-MM(사용자 확인 값)';
COMMENT ON COLUMN upload_batch.original_filename IS '표시용 원본 파일명. 파일 접근에 쓰지 않는다';
COMMENT ON COLUMN upload_batch.storage_root IS '업로드 당시 저장 위치(시스템 설정 storage.root-path). DUPLICATE는 NULL';
COMMENT ON COLUMN upload_batch.storage_key IS '저장 위치 아래 상대 경로. 서버가 만든 이름만 쓴다';
COMMENT ON COLUMN upload_batch.duplicate_of IS 'DUPLICATE일 때 원래 업로드';
COMMENT ON COLUMN upload_batch.sheet_summary IS '분석 결과: 시트별 행 수·헤더 후보(헤더 셀 값만, 본문 없음)';
COMMENT ON COLUMN upload_batch.request_key IS '업로드 요청 키(D-027). 같은 사용자의 재요청은 기존 결과를 돌려준다';

-- 같은 종류·파일·기준월의 적재 대상 업로드는 하나만 둔다(동시 업로드 경합 방지, TC-03).
-- 중복·실패 행은 여러 개 있을 수 있다.
CREATE UNIQUE INDEX uq_upload_batch_active_file
    ON upload_batch (kind, file_sha256, report_month)
    WHERE status NOT IN ('DUPLICATE', 'FAILED');
CREATE INDEX ix_upload_batch_sha256 ON upload_batch (file_sha256);
CREATE INDEX ix_upload_batch_created_at ON upload_batch (created_at DESC);
CREATE INDEX ix_upload_batch_status ON upload_batch (status);

-- 웹 계정 권한: 조회, 업로드 기록 추가, 상태·분석 결과 갱신(DEV-01-02 이후). 삭제 없음.
GRANT SELECT ON upload_batch TO p27_web;
GRANT INSERT (kind, report_month, original_filename, file_size, file_sha256, storage_root, storage_key, status,
              duplicate_of, note, sheet_summary, request_key, created_by, updated_by)
    ON upload_batch TO p27_web;
GRANT UPDATE (status, sheet_summary, revision, updated_at, updated_by) ON upload_batch TO p27_web;
