-- Project202701 기본 관리자 계정 2개 생성 (역할: ADMIN, D-021)
--   로그인 ID system / 표시 이름 system
--   로그인 ID admin  / 표시 이름 admin
--
-- 실행: 개발자. project202701 DB에 관리자 계정 또는 p27_migration으로 접속해 실행한다(pgAdmin 가능).
--   db-migration 적용 후 1회(V001이 만든 users·user_roles·audit_logs를 쓴다. 보통 최신 migration까지 한 번에 적용한 뒤 실행).
-- 비밀번호: 아래 두 계정의 '초기비밀번호' 자리에 실제 비밀번호를 직접 적는다(각 72바이트 이하).
--   DB 안에서 BCrypt cost 12로 해시해 저장한다(D-020).
--   비밀번호를 적은 상태로 이 파일을 저장·커밋하지 않는다. 실행 후 pgAdmin Query History의 실행 기록도 지운다.
-- pgcrypto: 해시 생성에만 쓰고 같은 트랜잭션에서 제거한다. 이미 설치되어 있으면 CREATE에서 오류가 나고 전체가 취소된다.
--   PostgreSQL 13 이상에서 pgcrypto는 신뢰된 확장이라 p27_migration(DB 소유자)으로도 설치할 수 있다(D-054).
-- 같은 로그인 ID가 이미 있으면 오류가 나고 전체가 취소된다.
-- 이전 계획 DB용 원본: Doc/261202/DB/sql/01_admin_user.sql

BEGIN;

CREATE EXTENSION pgcrypto SCHEMA app;

INSERT INTO app.users (login_id, display_name, password_hash, enabled, password_changed_at)
VALUES ('system', 'system', app.crypt('초기비밀번호', app.gen_salt('bf', 12)), true, now()),
       ('admin',  'admin',  app.crypt('초기비밀번호',  app.gen_salt('bf', 12)), true, now());

INSERT INTO app.user_roles (user_id, role_code)
SELECT id, 'ADMIN' FROM app.users WHERE login_id IN ('system', 'admin');

INSERT INTO app.audit_logs (actor_label, action, object_type, object_id, outcome, detail)
SELECT 'SYSTEM', 'USER_CREATE', 'USER', id::text, 'SUCCESS', jsonb_build_object('loginId', login_id)
FROM app.users WHERE login_id IN ('system', 'admin')
UNION ALL
SELECT 'SYSTEM', 'USER_ROLE_GRANT', 'USER', id::text, 'SUCCESS', jsonb_build_object('roleCode', 'ADMIN')
FROM app.users WHERE login_id IN ('system', 'admin');

DROP EXTENSION pgcrypto;

COMMIT;

-- 확인: 2건, enabled = true, role_code = ADMIN, hash_prefix = $2a$12$ 이면 정상
SELECT u.login_id, u.display_name, u.enabled, r.role_code, left(u.password_hash, 7) AS hash_prefix
FROM app.users u
JOIN app.user_roles r ON r.user_id = u.id
WHERE u.login_id IN ('system', 'admin')
ORDER BY u.login_id;
