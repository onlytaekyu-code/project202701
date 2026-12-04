-- =====================================================================
-- V012 자산·설치 제품: asset_type, asset, asset_history, asset_software, asset_software_history
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-03-02, SCR-08, §4.3·§5.1·§6.1(asset, asset_software, asset_software_history, asset_history),
--       TC-07·TC-08, D-063
-- 내용:
--   1. asset_type: 자산 유형 공통코드(D-063-12). LOGICAL(임시 논리 자산, D-063-8)은 예약 코드로 비활성할 수 없다.
--   2. asset: 시스템 소속 자산. 표시 코드 AST-000001(시퀀스, 불변). 같은 시스템 안에서 호스트명(정규화 값) 고유.
--      IP는 여러 개를 정규화해 저장하며 식별 키로 쓰지 않는다(SCR-08 "IP 단독 식별 금지").
--      설치 제품이 없을 때만 관리자가 삭제할 수 있으므로(D-063-3) asset_history는 FK 없이 남긴다.
--   3. asset_software: 제품 설치 인스턴스. OS도 분류 OS 행으로 둔다(D-063-7). 표준 제품이 없으면 원문 이름만 저장하고
--      mapping_status로 미매핑·확인 필요를 표시한다(D-063-9). 모르는 버전은 NULL + UNKNOWN(0·최신 금지, D-063-10).
--      instance_key(서버 생성 SHA-256)로 한 자산의 여러 설치를 구분한다. 물리 삭제하지 않고 상태로만 관리한다.
--   4. asset_software_history: 설치 제품 변경 이력(append-only). 값의 출처(MANUAL/XLSX/COLLECTOR)를 함께 남긴다.
-- 호환: PostgreSQL 13 이상(D-054). 기본 키 기본값은 V001의 gen_uuid_v7()을 쓴다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 자산 유형
-- ---------------------------------------------------------------------
CREATE TABLE asset_type (
    code        text PRIMARY KEY,
    label       text NOT NULL,
    active      boolean NOT NULL DEFAULT true,
    sort_order  integer NOT NULL,
    reserved    boolean NOT NULL DEFAULT false,
    row_version integer NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid REFERENCES users (id),
    CONSTRAINT ck_asset_type_code CHECK (code ~ '^[A-Z][A-Z0-9_]{1,31}$'),
    CONSTRAINT ck_asset_type_label CHECK (char_length(label) BETWEEN 1 AND 50),
    CONSTRAINT ck_asset_type_sort CHECK (sort_order BETWEEN 1 AND 9999),
    -- 예약 코드는 업무 규칙이 쓰므로 항상 사용 상태다.
    CONSTRAINT ck_asset_type_reserved CHECK (NOT reserved OR active),
    CONSTRAINT ck_asset_type_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE asset_type IS '자산 유형 공통코드(D-063-12). 코드 값 불변, 라벨·순서·사용 여부만 변경';
COMMENT ON COLUMN asset_type.reserved IS '업무 규칙이 쓰는 예약 코드(LOGICAL). 비활성 불가';

INSERT INTO asset_type (code, label, sort_order, reserved) VALUES
    ('SERVER', '서버', 10, false),
    ('NETWORK', '네트워크 장비', 20, false),
    ('SECURITY', '보안 장비', 30, false),
    ('STORAGE', '스토리지', 40, false),
    ('ETC', '기타', 80, false),
    ('LOGICAL', '임시 논리 자산', 90, true);

-- ---------------------------------------------------------------------
-- 2. 자산
-- ---------------------------------------------------------------------
CREATE SEQUENCE asset_code_seq AS integer MINVALUE 1 MAXVALUE 999999 NO CYCLE;

CREATE TABLE asset (
    id            uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    system_id     uuid NOT NULL REFERENCES system_master (id),
    asset_code    text NOT NULL DEFAULT ('AST-' || lpad(nextval('asset_code_seq')::text, 6, '0')),
    hostname      text NOT NULL,
    hostname_norm text NOT NULL,
    asset_type    text NOT NULL REFERENCES asset_type (code),
    role          text,
    ip_addresses  text[] NOT NULL DEFAULT '{}',
    status        text NOT NULL DEFAULT 'ACTIVE',
    status_reason text,
    note          text,
    row_version   integer NOT NULL DEFAULT 0,
    created_at    timestamptz NOT NULL DEFAULT now(),
    created_by    uuid NOT NULL REFERENCES users (id),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    updated_by    uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_asset_code UNIQUE (asset_code),
    CONSTRAINT uq_asset_hostname UNIQUE (system_id, hostname_norm),
    CONSTRAINT ck_asset_code CHECK (asset_code ~ '^AST-[0-9]{6}$'),
    CONSTRAINT ck_asset_hostname CHECK (
        char_length(hostname) BETWEEN 1 AND 200 AND char_length(hostname_norm) BETWEEN 1 AND 200),
    CONSTRAINT ck_asset_ip CHECK (cardinality(ip_addresses) <= 16),
    CONSTRAINT ck_asset_status CHECK (status IN ('ACTIVE', 'RETIRED')),
    CONSTRAINT ck_asset_text CHECK (
        coalesce(char_length(role), 0) <= 100 AND coalesce(char_length(note), 0) <= 1000
        AND coalesce(char_length(status_reason), 0) <= 1000),
    CONSTRAINT ck_asset_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE asset IS '시스템 소속 자산(서버·장비, SCR-08). 같은 시스템 안에서 호스트명 고유, 다른 시스템의 같은 호스트명은 경고만(D-063)';
COMMENT ON COLUMN asset.asset_code IS '표시 코드 AST-000001(시퀀스, 불변)';
COMMENT ON COLUMN asset.hostname IS '서버 hostname 또는 장비 식별명';
COMMENT ON COLUMN asset.ip_addresses IS '정규화한 IP 목록(최대 16). 식별 키로 쓰지 않는다';
COMMENT ON COLUMN asset.status IS 'ACTIVE 사용, RETIRED 폐기';

CREATE INDEX ix_asset_system ON asset (system_id);
CREATE INDEX ix_asset_hostname ON asset (hostname_norm);

-- ---------------------------------------------------------------------
-- 3. 자산 변경 이력(append-only)
-- ---------------------------------------------------------------------
CREATE TABLE asset_history (
    id           uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    asset_id     uuid NOT NULL,
    change_type  text NOT NULL,
    before_value jsonb,
    after_value  jsonb,
    reason       text,
    changed_by   uuid NOT NULL REFERENCES users (id),
    changed_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_asset_history_type CHECK (change_type IN ('CREATE', 'UPDATE', 'MOVE', 'STATUS', 'DELETE')),
    CONSTRAINT ck_asset_history_values CHECK (before_value IS NOT NULL OR after_value IS NOT NULL),
    CONSTRAINT ck_asset_history_reason CHECK (reason IS NULL OR char_length(reason) <= 1000),
    CONSTRAINT ck_asset_history_size CHECK (
        coalesce(pg_column_size(before_value), 0) <= 16384 AND coalesce(pg_column_size(after_value), 0) <= 16384)
);

COMMENT ON TABLE asset_history IS '자산 변경 이력(append-only). 자산 삭제 후에도 남도록 FK를 두지 않는다(D-063-3)';

CREATE INDEX ix_asset_history_asset ON asset_history (asset_id, changed_at);

CREATE TRIGGER tr_asset_history_append_only
    BEFORE UPDATE OR DELETE ON asset_history
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_asset_history_no_truncate
    BEFORE TRUNCATE ON asset_history
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 4. 설치 제품(제품 설치 인스턴스)
-- ---------------------------------------------------------------------
CREATE TABLE asset_software (
    id               uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    asset_id         uuid NOT NULL REFERENCES asset (id),
    product_id       uuid REFERENCES product_master (id),
    mapping_status   text NOT NULL,
    vendor_raw       text NOT NULL,
    product_raw      text NOT NULL,
    category_code    text NOT NULL REFERENCES product_category (code),
    version_raw      text,
    version_status   text NOT NULL,
    edition          text,
    build            text,
    patch            text,
    architecture     text,
    package_name     text,
    install_path     text,
    ports            integer[],
    cpe              text,
    purl             text,
    instance_key     text NOT NULL,
    status           text NOT NULL DEFAULT 'IN_USE',
    check_enabled    boolean NOT NULL DEFAULT true,
    exclude_reason   text,
    evidence         text,
    verified_on      date,
    verified_unknown boolean NOT NULL DEFAULT false,
    effective_source text NOT NULL,
    note             text,
    row_version      integer NOT NULL DEFAULT 0,
    created_at       timestamptz NOT NULL DEFAULT now(),
    created_by       uuid NOT NULL REFERENCES users (id),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    updated_by       uuid NOT NULL REFERENCES users (id),
    CONSTRAINT uq_asset_software_instance UNIQUE (asset_id, instance_key),
    -- 표준 제품이 있으면 연결됨, 없으면 미매핑 또는 확인 필요(원문 이름이 여러 표준 제품에 맞음, D-063-9)
    CONSTRAINT ck_asset_software_mapping CHECK (
        (product_id IS NOT NULL AND mapping_status = 'LINKED')
        OR (product_id IS NULL AND mapping_status IN ('UNMAPPED', 'AMBIGUOUS'))),
    CONSTRAINT ck_asset_software_names CHECK (
        char_length(vendor_raw) BETWEEN 1 AND 200 AND char_length(product_raw) BETWEEN 1 AND 200),
    -- 모르는 버전은 NULL + UNKNOWN으로만 둔다(D-063-10)
    CONSTRAINT ck_asset_software_version CHECK (
        (version_status = 'KNOWN' AND version_raw IS NOT NULL AND char_length(version_raw) BETWEEN 1 AND 200)
        OR (version_status = 'UNKNOWN' AND version_raw IS NULL)),
    CONSTRAINT ck_asset_software_detail CHECK (
        coalesce(char_length(edition), 0) <= 100 AND coalesce(char_length(build), 0) <= 100
        AND coalesce(char_length(patch), 0) <= 100 AND coalesce(char_length(architecture), 0) <= 50
        AND coalesce(char_length(package_name), 0) <= 200 AND coalesce(char_length(install_path), 0) <= 500
        AND coalesce(char_length(note), 0) <= 1000),
    CONSTRAINT ck_asset_software_ports CHECK (
        ports IS NULL OR (cardinality(ports) BETWEEN 1 AND 16 AND 1 <= ALL (ports) AND 65535 >= ALL (ports))),
    CONSTRAINT ck_asset_software_cpe CHECK (cpe IS NULL OR (char_length(cpe) <= 500 AND cpe ~ '^cpe:2\.3:[aho*-]:')),
    CONSTRAINT ck_asset_software_purl CHECK (purl IS NULL OR (char_length(purl) <= 500 AND purl ~ '^pkg:[a-z0-9.+-]+/')),
    CONSTRAINT ck_asset_software_instance_key CHECK (instance_key ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_asset_software_status CHECK (status IN ('IN_USE', 'NOT_USED', 'RETIRED')),
    -- 점검 제외는 사유 필수, 미사용은 근거 필수(D-063-11)
    CONSTRAINT ck_asset_software_exclude CHECK (
        check_enabled OR (exclude_reason IS NOT NULL AND char_length(exclude_reason) BETWEEN 1 AND 1000)),
    CONSTRAINT ck_asset_software_exclude_len CHECK (exclude_reason IS NULL OR char_length(exclude_reason) <= 1000),
    CONSTRAINT ck_asset_software_evidence CHECK (
        (evidence IS NULL OR char_length(evidence) <= 1000) AND (status <> 'NOT_USED' OR evidence IS NOT NULL)),
    -- 확인일은 날짜 또는 "미상" 명시 중 하나(D-063-11)
    CONSTRAINT ck_asset_software_verified CHECK ((verified_on IS NOT NULL) <> verified_unknown),
    CONSTRAINT ck_asset_software_source CHECK (effective_source IN ('MANUAL', 'XLSX', 'COLLECTOR')),
    CONSTRAINT ck_asset_software_row_version CHECK (row_version >= 0)
);

COMMENT ON TABLE asset_software IS '제품 설치 인스턴스(SCR-08). 한 자산의 여러 설치는 instance_key로 구분. 물리 삭제하지 않는다(D-063-3)';
COMMENT ON COLUMN asset_software.mapping_status IS 'LINKED 표준 제품 연결, UNMAPPED 미매핑, AMBIGUOUS 원문 이름이 여러 표준 제품에 맞아 확인 필요';
COMMENT ON COLUMN asset_software.vendor_raw IS '입력한 제조사명(원문)';
COMMENT ON COLUMN asset_software.version_raw IS '원본 버전 문자열. 모르면 NULL';
COMMENT ON COLUMN asset_software.version_status IS 'KNOWN 확인, UNKNOWN 미확인';
COMMENT ON COLUMN asset_software.instance_key IS '서버 생성 설치 구분 키: SHA-256(표준 제품 또는 원문 이름, 설치 경로, 패키지명의 정규화 값)';
COMMENT ON COLUMN asset_software.status IS 'IN_USE 사용, NOT_USED 미사용(근거 필수), RETIRED 폐기';
COMMENT ON COLUMN asset_software.check_enabled IS '점검 포함 여부. 제외(false)면 exclude_reason 필수';
COMMENT ON COLUMN asset_software.verified_unknown IS '확인일 미상 명시(verified_on과 둘 중 하나만)';
COMMENT ON COLUMN asset_software.effective_source IS '현재 값의 출처: MANUAL 수동, XLSX 파일, COLLECTOR 수집';

CREATE INDEX ix_asset_software_asset ON asset_software (asset_id);
CREATE INDEX ix_asset_software_product ON asset_software (product_id);
CREATE INDEX ix_asset_software_status ON asset_software (status);

-- ---------------------------------------------------------------------
-- 5. 설치 제품 변경 이력(append-only)
-- ---------------------------------------------------------------------
CREATE TABLE asset_software_history (
    id           uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    software_id  uuid NOT NULL REFERENCES asset_software (id),
    change_type  text NOT NULL,
    before_value jsonb,
    after_value  jsonb NOT NULL,
    reason       text,
    source       text NOT NULL,
    changed_by   uuid NOT NULL REFERENCES users (id),
    changed_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_asset_software_history_type CHECK (change_type IN ('CREATE', 'UPDATE', 'STATUS', 'MOVE')),
    CONSTRAINT ck_asset_software_history_reason CHECK (reason IS NULL OR char_length(reason) <= 1000),
    CONSTRAINT ck_asset_software_history_source CHECK (source IN ('MANUAL', 'XLSX', 'COLLECTOR')),
    CONSTRAINT ck_asset_software_history_size CHECK (
        coalesce(pg_column_size(before_value), 0) <= 32768 AND pg_column_size(after_value) <= 32768)
);

COMMENT ON TABLE asset_software_history IS '설치 제품 변경 이력(append-only). MOVE는 논리 자산에서 실제 자산으로 이동(D-063-8)';

CREATE INDEX ix_asset_software_history_software ON asset_software_history (software_id, changed_at);

CREATE TRIGGER tr_asset_software_history_append_only
    BEFORE UPDATE OR DELETE ON asset_software_history
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_asset_software_history_no_truncate
    BEFORE TRUNCATE ON asset_software_history
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 6. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT SELECT ON asset_type TO p27_web;
GRANT INSERT (code, label, sort_order, updated_by) ON asset_type TO p27_web;
GRANT UPDATE (label, active, sort_order, row_version, updated_at, updated_by) ON asset_type TO p27_web;

GRANT USAGE ON SEQUENCE asset_code_seq TO p27_web;
GRANT SELECT, DELETE ON asset TO p27_web;
GRANT INSERT (system_id, hostname, hostname_norm, asset_type, role, ip_addresses, note, created_by, updated_by)
    ON asset TO p27_web;
GRANT UPDATE (system_id, hostname, hostname_norm, asset_type, role, ip_addresses, status, status_reason, note,
              row_version, updated_at, updated_by)
    ON asset TO p27_web;

GRANT SELECT ON asset_history TO p27_web;
GRANT INSERT (asset_id, change_type, before_value, after_value, reason, changed_by) ON asset_history TO p27_web;

GRANT SELECT ON asset_software TO p27_web;
GRANT INSERT (asset_id, product_id, mapping_status, vendor_raw, product_raw, category_code, version_raw, version_status,
              edition, build, patch, architecture, package_name, install_path, ports, cpe, purl, instance_key, status,
              check_enabled, exclude_reason, evidence, verified_on, verified_unknown, effective_source, note,
              created_by, updated_by)
    ON asset_software TO p27_web;
GRANT UPDATE (asset_id, product_id, mapping_status, vendor_raw, product_raw, category_code, version_raw, version_status,
              edition, build, patch, architecture, package_name, install_path, ports, cpe, purl, instance_key, status,
              check_enabled, exclude_reason, evidence, verified_on, verified_unknown, effective_source, note,
              row_version, updated_at, updated_by)
    ON asset_software TO p27_web;

GRANT SELECT ON asset_software_history TO p27_web;
GRANT INSERT (software_id, change_type, before_value, after_value, reason, source, changed_by)
    ON asset_software_history TO p27_web;
