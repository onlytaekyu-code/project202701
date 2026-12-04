-- =====================================================================
-- V009 저장한 양식 이름: import_mapping.template_name
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-02-04-02, SCR-17 헤더 매핑 탭(양식명·헤더 fingerprint), §6.1(import_mapping), TC-02, D-052-8
-- 내용: 관리자가 저장한 양식(헤더 지문별 매핑 버전)에 이름을 붙인다. 매핑 수정은 지금처럼 업로드 매핑 화면에서 하고
--       저장하면 새 버전이 생긴다. 설정 화면은 이름 붙이기, 사용 중지, 이전 버전 다시 사용만 한다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

ALTER TABLE import_mapping
    ADD COLUMN template_name text,
    ADD CONSTRAINT ck_import_mapping_template_name CHECK (
        template_name IS NULL OR char_length(template_name) BETWEEN 1 AND 100);

COMMENT ON COLUMN import_mapping.template_name IS '양식 이름(관리자 입력, 선택). 버전마다 따로 둔다';

GRANT UPDATE (template_name) ON import_mapping TO p27_web;
