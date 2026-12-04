-- =====================================================================
-- V007 공지 편집본·검토 요청·승인과 승인 규칙: advisory_draft, product_request, vulnerability,
--      vulnerability_internal_seq, advisory_vulnerability, affected_product, affected_product_vulnerability,
--      affected_version_rule, advisory_revision 검토 컬럼, advisory 내부 ID
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-02-02, SCR-04, §4.1·§4.2·§4.4·§6.1(vulnerability, advisory_vulnerability, affected_product,
--       affected_version_rule), TC-05·TC-06·TC-12, D-047(5·6·7·9번), D-049, D-050, D-052
-- 내용:
--   1. advisory_revision: 검토 흐름 컬럼(출처 입력, 검토 의견, 검토 요청·결정·반려·추가자료 사유), 재수신 연결(D-052-2),
--      후보 변경 표시(D-049-3).
--   2. advisory_draft: 편집본. 편집 탭을 처음 열 때 자동 후보를 복사해 만든다. 후보 테이블과 섞지 않는다(D-049-3).
--   3. product_request: 작업자의 제품 등록 요청(D-047-6, D-052-7).
--   4. vulnerability·advisory_vulnerability: 취약점(CVE 또는 내부 ID)과 승인 판의 연결. CVE 없는 공지는 내부 ID
--      P27-연도-4자리 순번(부여한 해, KST)을 승인 때 부여한다(D-047-5, D-049-5).
--   5. affected_product·affected_product_vulnerability·affected_version_rule: 승인 규칙. 저장 단위는 규칙 x CVE(D-049-2).
--      승인 후에는 바꾸지 않는다(정정은 새 판). 표준 제품 버전 규칙 변경으로 형식이 맞지 않게 된 규칙만
--      "재검토 필요"로 표시한다(D-047-9).
-- 호환: PostgreSQL 13 이상(D-054). 기본 키 기본값은 V001의 gen_uuid_v7()을 쓴다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 공지 판 검토 컬럼
-- ---------------------------------------------------------------------
ALTER TABLE advisory_revision
    ADD COLUMN source_input       text,
    ADD COLUMN review_note        text,
    ADD COLUMN submitted_at       timestamptz,
    ADD COLUMN submitted_by       uuid REFERENCES users (id),
    ADD COLUMN decided_at         timestamptz,
    ADD COLUMN decided_by         uuid REFERENCES users (id),
    ADD COLUMN decision_note      text,
    ADD COLUMN defer_reason       text,
    ADD COLUMN linked_advisory_id uuid REFERENCES advisory (id),
    ADD COLUMN linked_at          timestamptz,
    ADD COLUMN linked_by          uuid REFERENCES users (id),
    ADD COLUMN candidate_changed  boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT ck_advisory_revision_review_text CHECK (
        coalesce(char_length(source_input), 0) <= 200 AND coalesce(char_length(review_note), 0) <= 2000
        AND coalesce(char_length(decision_note), 0) <= 1000 AND coalesce(char_length(defer_reason), 0) <= 1000),
    ADD CONSTRAINT ck_advisory_revision_link CHECK (
        (linked_advisory_id IS NULL AND linked_at IS NULL AND linked_by IS NULL)
        OR (linked_advisory_id IS NOT NULL AND linked_at IS NOT NULL AND linked_by IS NOT NULL));

COMMENT ON COLUMN advisory_revision.source_input IS '원문에 출처가 없을 때 승인 전에 입력한 출처(원문은 바꾸지 않음, D-047-7)';
COMMENT ON COLUMN advisory_revision.review_note IS '근거·검토 의견(SCR-04 필수)';
COMMENT ON COLUMN advisory_revision.decision_note IS '관리자 결정 메모: 반려 사유 또는 상충 확인 사유(D-052-3)';
COMMENT ON COLUMN advisory_revision.defer_reason IS '추가자료 필요 사유';
COMMENT ON COLUMN advisory_revision.linked_advisory_id IS '재수신으로 연결한 기존 공지(D-052-2). 연결한 판은 따로 편집·승인하지 않는다';
COMMENT ON COLUMN advisory_revision.candidate_changed IS '편집 시작 후 다시 추출로 후보가 바뀜(편집본은 그대로, D-049-3). 편집본 저장 때 해제';

CREATE INDEX ix_advisory_revision_linked ON advisory_revision (linked_advisory_id) WHERE linked_advisory_id IS NOT NULL;

-- ---------------------------------------------------------------------
-- 2. 편집본
-- ---------------------------------------------------------------------
CREATE TABLE advisory_draft (
    revision_id        uuid PRIMARY KEY REFERENCES advisory_revision (id),
    content            jsonb NOT NULL,
    base_rules_version text,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid NOT NULL REFERENCES users (id),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    updated_by         uuid NOT NULL REFERENCES users (id),
    CONSTRAINT ck_advisory_draft_content CHECK (jsonb_typeof(content) = 'object' AND pg_column_size(content) <= 1048576),
    CONSTRAINT ck_advisory_draft_rules_version CHECK (
        base_rules_version IS NULL OR base_rules_version ~ '^[0-9A-Za-z.\-]{1,32}$')
);

COMMENT ON TABLE advisory_draft IS '공지 판의 편집본(CVE·제품·조건). 자동 후보와 다른 테이블(D-049-3). 잠금은 advisory_revision.row_version';
COMMENT ON COLUMN advisory_draft.content IS '{cves:[{cveId,origin,excluded,reason}], products:[{candidateSeq,productId,vendorRaw,productRaw,cveIds,qualifiers,configCheckRequired,fixedVersion,fixedRaw,evidenceLine,evidenceText,conditions:[...]}]}';
COMMENT ON COLUMN advisory_draft.base_rules_version IS '편집본을 만든 후보의 추출 규칙 버전(정정판은 NULL)';

-- ---------------------------------------------------------------------
-- 3. 제품 등록 요청
-- ---------------------------------------------------------------------
CREATE TABLE product_request (
    id            uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    revision_id   uuid REFERENCES advisory_revision (id),
    vendor_raw    text,
    product_raw   text NOT NULL,
    note          text,
    status        text NOT NULL DEFAULT 'PENDING',
    product_id    uuid REFERENCES product_master (id),
    resolve_note  text,
    requested_by  uuid NOT NULL REFERENCES users (id),
    requested_at  timestamptz NOT NULL DEFAULT now(),
    resolved_by   uuid REFERENCES users (id),
    resolved_at   timestamptz,
    row_version   integer NOT NULL DEFAULT 0,
    CONSTRAINT ck_product_request_text CHECK (
        coalesce(char_length(vendor_raw), 0) <= 200 AND char_length(product_raw) BETWEEN 1 AND 200
        AND coalesce(char_length(note), 0) <= 1000 AND coalesce(char_length(resolve_note), 0) <= 1000),
    CONSTRAINT ck_product_request_status CHECK (status IN ('PENDING', 'REGISTERED', 'REJECTED')),
    CONSTRAINT ck_product_request_resolution CHECK (
        (status = 'PENDING' AND product_id IS NULL AND resolved_at IS NULL AND resolved_by IS NULL)
        OR (status = 'REGISTERED' AND product_id IS NOT NULL AND resolved_at IS NOT NULL AND resolved_by IS NOT NULL)
        OR (status = 'REJECTED' AND product_id IS NULL AND resolve_note IS NOT NULL AND resolved_at IS NOT NULL
            AND resolved_by IS NOT NULL)),
    CONSTRAINT ck_product_request_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE product_request IS '작업자의 표준 제품 등록 요청(D-047-6). 관리자가 등록 완료(표준 제품 연결) 또는 반려(사유 필수)';

CREATE INDEX ix_product_request_status ON product_request (status, requested_at);

-- ---------------------------------------------------------------------
-- 4. 취약점과 공지 판 연결
-- ---------------------------------------------------------------------
CREATE TABLE vulnerability (
    id              uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    identifier      text NOT NULL,
    identifier_type text NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    created_by      uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_vulnerability_identifier UNIQUE (identifier_type, identifier),
    CONSTRAINT ck_vulnerability_identifier CHECK (
        (identifier_type = 'CVE' AND identifier ~ '^CVE-[0-9]{4}-[0-9]{4,19}$')
        OR (identifier_type = 'INTERNAL' AND identifier ~ '^P27-[0-9]{4}-[0-9]{4}$'))
);

COMMENT ON TABLE vulnerability IS '취약점: CVE 또는 내부 ID(P27-연도-순번, CVE 없는 공지, D-047-5). 같은 CVE의 여러 출처는 공지 판 연결로 유지';

CREATE TABLE vulnerability_internal_seq (
    year    integer PRIMARY KEY,
    last_no integer NOT NULL,
    CONSTRAINT ck_vulnerability_internal_seq CHECK (year BETWEEN 2000 AND 9999 AND last_no BETWEEN 1 AND 9999)
);

COMMENT ON TABLE vulnerability_internal_seq IS '내부 ID 연도별 순번(부여한 해, KST, D-049-5)';

ALTER TABLE advisory
    ADD COLUMN internal_vulnerability_id uuid REFERENCES vulnerability (id);

COMMENT ON COLUMN advisory.internal_vulnerability_id IS 'CVE 없는 공지에 부여한 내부 ID. 정정판 승인 때 다시 쓴다(불변)';

CREATE TABLE advisory_vulnerability (
    revision_id      uuid NOT NULL REFERENCES advisory_revision (id),
    vulnerability_id uuid NOT NULL REFERENCES vulnerability (id),
    origin           text NOT NULL,
    reason           text,
    PRIMARY KEY (revision_id, vulnerability_id),
    CONSTRAINT ck_advisory_vulnerability_origin CHECK (origin IN ('EXTRACTED', 'MANUAL', 'INTERNAL')),
    CONSTRAINT ck_advisory_vulnerability_reason CHECK (
        (origin <> 'MANUAL' OR reason IS NOT NULL) AND coalesce(char_length(reason), 0) <= 1000)
);

COMMENT ON TABLE advisory_vulnerability IS '승인 판에 포함한 취약점. origin: EXTRACTED 본문 추출, MANUAL 수동 추가(사유 필수, D-052-6), INTERNAL 내부 ID';

CREATE INDEX ix_advisory_vulnerability_vuln ON advisory_vulnerability (vulnerability_id);

-- ---------------------------------------------------------------------
-- 5. 승인 규칙
-- ---------------------------------------------------------------------
CREATE TABLE affected_product (
    id                    uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    revision_id           uuid NOT NULL REFERENCES advisory_revision (id),
    seq                   integer NOT NULL,
    product_id            uuid NOT NULL REFERENCES product_master (id),
    vendor_raw            text,
    product_raw           text,
    qualifiers            text,
    config_check_required boolean NOT NULL,
    fixed_version         text,
    fixed_raw             text,
    evidence_line         integer,
    evidence_text         text,
    condition_signature   text NOT NULL,
    rereview_required     boolean NOT NULL DEFAULT false,
    rereview_marked_at    timestamptz,
    created_at            timestamptz NOT NULL DEFAULT now(),
    created_by            uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_affected_product_seq UNIQUE (revision_id, seq),
    CONSTRAINT ck_affected_product_seq CHECK (seq BETWEEN 1 AND 300 AND (evidence_line IS NULL OR evidence_line >= 1)),
    CONSTRAINT ck_affected_product_text CHECK (
        coalesce(char_length(vendor_raw), 0) <= 500 AND coalesce(char_length(product_raw), 0) <= 500
        AND coalesce(char_length(qualifiers), 0) <= 1000 AND coalesce(char_length(fixed_version), 0) <= 100
        AND coalesce(char_length(fixed_raw), 0) <= 500 AND coalesce(char_length(evidence_text), 0) <= 500
        AND char_length(condition_signature) <= 8000),
    CONSTRAINT ck_affected_product_evidence CHECK (evidence_line IS NOT NULL OR evidence_text IS NOT NULL),
    CONSTRAINT ck_affected_product_rereview CHECK (rereview_required = (rereview_marked_at IS NOT NULL))
);

COMMENT ON TABLE affected_product IS '승인 판의 영향 제품 행(표준 제품 연결). 승인 후 바꾸지 않는다(재검토 표시·효력 종료만)';
COMMENT ON COLUMN affected_product.qualifiers IS '부가 조건(OS·에디션·설정·기능 등) 원문. 자동 비교하지 않는다';
COMMENT ON COLUMN affected_product.config_check_required IS '설정 확인 필요: 버전 조건 대신 설정 점검 대상(D-047-7)';
COMMENT ON COLUMN affected_product.condition_signature IS '조건 비교용 정규 문자열(같은 CVE·제품의 다른 공지 조건 상충 판단, D-052-3)';
COMMENT ON COLUMN affected_product.rereview_required IS '표준 제품 버전 규칙 변경으로 형식이 맞지 않게 됨. 다시 승인하기 전까지 판정에서 제외(D-047-9)';

CREATE INDEX ix_affected_product_product ON affected_product (product_id);

CREATE TABLE affected_product_vulnerability (
    affected_product_id uuid NOT NULL REFERENCES affected_product (id),
    vulnerability_id    uuid NOT NULL REFERENCES vulnerability (id),
    PRIMARY KEY (affected_product_id, vulnerability_id)
);

COMMENT ON TABLE affected_product_vulnerability IS '영향 제품 행 x 취약점(적용 CVE, D-049-2)';

CREATE INDEX ix_affected_product_vulnerability_vuln ON affected_product_vulnerability (vulnerability_id);

CREATE TABLE affected_version_rule (
    id                  uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    affected_product_id uuid NOT NULL REFERENCES affected_product (id),
    seq                 integer NOT NULL,
    version_scheme      text NOT NULL,
    kind                text NOT NULL,
    lower_bound         text,
    lower_inclusive     boolean NOT NULL DEFAULT false,
    upper_bound         text,
    upper_inclusive     boolean NOT NULL DEFAULT false,
    exact_version       text,
    branch              text,
    raw_text            text,
    flags               jsonb NOT NULL DEFAULT '[]'::jsonb,
    CONSTRAINT uq_affected_version_rule_seq UNIQUE (affected_product_id, seq),
    CONSTRAINT ck_affected_version_rule_seq CHECK (seq BETWEEN 1 AND 20),
    CONSTRAINT ck_affected_version_rule_scheme CHECK (version_scheme IN ('NUMERIC_DOTTED', 'VENDOR_DEFINED', 'UNSUPPORTED')),
    CONSTRAINT ck_affected_version_rule_kind CHECK (
        (kind = 'RANGE' AND (lower_bound IS NOT NULL OR upper_bound IS NOT NULL) AND exact_version IS NULL)
        OR (kind = 'EXACT' AND exact_version IS NOT NULL AND lower_bound IS NULL AND upper_bound IS NULL)
        OR (kind = 'BRANCH_ALL' AND branch IS NOT NULL AND lower_bound IS NULL AND upper_bound IS NULL
            AND exact_version IS NULL)),
    CONSTRAINT ck_affected_version_rule_text CHECK (
        coalesce(char_length(lower_bound), 0) <= 100 AND coalesce(char_length(upper_bound), 0) <= 100
        AND coalesce(char_length(exact_version), 0) <= 100 AND coalesce(char_length(branch), 0) <= 100
        AND coalesce(char_length(raw_text), 0) <= 500),
    CONSTRAINT ck_affected_version_rule_flags CHECK (jsonb_typeof(flags) = 'array' AND pg_column_size(flags) <= 1024)
);

COMMENT ON TABLE affected_version_rule IS '영향 버전 조건. 같은 제품 행의 조건끼리는 OR, 한 조건의 상·하한은 AND(sub01 §4.2)';
COMMENT ON COLUMN affected_version_rule.version_scheme IS '승인 당시 표준 제품의 버전 비교 방식(기록용)';
COMMENT ON COLUMN affected_version_rule.flags IS '후보의 확인 표시(계열 추정 등). 승인 시 담당자 확인을 거친 값';

-- ---------------------------------------------------------------------
-- 6. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT UPDATE (source_input, review_note, submitted_at, submitted_by, decided_at, decided_by, decision_note,
              defer_reason, linked_advisory_id, linked_at, linked_by, candidate_changed)
    ON advisory_revision TO p27_web;

GRANT UPDATE (internal_vulnerability_id) ON advisory TO p27_web;

GRANT SELECT ON advisory_draft TO p27_web;
GRANT INSERT (revision_id, content, base_rules_version, created_by, updated_by) ON advisory_draft TO p27_web;
GRANT UPDATE (content, updated_at, updated_by) ON advisory_draft TO p27_web;

GRANT SELECT ON product_request TO p27_web;
GRANT INSERT (revision_id, vendor_raw, product_raw, note, requested_by) ON product_request TO p27_web;
GRANT UPDATE (status, product_id, resolve_note, resolved_by, resolved_at, row_version) ON product_request TO p27_web;

GRANT SELECT ON vulnerability TO p27_web;
GRANT INSERT (identifier, identifier_type, created_by) ON vulnerability TO p27_web;

GRANT SELECT ON vulnerability_internal_seq TO p27_web;
GRANT INSERT (year, last_no) ON vulnerability_internal_seq TO p27_web;
GRANT UPDATE (last_no) ON vulnerability_internal_seq TO p27_web;

GRANT SELECT ON advisory_vulnerability TO p27_web;
GRANT INSERT (revision_id, vulnerability_id, origin, reason) ON advisory_vulnerability TO p27_web;

GRANT SELECT ON affected_product TO p27_web;
GRANT INSERT (revision_id, seq, product_id, vendor_raw, product_raw, qualifiers, config_check_required, fixed_version,
              fixed_raw, evidence_line, evidence_text, condition_signature, created_by)
    ON affected_product TO p27_web;
GRANT UPDATE (rereview_required, rereview_marked_at) ON affected_product TO p27_web;

GRANT SELECT ON affected_product_vulnerability TO p27_web;
GRANT INSERT (affected_product_id, vulnerability_id) ON affected_product_vulnerability TO p27_web;

GRANT SELECT ON affected_version_rule TO p27_web;
GRANT INSERT (affected_product_id, seq, version_scheme, kind, lower_bound, lower_inclusive, upper_bound,
              upper_inclusive, exact_version, branch, raw_text, flags)
    ON affected_version_rule TO p27_web;
