-- =====================================================================
-- V013 공통코드 관리: product_category 관리 컬럼, code_history
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-03-03, SCR-17(공통코드 탭), §6.1(product_category), D-047-10, D-063-7·12
-- 내용:
--   1. product_category(V006)에 예약 여부·row_version·변경자 컬럼을 더한다. OS는 자산 OS를 설치 제품으로 저장하는 규칙
--      (D-063-7)이 쓰므로 예약 코드로 둔다(비활성 불가). 코드 값은 바꾸지 않는다(UPDATE 권한 없음).
--   2. code_history: 공통코드(제품 분류, 자산 유형) 변경 이력(append-only). 코드 삭제는 없다(D-063-12).
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다. 적용된 V006은 바꾸지 않는다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 제품 분류 관리 컬럼
-- ---------------------------------------------------------------------
ALTER TABLE product_category
    ADD COLUMN reserved    boolean NOT NULL DEFAULT false,
    ADD COLUMN row_version integer NOT NULL DEFAULT 0,
    ADD COLUMN updated_at  timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN updated_by  uuid REFERENCES users (id),
    ADD CONSTRAINT ck_product_category_reserved CHECK (NOT reserved OR active),
    ADD CONSTRAINT ck_product_category_row_version CHECK (row_version >= 0);

UPDATE product_category SET reserved = true WHERE code = 'OS';

COMMENT ON COLUMN product_category.reserved IS '업무 규칙이 쓰는 예약 코드(OS: 자산 OS, D-063-7). 비활성 불가';
COMMENT ON COLUMN product_category.active IS '사용 여부. 비활성 코드는 기존 데이터에 그대로 두고 신규 선택 목록에서만 뺀다(D-063-12)';

-- ---------------------------------------------------------------------
-- 2. 공통코드 변경 이력(append-only)
-- ---------------------------------------------------------------------
CREATE TABLE code_history (
    id           uuid PRIMARY KEY DEFAULT gen_uuid_v7(),
    code_group   text NOT NULL,
    code         text NOT NULL,
    change_type  text NOT NULL,
    before_value jsonb,
    after_value  jsonb NOT NULL,
    changed_by   uuid NOT NULL REFERENCES users (id),
    changed_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_code_history_group CHECK (code_group IN ('PRODUCT_CATEGORY', 'ASSET_TYPE')),
    CONSTRAINT ck_code_history_code CHECK (code ~ '^[A-Z][A-Z0-9_]{1,31}$'),
    CONSTRAINT ck_code_history_type CHECK (change_type IN ('CREATE', 'UPDATE', 'STATUS')),
    CONSTRAINT ck_code_history_size CHECK (
        coalesce(pg_column_size(before_value), 0) <= 4096 AND pg_column_size(after_value) <= 4096)
);

COMMENT ON TABLE code_history IS '공통코드(제품 분류·자산 유형) 변경 이력(append-only, D-063-12)';

CREATE INDEX ix_code_history_code ON code_history (code_group, code, changed_at);

CREATE TRIGGER tr_code_history_append_only
    BEFORE UPDATE OR DELETE ON code_history
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_code_history_no_truncate
    BEFORE TRUNCATE ON code_history
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();

-- ---------------------------------------------------------------------
-- 3. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT INSERT (code, label, sort_order, updated_by) ON product_category TO p27_web;
GRANT UPDATE (label, active, sort_order, row_version, updated_at, updated_by) ON product_category TO p27_web;

GRANT SELECT ON code_history TO p27_web;
GRANT INSERT (code_group, code, change_type, before_value, after_value, changed_by) ON code_history TO p27_web;
