-- =====================================================================
-- V010 제품 등록 요청에 등록할 표준 제품 정보: product_request 제안 컬럼
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 SCR-04(편집 탭 등록 요청), SCR-17(표준 제품), §6.1(product_master), D-047-6, D-052-7, D-057
-- 내용: 작업자가 등록 요청할 때 표준 제품 필수 정보(제조사명·제품명·분류·버전 비교 방식·생략 자리 처리)와
--       선택 정보(CPE·PURL)를 함께 적는다. 관리자가 요청을 승인하면 이 값(관리자가 고친 값)으로 표준 제품을
--       바로 등록한다. 형식 검사는 product_master와 같다(V006). V010 전 요청은 제안 값이 모두 NULL이다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

ALTER TABLE product_request
    ADD COLUMN vendor_name       text,
    ADD COLUMN product_name      text,
    ADD COLUMN category_code     text REFERENCES product_category (code),
    ADD COLUMN version_scheme    text,
    ADD COLUMN omitted_component text,
    ADD COLUMN cpe               text,
    ADD COLUMN purl              text,
    -- 제안 값은 모두 없거나(V010 전 요청), 표준 제품 필수 값을 모두 갖춘다. NULL이 섞여 CHECK를 통과하지 않게
    -- 필수 값은 IS NOT NULL로 명시한다.
    ADD CONSTRAINT ck_product_request_proposal CHECK (
        (vendor_name IS NULL AND product_name IS NULL AND category_code IS NULL AND version_scheme IS NULL
            AND omitted_component IS NULL AND cpe IS NULL AND purl IS NULL)
        OR (vendor_name IS NOT NULL AND product_name IS NOT NULL AND category_code IS NOT NULL
            AND version_scheme IS NOT NULL
            AND char_length(vendor_name) BETWEEN 1 AND 200 AND char_length(product_name) BETWEEN 1 AND 200
            AND version_scheme IN ('NUMERIC_DOTTED', 'VENDOR_DEFINED', 'UNSUPPORTED')
            AND ((version_scheme = 'NUMERIC_DOTTED' AND omitted_component IN ('ZERO_FILL', 'AS_WRITTEN'))
                OR (version_scheme <> 'NUMERIC_DOTTED' AND omitted_component IS NULL))
            AND (cpe IS NULL OR (char_length(cpe) <= 500 AND cpe ~ '^cpe:2\.3:[aho*-]:'))
            AND (purl IS NULL OR (char_length(purl) <= 500 AND purl ~ '^pkg:[a-z0-9.+-]+/'))));

COMMENT ON TABLE product_request IS '작업자의 표준 제품 등록 요청(D-047-6, D-057). 관리자가 승인(제안 값으로 표준 제품 등록 또는 기존 제품 연결)하거나 반려(사유 필수)';
COMMENT ON COLUMN product_request.vendor_name IS '등록할 표준 제품 제조사명(요청자 입력, V010 전 요청은 NULL)';
COMMENT ON COLUMN product_request.product_name IS '등록할 표준 제품 제품명';
COMMENT ON COLUMN product_request.category_code IS '등록할 표준 제품 분류';
COMMENT ON COLUMN product_request.version_scheme IS '등록할 표준 제품 버전 비교 방식(NUMERIC_DOTTED, VENDOR_DEFINED, UNSUPPORTED)';
COMMENT ON COLUMN product_request.omitted_component IS '숫자 점 형식의 생략 자리 처리(ZERO_FILL, AS_WRITTEN)';
COMMENT ON COLUMN product_request.cpe IS 'CPE 2.3(선택, 형식만 검사)';
COMMENT ON COLUMN product_request.purl IS 'PURL(선택, 형식만 검사)';

GRANT INSERT (vendor_name, product_name, category_code, version_scheme, omitted_component, cpe, purl)
    ON product_request TO p27_web;
