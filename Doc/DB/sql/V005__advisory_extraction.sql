-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V005__advisory_extraction.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V005 공지 등록과 후보 추출: advisory, advisory_revision, advisory_cve_candidate, advisory_affected_candidate
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-02-01, SCR-04, §4.1 추출 알고리즘·§4.4 추출 상태·§6.1(advisory, advisory_revision), TC-04·TC-05, D-045
-- 내용:
--   1. advisory: 공지. 수신 행 1건 = 공지 1건으로 만든다(D-045-2). 같은 공지의 정정·재수신은 DEV-02-03에서 판(revision)으로 잇는다.
--   2. advisory_revision: 공지 판. 판마다 근거 수신 행 1건(한 수신 행은 한 판에만 쓴다). 상태 DRAFT→REVIEW_REQUIRED→APPROVED,
--      DEFERRED·SUPERSEDED(sub01 §4.4). 이 migration에서는 후보 추출 정보만 두고, 편집·승인 컬럼은 DEV-02-02에서 추가한다.
--   3. advisory_cve_candidate, advisory_affected_candidate: 자동 추출 후보. 담당자 편집값·승인 규칙과 섞지 않는다(CLAUDE.md §8.2).
--      다시 추출하면 초안(DRAFT) 판의 후보만 바꾼다. 승인본은 바꾸지 않는다(sub01 SCR-04).
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- 예외 수정(2026-12-03, D-054): 기본 키 기본값 uuidv7()(PostgreSQL 18 전용)을 gen_uuid_v7()(V001 정의, PostgreSQL 13 이상)로 바꿨다. 이전 파일로 만든 DB는 다시 구성한다(DB 환경 명세 8절).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 공지
-- ---------------------------------------------------------------------
CREATE TABLE advisory (
    id                uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    origin_receipt_id uuid NOT NULL REFERENCES advisory_receipt (id),
    created_at        timestamptz NOT NULL DEFAULT now(),
    created_by        uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_advisory_origin_receipt UNIQUE (origin_receipt_id)
);

COMMENT ON TABLE advisory IS '공지. 처음 등록한 수신 행 1건 = 공지 1건(D-045-2). 같은 제목이어도 자동으로 묶지 않는다';
COMMENT ON COLUMN advisory.origin_receipt_id IS '공지를 처음 등록한 수신 행';

-- ---------------------------------------------------------------------
-- 2. 공지 판
-- ---------------------------------------------------------------------
CREATE TABLE advisory_revision (
    id                 uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    advisory_id        uuid NOT NULL REFERENCES advisory (id),
    rev_no             integer NOT NULL,
    receipt_id         uuid NOT NULL REFERENCES advisory_receipt (id),
    status             text NOT NULL DEFAULT 'DRAFT',
    rules_version      text NOT NULL,
    extracted_at       timestamptz NOT NULL,
    extracted_by       uuid NOT NULL REFERENCES users (id),
    cve_count          integer NOT NULL,
    candidate_count    integer NOT NULL,
    affected_section   boolean NOT NULL,
    attachment_only    boolean NOT NULL,
    truncated          boolean NOT NULL,
    row_version        integer NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid NOT NULL REFERENCES users (id),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    updated_by         uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_advisory_revision_no UNIQUE (advisory_id, rev_no),
    CONSTRAINT uq_advisory_revision_receipt UNIQUE (receipt_id),
    CONSTRAINT ck_advisory_revision_rev_no CHECK (rev_no >= 1),
    CONSTRAINT ck_advisory_revision_status CHECK (
        status IN ('DRAFT', 'REVIEW_REQUIRED', 'APPROVED', 'DEFERRED', 'SUPERSEDED')),
    CONSTRAINT ck_advisory_revision_rules_version CHECK (rules_version ~ '^[0-9A-Za-z.\-]{1,32}$'),
    CONSTRAINT ck_advisory_revision_counts CHECK (cve_count BETWEEN 0 AND 500 AND candidate_count BETWEEN 0 AND 300),
    CONSTRAINT ck_advisory_revision_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE advisory_revision IS '공지 판. 판마다 근거 수신 행 1건. 정정 시 새 판을 만들고 이전 승인본은 보존(sub01 §4.4)';
COMMENT ON COLUMN advisory_revision.receipt_id IS '이 판의 원문(수신 행). 한 수신 행은 한 판에만 쓴다';
COMMENT ON COLUMN advisory_revision.rules_version IS '후보를 만든 추출 규칙 버전(코드 상수)';
COMMENT ON COLUMN advisory_revision.affected_section IS '본문에서 영향 제품 절(□ 영향…받는…)을 찾았는지';
COMMENT ON COLUMN advisory_revision.attachment_only IS '영향 제품 절이 첨부파일만 가리킴: 추가자료 필요 추천(상태는 담당자가 바꿈)';
COMMENT ON COLUMN advisory_revision.truncated IS 'CVE 500개·후보 300행 상한을 넘어 일부만 담음';
COMMENT ON COLUMN advisory_revision.row_version IS '낙관적 잠금. 다시 추출·편집·상태 변경마다 1 증가';

CREATE INDEX ix_advisory_revision_status ON advisory_revision (status);

-- ---------------------------------------------------------------------
-- 3. 자동 추출 후보
-- ---------------------------------------------------------------------
CREATE TABLE advisory_cve_candidate (
    revision_id  uuid NOT NULL REFERENCES advisory_revision (id),
    cve_id       text NOT NULL,
    seq          integer NOT NULL,
    occurrences  integer NOT NULL,
    first_line   integer NOT NULL,
    PRIMARY KEY (revision_id, cve_id),
    CONSTRAINT uq_advisory_cve_candidate_seq UNIQUE (revision_id, seq),
    CONSTRAINT ck_advisory_cve_candidate_id CHECK (cve_id ~ '^CVE-[0-9]{4}-[0-9]{4,19}$'),
    CONSTRAINT ck_advisory_cve_candidate_numbers CHECK (seq >= 1 AND occurrences >= 1 AND first_line >= 1)
);

COMMENT ON TABLE advisory_cve_candidate IS '본문에서 찾은 CVE 후보(정규식 추출, 발급 여부 미확인)';
COMMENT ON COLUMN advisory_cve_candidate.seq IS '본문에 처음 나온 순서(1부터)';

CREATE INDEX ix_advisory_cve_candidate_cve ON advisory_cve_candidate (cve_id);

CREATE TABLE advisory_affected_candidate (
    id            uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    revision_id   uuid NOT NULL REFERENCES advisory_revision (id),
    seq           integer NOT NULL,
    cve_id        text,
    vendor_raw    text,
    product_raw   text,
    affected_raw  text NOT NULL,
    fixed_raw     text,
    fixed_version text,
    form          text NOT NULL,
    line_no       integer NOT NULL,
    evidence      text,
    conditions    jsonb NOT NULL,
    CONSTRAINT uq_advisory_affected_candidate_seq UNIQUE (revision_id, seq),
    CONSTRAINT ck_advisory_affected_candidate_seq CHECK (seq >= 1 AND line_no >= 1),
    CONSTRAINT ck_advisory_affected_candidate_cve CHECK (cve_id IS NULL OR cve_id ~ '^CVE-[0-9]{4}-[0-9]{4,19}$'),
    CONSTRAINT ck_advisory_affected_candidate_form CHECK (form IN ('TABLE', 'KEY_VALUE')),
    CONSTRAINT ck_advisory_affected_candidate_text_len CHECK (
        coalesce(char_length(vendor_raw), 0) <= 500 AND coalesce(char_length(product_raw), 0) <= 500
        AND char_length(affected_raw) <= 500 AND coalesce(char_length(fixed_raw), 0) <= 500
        AND coalesce(char_length(fixed_version), 0) <= 100 AND coalesce(char_length(evidence), 0) <= 500),
    CONSTRAINT ck_advisory_affected_candidate_conditions CHECK (
        jsonb_typeof(conditions) = 'array' AND pg_column_size(conditions) <= 65536)
);

COMMENT ON TABLE advisory_affected_candidate IS '영향 제품·버전 후보(원문 줄과 해석). 담당자 확인·관리자 승인 전에는 판정에 쓰지 않는다';
COMMENT ON COLUMN advisory_affected_candidate.affected_raw IS '영향 버전 원문';
COMMENT ON COLUMN advisory_affected_candidate.fixed_version IS '해결 버전(원문이 숫자 점 형식일 때만, 추정 금지)';
COMMENT ON COLUMN advisory_affected_candidate.line_no IS '근거 줄 번호(내용 기준, 1부터)';
COMMENT ON COLUMN advisory_affected_candidate.conditions IS
    '조건 후보 배열: [{kind: RANGE|EXACT|BRANCH_ALL|RAW_ONLY, lower, lowerInclusive, upper, upperInclusive, exact, branch, flags[], raw}]';

-- ---------------------------------------------------------------------
-- 4. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT SELECT ON advisory TO p27_web;
GRANT INSERT (origin_receipt_id, created_by) ON advisory TO p27_web;

GRANT SELECT ON advisory_revision TO p27_web;
GRANT INSERT (advisory_id, rev_no, receipt_id, status, rules_version, extracted_at, extracted_by, cve_count,
              candidate_count, affected_section, attachment_only, truncated, created_by, updated_by)
    ON advisory_revision TO p27_web;
GRANT UPDATE (status, rules_version, extracted_at, extracted_by, cve_count, candidate_count, affected_section,
              attachment_only, truncated, row_version, updated_at, updated_by)
    ON advisory_revision TO p27_web;

-- 다시 추출할 때 초안 판의 후보를 지우고 새로 넣는다(서비스가 DRAFT만 허용).
GRANT SELECT, INSERT, DELETE ON advisory_cve_candidate TO p27_web;
GRANT SELECT, INSERT, DELETE ON advisory_affected_candidate TO p27_web;
