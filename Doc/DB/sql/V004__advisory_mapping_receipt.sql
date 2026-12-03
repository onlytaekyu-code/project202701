-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V004__advisory_mapping_receipt.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V004 공지 필드 매핑·미리보기·확정 적재: import_mapping, advisory_receipt, upload_batch 매핑 컬럼
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-01-02, SCR-03, §4.1·§4.4·§6.1(import_mapping, advisory_receipt)·§6.2, TC-01·TC-02·TC-17, D-039, D-042
-- 내용:
--   1. import_mapping: 저장한 양식(헤더 지문별 매핑). 지문마다 사용 중인 버전은 하나다. 이전 버전은 보존한다.
--   2. advisory_receipt: 확정 적재한 원본 수신 행. 행 하나 = 1행(시트·행 번호로 추적). append-only.
--      표준 필드(sub01 §4.1)는 원문 그대로, 날짜는 원문과 해석 결과를 함께 둔다. 행 전체 셀은 raw_cells(JSON)에 보존한다.
--   3. upload_batch: 업로드 1건 = 공지 시트 1개(사용자 확인 2026-12-02). 선택한 시트·헤더 행·매핑·미리보기 요약과 확정 정보를 둔다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- 예외 수정(2026-12-03, D-054): 기본 키 기본값 uuidv7()(PostgreSQL 18 전용)을 gen_uuid_v7()(V001 정의, PostgreSQL 13 이상)로 바꿨다. 이전 파일로 만든 DB는 다시 구성한다(DB 환경 명세 8절).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 저장한 양식(헤더 매핑)
-- ---------------------------------------------------------------------
CREATE TABLE import_mapping (
    id                 uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    kind               text NOT NULL,
    header_fingerprint text NOT NULL,
    version            integer NOT NULL,
    header_texts       jsonb NOT NULL,
    field_map          jsonb NOT NULL,
    active             boolean NOT NULL DEFAULT true,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid NOT NULL REFERENCES users (id),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    updated_by         uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_import_mapping_version UNIQUE (kind, header_fingerprint, version),
    CONSTRAINT ck_import_mapping_kind CHECK (kind IN ('ADVISORY')),
    CONSTRAINT ck_import_mapping_fingerprint CHECK (header_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_import_mapping_version CHECK (version >= 1),
    CONSTRAINT ck_import_mapping_header_texts_size CHECK (pg_column_size(header_texts) <= 65536),
    CONSTRAINT ck_import_mapping_field_map_size CHECK (pg_column_size(field_map) <= 8192)
);

COMMENT ON TABLE import_mapping IS '저장한 양식: 헤더 지문별 표준 필드 매핑. 지문마다 사용 중 버전 1개, 이전 버전 보존';
COMMENT ON COLUMN import_mapping.header_fingerprint IS '헤더 행 정규화 값(열 순서)의 SHA-256';
COMMENT ON COLUMN import_mapping.field_map IS '표준 필드 이름 -> 열 번호(1부터)';

CREATE UNIQUE INDEX uq_import_mapping_active ON import_mapping (kind, header_fingerprint) WHERE active;

-- ---------------------------------------------------------------------
-- 2. 업로드 기록: 매핑·미리보기·확정 정보
-- ---------------------------------------------------------------------
ALTER TABLE upload_batch
    ADD COLUMN sheet_index        integer,
    ADD COLUMN header_row         integer,
    ADD COLUMN field_map          jsonb,
    ADD COLUMN header_fingerprint text,
    ADD COLUMN save_template      boolean NOT NULL DEFAULT false,
    ADD COLUMN preview_summary    jsonb,
    ADD COLUMN import_mapping_id  uuid REFERENCES import_mapping (id),
    ADD COLUMN commit_request_key text,
    ADD COLUMN committed_at       timestamptz,
    ADD COLUMN committed_by       uuid REFERENCES users (id),
    ADD CONSTRAINT uq_upload_batch_commit_request_key UNIQUE (commit_request_key),
    ADD CONSTRAINT ck_upload_batch_sheet_index CHECK (sheet_index IS NULL OR sheet_index BETWEEN 0 AND 19),
    ADD CONSTRAINT ck_upload_batch_header_row CHECK (header_row IS NULL OR header_row BETWEEN 1 AND 30),
    ADD CONSTRAINT ck_upload_batch_field_map_size CHECK (field_map IS NULL OR pg_column_size(field_map) <= 8192),
    ADD CONSTRAINT ck_upload_batch_header_fingerprint CHECK (
        header_fingerprint IS NULL OR header_fingerprint ~ '^[0-9a-f]{64}$'),
    ADD CONSTRAINT ck_upload_batch_preview_summary_size CHECK (
        preview_summary IS NULL OR pg_column_size(preview_summary) <= 65536),
    ADD CONSTRAINT ck_upload_batch_commit_request_key_len CHECK (
        commit_request_key IS NULL OR char_length(commit_request_key) BETWEEN 8 AND 128),
    -- 미리보기·확정 상태는 매핑 정보가 있어야 한다.
    ADD CONSTRAINT ck_upload_batch_mapping_present CHECK (
        status NOT IN ('MAPPED', 'PREVIEWED', 'COMMITTED')
        OR (sheet_index IS NOT NULL AND header_row IS NOT NULL AND field_map IS NOT NULL AND header_fingerprint IS NOT NULL)),
    -- 확정 정보는 COMMITTED일 때만 있고, COMMITTED면 반드시 있다.
    ADD CONSTRAINT ck_upload_batch_committed CHECK (
        (status = 'COMMITTED' AND committed_at IS NOT NULL AND committed_by IS NOT NULL AND commit_request_key IS NOT NULL)
        OR (status <> 'COMMITTED' AND committed_at IS NULL AND committed_by IS NULL AND commit_request_key IS NULL));

COMMENT ON COLUMN upload_batch.sheet_index IS '적재할 시트 순서(0부터). 업로드 1건 = 공지 시트 1개';
COMMENT ON COLUMN upload_batch.header_row IS '헤더 행 번호(1부터, 1~30)';
COMMENT ON COLUMN upload_batch.field_map IS '표준 필드 이름 -> 열 번호(1부터)';
COMMENT ON COLUMN upload_batch.preview_summary IS '마지막 미리보기 건수 요약(행 내용 없음)';
COMMENT ON COLUMN upload_batch.import_mapping_id IS '확정 때 저장·사용한 양식 버전';

-- ---------------------------------------------------------------------
-- 3. 원본 수신 행 (append-only)
-- ---------------------------------------------------------------------
CREATE TABLE advisory_receipt (
    id               uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    batch_id         uuid NOT NULL REFERENCES upload_batch (id),
    sheet_index      integer NOT NULL,
    sheet_name       text NOT NULL,
    row_no           integer NOT NULL,
    status           text NOT NULL,
    exclusion_reason text,
    warnings         jsonb NOT NULL DEFAULT '[]'::jsonb,
    tenant_name      text,
    registered_raw   text,
    registered_on    date,
    source           text,
    title            text,
    content          text,
    required_action  text,
    remark           text,
    action_detail    text,
    action_due_raw   text,
    action_due_on    date,
    completed_raw    text,
    completed_on     date,
    raw_cells        jsonb NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    created_by       uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_advisory_receipt_row UNIQUE (batch_id, sheet_index, row_no),
    CONSTRAINT ck_advisory_receipt_sheet_index CHECK (sheet_index BETWEEN 0 AND 19),
    CONSTRAINT ck_advisory_receipt_sheet_name CHECK (char_length(sheet_name) BETWEEN 1 AND 100),
    CONSTRAINT ck_advisory_receipt_row_no CHECK (row_no BETWEEN 1 AND 1048576),
    -- RECEIVED: 제목·내용 있음, CANDIDATE: 둘 중 하나만 있음(승인 제한), EXCLUDED: 반복 헤더 또는 제목·내용 없음(사유 필수)
    CONSTRAINT ck_advisory_receipt_status CHECK (status IN ('RECEIVED', 'CANDIDATE', 'EXCLUDED')),
    CONSTRAINT ck_advisory_receipt_exclusion CHECK (
        (status = 'EXCLUDED' AND exclusion_reason IN ('REPEATED_HEADER', 'NO_TITLE_CONTENT'))
        OR (status <> 'EXCLUDED' AND exclusion_reason IS NULL)),
    CONSTRAINT ck_advisory_receipt_warnings CHECK (jsonb_typeof(warnings) = 'array' AND pg_column_size(warnings) <= 4096),
    -- 셀 하나는 엑셀 상한(32,767자)을 넘지 않는다.
    CONSTRAINT ck_advisory_receipt_text_len CHECK (
        coalesce(char_length(tenant_name), 0) <= 32767 AND coalesce(char_length(registered_raw), 0) <= 32767
        AND coalesce(char_length(source), 0) <= 32767 AND coalesce(char_length(title), 0) <= 32767
        AND coalesce(char_length(content), 0) <= 32767 AND coalesce(char_length(required_action), 0) <= 32767
        AND coalesce(char_length(remark), 0) <= 32767 AND coalesce(char_length(action_detail), 0) <= 32767
        AND coalesce(char_length(action_due_raw), 0) <= 32767 AND coalesce(char_length(completed_raw), 0) <= 32767),
    CONSTRAINT ck_advisory_receipt_raw_cells CHECK (jsonb_typeof(raw_cells) = 'array' AND pg_column_size(raw_cells) <= 1048576)
);

COMMENT ON TABLE advisory_receipt IS '공지 원본 수신 행(확정 적재). append-only. 같은 제목·본문이어도 행마다 보존';
COMMENT ON COLUMN advisory_receipt.row_no IS '엑셀 행 번호(1부터, 물리 좌표)';
COMMENT ON COLUMN advisory_receipt.warnings IS '경고 코드 배열(예: SOURCE_MISSING, REGISTERED_AT_UNPARSED)';
COMMENT ON COLUMN advisory_receipt.raw_cells IS '행의 값 있는 셀 전체: [{c: 열 번호, v: 표시값, t: 셀 유형, f: 수식 여부, m: 병합 범위 값}]. 매핑하지 않은 열도 보존';

CREATE INDEX ix_advisory_receipt_batch_status ON advisory_receipt (batch_id, status);

CREATE TRIGGER tr_advisory_receipt_append_only
    BEFORE UPDATE OR DELETE ON advisory_receipt
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_advisory_receipt_no_truncate
    BEFORE TRUNCATE ON advisory_receipt
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 4. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT SELECT ON import_mapping TO p27_web;
GRANT INSERT (kind, header_fingerprint, version, header_texts, field_map, active, created_by, updated_by)
    ON import_mapping TO p27_web;
GRANT UPDATE (active, updated_at, updated_by) ON import_mapping TO p27_web;

GRANT UPDATE (sheet_index, header_row, field_map, header_fingerprint, save_template, preview_summary,
              import_mapping_id, commit_request_key, committed_at, committed_by)
    ON upload_batch TO p27_web;

GRANT SELECT ON advisory_receipt TO p27_web;
GRANT INSERT (batch_id, sheet_index, sheet_name, row_no, status, exclusion_reason, warnings,
              tenant_name, registered_raw, registered_on, source, title, content, required_action, remark,
              action_detail, action_due_raw, action_due_on, completed_raw, completed_on, raw_cells, created_by)
    ON advisory_receipt TO p27_web;
