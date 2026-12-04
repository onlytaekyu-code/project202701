-- =====================================================================
-- V008 정정판과 규칙 효력 종료: advisory_revision 정정 컬럼·판 상태 제약, affected_product 효력 종료 컬럼
-- 대상 DB: project202701 (sub01)
-- 관련: sub01 DEV-02-03, SCR-05, §4.4(정정 시 기존 승인본 보존), §6.1, TC-05, D-047-1, D-052(2·4번)
-- 내용:
--   1. 정정판: SCR-05 [수정 후보 생성]이 승인판을 복사해 다음 판(DRAFT)을 만든다(D-052-2). 정정판은 새 수신 행이 없으므로
--      receipt_id가 비고 based_on_revision_id(복사한 승인판)를 둔다. 1판은 지금처럼 수신 행 1건을 근거로 한다.
--      정정판을 승인하면 이전 승인판은 SUPERSEDED(효력 종료)가 되며 과거 점검 결과는 바뀌지 않는다.
--   2. 판 상태 제약: 공지마다 진행 중인 판(DRAFT·REVIEW_REQUIRED·DEFERRED)은 하나, 승인판(APPROVED)도 하나다.
--   3. 규칙 효력 종료(D-052-4): 관리자가 사유와 함께 영향 제품 행의 효력을 끝낸다. 삭제하지 않는다.
-- 기존 데이터: V005 이후의 판은 모두 1판(수신 행 있음)이고 공지마다 판이 하나라 새 제약을 만족한다.
-- 주의: 적용된 이후에는 이 파일을 수정하지 않는다. 변경은 새 migration으로 추가한다.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 정정판
-- ---------------------------------------------------------------------
ALTER TABLE advisory_revision
    ALTER COLUMN receipt_id DROP NOT NULL,
    ADD COLUMN based_on_revision_id uuid REFERENCES advisory_revision (id),
    ADD CONSTRAINT ck_advisory_revision_basis CHECK (
        (rev_no = 1 AND receipt_id IS NOT NULL AND based_on_revision_id IS NULL)
        OR (rev_no > 1 AND receipt_id IS NULL AND based_on_revision_id IS NOT NULL));

COMMENT ON COLUMN advisory_revision.receipt_id IS '1판의 원문(수신 행). 한 수신 행은 한 판에만 쓴다. 정정판은 NULL(원문은 공지의 처음 수신 행)';
COMMENT ON COLUMN advisory_revision.based_on_revision_id IS '정정판이 복사한 승인판(D-052-2)';

-- ---------------------------------------------------------------------
-- 2. 판 상태 제약
-- ---------------------------------------------------------------------
CREATE UNIQUE INDEX uq_advisory_revision_open ON advisory_revision (advisory_id)
    WHERE status IN ('DRAFT', 'REVIEW_REQUIRED', 'DEFERRED');
CREATE UNIQUE INDEX uq_advisory_revision_approved ON advisory_revision (advisory_id)
    WHERE status = 'APPROVED';

-- ---------------------------------------------------------------------
-- 3. 규칙 효력 종료
-- ---------------------------------------------------------------------
ALTER TABLE affected_product
    ADD COLUMN retired_at     timestamptz,
    ADD COLUMN retired_by     uuid REFERENCES users (id),
    ADD COLUMN retired_reason text,
    ADD CONSTRAINT ck_affected_product_retired CHECK (
        (retired_at IS NULL AND retired_by IS NULL AND retired_reason IS NULL)
        OR (retired_at IS NOT NULL AND retired_by IS NOT NULL AND char_length(retired_reason) BETWEEN 1 AND 1000));

COMMENT ON COLUMN affected_product.retired_at IS '효력 종료 시각. 종료한 행은 판정에 쓰지 않으며 삭제하지 않는다(SCR-05, D-052-4)';

-- ---------------------------------------------------------------------
-- 4. 웹 계정 권한
-- ---------------------------------------------------------------------
GRANT INSERT (based_on_revision_id) ON advisory_revision TO p27_web;
GRANT UPDATE (retired_at, retired_by, retired_reason) ON affected_product TO p27_web;
