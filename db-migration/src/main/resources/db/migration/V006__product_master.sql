-- =====================================================================
-- V006 표준 제품·제품 별칭·제품 분류: product_category, product_master, product_master_history, product_alias
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-02-04-01, SCR-17, §4.2·§6.1(product_category, product_master, product_alias), TC-12,
--       D-047(6·9·10번), D-049-1, D-050, D-052
-- 내용:
--   1. product_category: 제품 분류 코드. 초기 코드 8개를 넣는다(D-047-10). 관리 화면은 DEV-03.
--   2. product_master: 표준 제품. 고유 키는 정규화한 제조사명 + 제품명(D-050-1). 분류는 속성, 에디션은 나누지 않는다(D-050-2).
--      버전 비교 방식(version_scheme)과 숫자 점 형식의 생략 자리 처리(omitted_component)를 제품마다 둔다(D-047-9).
--   3. product_master_history: 표준 제품 변경 이력(append-only). 버전 규칙 변경 사유와 영향 규칙 수를 남긴다.
--   4. product_alias: 원문 제조사명 + 제품명 별칭을 표준 제품 하나에 연결한다(D-050-3). 같은 별칭이 다른 표준 제품에도
--      걸릴 수 있으며, 그 경우 자동으로 고르지 않고 "확인 필요"로 둔다(서비스, TC-12).
-- 정규화: NFKC, 소문자(Locale.ROOT), 공백 연속을 공백 하나로, 앞뒤 공백 제거(서비스 ProductNames).
-- 호환: PostgreSQL 13 이상(D-054). 기본 키 기본값은 V001의 gen_uuid_v7()을 쓴다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 제품 분류
-- ---------------------------------------------------------------------
CREATE TABLE product_category (
    code       text PRIMARY KEY,
    label      text NOT NULL,
    active     boolean NOT NULL DEFAULT true,
    sort_order integer NOT NULL,
    CONSTRAINT ck_product_category_code CHECK (code ~ '^[A-Z][A-Z0-9_]{1,31}$'),
    CONSTRAINT ck_product_category_label CHECK (char_length(label) BETWEEN 1 AND 50),
    CONSTRAINT ck_product_category_sort CHECK (sort_order BETWEEN 1 AND 9999)
);

COMMENT ON TABLE product_category IS '제품 분류 코드(D-047-10). 표준 제품의 속성이며 고유 키에 넣지 않는다(D-050-1)';

INSERT INTO product_category (code, label, sort_order) VALUES
    ('OS', 'OS', 10),
    ('WEB_WAS', 'WEB/WAS', 20),
    ('DBMS', 'DBMS', 30),
    ('MIDDLEWARE', '미들웨어', 40),
    ('APPLICATION', '애플리케이션', 50),
    ('NETWORK_SECURITY', '네트워크·보안장비', 60),
    ('LIBRARY', '라이브러리', 70),
    ('ETC', '기타', 80);

-- ---------------------------------------------------------------------
-- 2. 표준 제품
-- ---------------------------------------------------------------------
CREATE TABLE product_master (
    id                uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    vendor_name       text NOT NULL,
    product_name      text NOT NULL,
    vendor_norm       text NOT NULL,
    product_norm      text NOT NULL,
    category_code     text NOT NULL REFERENCES product_category (code),
    version_scheme    text NOT NULL,
    omitted_component text,
    cpe               text,
    purl              text,
    status            text NOT NULL DEFAULT 'ACTIVE',
    row_version       integer NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    created_by        uuid NOT NULL REFERENCES users (id),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    updated_by        uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_product_master_name UNIQUE (vendor_norm, product_norm),
    CONSTRAINT ck_product_master_names CHECK (
        char_length(vendor_name) BETWEEN 1 AND 200 AND char_length(product_name) BETWEEN 1 AND 200
        AND char_length(vendor_norm) BETWEEN 1 AND 200 AND char_length(product_norm) BETWEEN 1 AND 200),
    CONSTRAINT ck_product_master_scheme CHECK (version_scheme IN ('NUMERIC_DOTTED', 'VENDOR_DEFINED', 'UNSUPPORTED')),
    -- 생략 자리 처리는 숫자 점 형식에만 둔다(D-047-9).
    CONSTRAINT ck_product_master_omitted CHECK (
        (version_scheme = 'NUMERIC_DOTTED' AND omitted_component IN ('ZERO_FILL', 'AS_WRITTEN'))
        OR (version_scheme <> 'NUMERIC_DOTTED' AND omitted_component IS NULL)),
    -- CPE·PURL은 선택 입력이며 형식만 본다(D-050-4). 외부 조회하지 않는다.
    CONSTRAINT ck_product_master_cpe CHECK (cpe IS NULL OR (char_length(cpe) <= 500 AND cpe ~ '^cpe:2\.3:[aho*-]:')),
    CONSTRAINT ck_product_master_purl CHECK (purl IS NULL OR (char_length(purl) <= 500 AND purl ~ '^pkg:[a-z0-9.+-]+/')),
    CONSTRAINT ck_product_master_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_product_master_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE product_master IS '표준 제품. 고유 키는 정규화한 제조사명+제품명(D-050-1). 관리자만 등록(D-047-6)';
COMMENT ON COLUMN product_master.vendor_name IS '표시용 제조사명(관리자 입력)';
COMMENT ON COLUMN product_master.vendor_norm IS '정규화한 제조사명(NFKC·소문자·공백 정리)';
COMMENT ON COLUMN product_master.version_scheme IS '버전 비교 방식: NUMERIC_DOTTED 숫자 점 형식, VENDOR_DEFINED 제조사 고유, UNSUPPORTED 비교 불가(D-047-9)';
COMMENT ON COLUMN product_master.omitted_component IS '숫자 점 형식의 생략 자리 처리: ZERO_FILL 0으로 채움, AS_WRITTEN 적힌 자리까지';
COMMENT ON COLUMN product_master.status IS 'ACTIVE 사용, INACTIVE 사용 중지(새 연결 불가, 기존 승인 규칙은 유지)';

CREATE INDEX ix_product_master_category ON product_master (category_code);

-- ---------------------------------------------------------------------
-- 3. 표준 제품 변경 이력(append-only)
-- ---------------------------------------------------------------------
CREATE TABLE product_master_history (
    id                  uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    product_id          uuid NOT NULL REFERENCES product_master (id),
    change_type         text NOT NULL,
    before_value        jsonb,
    after_value         jsonb NOT NULL,
    reason              text,
    affected_rule_count integer NOT NULL DEFAULT 0,
    rereview_rule_count integer NOT NULL DEFAULT 0,
    changed_by          uuid NOT NULL REFERENCES users (id),
    changed_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_product_master_history_type CHECK (change_type IN ('CREATE', 'UPDATE', 'SCHEME_CHANGE', 'STATUS')),
    CONSTRAINT ck_product_master_history_reason CHECK (reason IS NULL OR char_length(reason) <= 1000),
    CONSTRAINT ck_product_master_history_counts CHECK (affected_rule_count >= 0 AND rereview_rule_count >= 0),
    CONSTRAINT ck_product_master_history_size CHECK (
        coalesce(pg_column_size(before_value), 0) <= 8192 AND pg_column_size(after_value) <= 8192)
);

COMMENT ON TABLE product_master_history IS '표준 제품 변경 이력. 버전 규칙 변경은 사유 필수, 영향 승인 규칙 수와 재검토 필요로 바꾼 규칙 수를 남긴다(D-047-9)';

CREATE INDEX ix_product_master_history_product ON product_master_history (product_id, changed_at);

CREATE TRIGGER tr_product_master_history_append_only
    BEFORE UPDATE OR DELETE ON product_master_history
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_product_master_history_no_truncate
    BEFORE TRUNCATE ON product_master_history
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 4. 제품 별칭
-- ---------------------------------------------------------------------
CREATE TABLE product_alias (
    id                 uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    product_id         uuid NOT NULL REFERENCES product_master (id),
    vendor_alias       text NOT NULL,
    product_alias      text NOT NULL,
    vendor_alias_norm  text NOT NULL,
    product_alias_norm text NOT NULL,
    status             text NOT NULL DEFAULT 'ACTIVE',
    row_version        integer NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid NOT NULL REFERENCES users (id),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    updated_by         uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_product_alias UNIQUE (product_id, vendor_alias_norm, product_alias_norm),
    -- 제조사 별칭은 비워 둘 수 있다(원문에 제품명만 있는 공지). 빈 값은 ''로 저장한다.
    CONSTRAINT ck_product_alias_text CHECK (
        char_length(vendor_alias) <= 200 AND char_length(product_alias) BETWEEN 1 AND 200
        AND char_length(vendor_alias_norm) <= 200 AND char_length(product_alias_norm) BETWEEN 1 AND 200),
    CONSTRAINT ck_product_alias_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_product_alias_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE product_alias IS '제품 별칭: 원문 제조사명+제품명 -> 표준 제품. 같은 별칭이 여러 표준 제품에 걸리면 확인 필요(D-050-3)';
COMMENT ON COLUMN product_alias.vendor_alias IS '원문 제조사명(빈 값이면 제조사 없이 제품명만 있는 원문)';

CREATE INDEX ix_product_alias_norm ON product_alias (vendor_alias_norm, product_alias_norm) WHERE status = 'ACTIVE';

-- ---------------------------------------------------------------------
-- 5. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT SELECT ON product_category TO p27_web;

GRANT SELECT ON product_master TO p27_web;
GRANT INSERT (vendor_name, product_name, vendor_norm, product_norm, category_code, version_scheme, omitted_component,
              cpe, purl, created_by, updated_by)
    ON product_master TO p27_web;
GRANT UPDATE (vendor_name, product_name, vendor_norm, product_norm, category_code, version_scheme, omitted_component,
              cpe, purl, status, row_version, updated_at, updated_by)
    ON product_master TO p27_web;

GRANT SELECT ON product_master_history TO p27_web;
GRANT INSERT (product_id, change_type, before_value, after_value, reason, affected_rule_count, rereview_rule_count,
              changed_by)
    ON product_master_history TO p27_web;

GRANT SELECT ON product_alias TO p27_web;
GRANT INSERT (product_id, vendor_alias, product_alias, vendor_alias_norm, product_alias_norm, created_by, updated_by)
    ON product_alias TO p27_web;
GRANT UPDATE (status, row_version, updated_at, updated_by) ON product_alias TO p27_web;
