-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V015__advisory_notice_classification.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.
-- =====================================================================
-- V015 공지 분류: 취약점 공지 / 안내(취약점 목록 미반영)
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 SCR-04, D-067, D-068
-- 내용:
--   1. classification: 판의 분류. VULNERABILITY(기본, 승인하면 취약점 목록에 반영)
--      또는 NOTICE(안내 사항: CVE·영향 제품을 취약점 목록에 넣지 않고 종결).
--   2. classification_reason: 안내로 분류한 사유. NOTICE일 때만 있고 NOTICE면 반드시 있다(1~1000자).
--   3. 안내 분류도 담당자가 검토 요청하고 관리자가 승인한다(진짜 취약점을 숨기지 않도록). 승인 전에는 되돌릴 수 있고,
--      승인 뒤에는 정정판(기본 VULNERABILITY)으로 취약점 공지로 바꾼다.
--   4. 기존 판은 모두 VULNERABILITY가 된다(기본값). 데이터 이전은 없다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

ALTER TABLE advisory_revision
    ADD COLUMN classification text NOT NULL DEFAULT 'VULNERABILITY',
    ADD COLUMN classification_reason text,
    ADD CONSTRAINT ck_advisory_revision_classification CHECK (
        (classification = 'VULNERABILITY' AND classification_reason IS NULL)
        OR (classification = 'NOTICE' AND classification_reason IS NOT NULL
            AND char_length(btrim(classification_reason)) BETWEEN 1 AND 1000));

COMMENT ON COLUMN advisory_revision.classification IS
    '판 분류: VULNERABILITY(승인하면 취약점 목록 반영), NOTICE(안내 사항, 취약점 목록 미반영 종결)';
COMMENT ON COLUMN advisory_revision.classification_reason IS '안내(NOTICE)로 분류한 사유. NOTICE일 때만 있음';

-- 웹 계정 권한: 담당자 분류 변경(초안에서만, 서비스가 상태를 확인)
GRANT UPDATE (classification, classification_reason) ON advisory_revision TO p27_web;
