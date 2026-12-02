-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V011__create_request_keys.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V011 신규 등록 요청 키(중복 요청 방지), 자산 등록 시 활성 여부 지정
-- 관련: DEV-02 WP-02-02(자산), WP-02-03(제품), D-027, D-032, T-34, UI-03-A01, UI-03-F06, UI-03-F14, UI-16-A01
-- 내용:
--   1. assets, software_products에 create_request_key를 추가한다. 등록 요청의 요청 키를 저장하며 유일하다.
--   2. exposure_evidence(append-only)에 request_key를 추가한다. 노출 근거 1건이 등록 요청 1건이다.
--   3. p27_web에 세 컬럼의 INSERT 권한만 추가한다. UPDATE 권한은 주지 않는다(등록 후 바뀌지 않음).
--   기존 행은 NULL이다. NULL은 유일 제약에서 서로 겹치지 않는다.
--   4. p27_web에 assets의 active, deactivated_at, deactivated_reason INSERT 권한을 추가한다.
--      등록할 때 활성 여부를 정한다(UI-03-F06, D-032-4). 비활성 등록은 ck_assets_deactivation에 따라 사유·시각이 필요하다.
--      V008은 새 자산이 항상 활성으로 시작하도록 이 세 컬럼을 INSERT 목록에서 뺐다. UPDATE 권한은 V008 그대로다.
-- 동작(애플리케이션):
--   - 같은 요청 키로 다시 등록 요청이 오면 새로 만들지 않고 처음 만든 대상을 돌려준다.
--     다른 사용자가 같은 키를 쓰면 409(DUPLICATE_REQUEST)다.
--   - 형식은 ApiContract.REQUEST_KEY_REGEX(영문·숫자·'-'·'_' 8~128자)로 서버가 먼저 검사한다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

ALTER TABLE assets
    ADD COLUMN create_request_key text,
    ADD CONSTRAINT uq_assets_create_request_key UNIQUE (create_request_key),
    ADD CONSTRAINT ck_assets_create_request_key_len
        CHECK (create_request_key IS NULL OR char_length(create_request_key) BETWEEN 8 AND 128);

COMMENT ON COLUMN assets.create_request_key IS '등록 요청 키. 같은 키의 재요청은 같은 자산으로 처리(D-027, T-34)';

ALTER TABLE software_products
    ADD COLUMN create_request_key text,
    ADD CONSTRAINT uq_software_products_create_request_key UNIQUE (create_request_key),
    ADD CONSTRAINT ck_software_products_create_request_key_len
        CHECK (create_request_key IS NULL OR char_length(create_request_key) BETWEEN 8 AND 128);

COMMENT ON COLUMN software_products.create_request_key IS '등록 요청 키. 같은 키의 재요청은 같은 제품으로 처리(D-027, T-34)';

ALTER TABLE exposure_evidence
    ADD COLUMN request_key text,
    ADD CONSTRAINT uq_exposure_evidence_request_key UNIQUE (request_key),
    ADD CONSTRAINT ck_exposure_evidence_request_key_len
        CHECK (request_key IS NULL OR char_length(request_key) BETWEEN 8 AND 128);

COMMENT ON COLUMN exposure_evidence.request_key IS '기록 요청 키. 같은 키의 재요청은 같은 근거로 처리(D-032, T-34)';

GRANT INSERT (create_request_key) ON assets TO p27_web;
GRANT INSERT (create_request_key) ON software_products TO p27_web;
GRANT INSERT (request_key) ON exposure_evidence TO p27_web;
GRANT INSERT (active, deactivated_at, deactivated_reason) ON assets TO p27_web;
