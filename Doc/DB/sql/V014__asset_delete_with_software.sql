-- =====================================================================
-- V014 폐기 자산 삭제: 설치 제품 함께 삭제, 설치 제품 이력은 남김
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-03-02, SCR-08, §6.1(asset_software), D-063-3(일부 대체), D-066
-- 내용:
--   1. 설치 제품이 있는 자산은 폐기(RETIRED)로 바꾼 뒤 관리자가 삭제할 수 있다. 이때 설치 제품도 함께 지운다(D-066).
--   2. asset_software_history는 설치 제품을 지운 뒤에도 남아야 하므로 software_id의 FK를 없앤다
--      (asset_history·organization_history와 같은 방식).
--   3. 삭제도 설치 제품 이력에 남긴다: change_type에 DELETE를 더하고, DELETE일 때만 after_value를 비울 수 있다.
--   4. 웹 계정에 asset_software DELETE 권한을 준다(서비스가 폐기 자산 삭제에서만 쓴다).
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다. 적용된 V012는 바꾸지 않는다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 설치 제품 이력: FK 제거, 삭제 기록 허용
-- ---------------------------------------------------------------------
ALTER TABLE asset_software_history
    DROP CONSTRAINT asset_software_history_software_id_fkey;

ALTER TABLE asset_software_history
    ALTER COLUMN after_value DROP NOT NULL;

ALTER TABLE asset_software_history
    DROP CONSTRAINT ck_asset_software_history_type,
    ADD CONSTRAINT ck_asset_software_history_type CHECK (change_type IN ('CREATE', 'UPDATE', 'STATUS', 'MOVE', 'DELETE')),
    ADD CONSTRAINT ck_asset_software_history_after CHECK (after_value IS NOT NULL OR change_type = 'DELETE');

COMMENT ON TABLE asset_software_history IS '설치 제품 변경 이력(append-only). 폐기 자산 삭제로 설치 제품이 지워져도 남도록 FK를 두지 않는다(D-066)';
COMMENT ON COLUMN asset_software_history.change_type IS 'CREATE, UPDATE, STATUS, MOVE(논리 자산에서 이동), DELETE(폐기 자산 삭제와 함께 삭제)';

-- ---------------------------------------------------------------------
-- 2. 권한
-- ---------------------------------------------------------------------
GRANT DELETE ON asset_software TO p27_web;
