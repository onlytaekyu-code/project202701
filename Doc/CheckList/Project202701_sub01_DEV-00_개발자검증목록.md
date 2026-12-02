# Project202701 sub01 DEV-00 개발자 검증 목록

- 작성일: 2026-12-02
- 작성: Claude Code
- 대상: sub01 DEV-00 착수. 개발 DB(`project202701`)를 이전 계획 DB 없이 새로 구성(계정·DB·스키마), sub01 기준 migration V001~V002, 이전 계획 migration 보관, 이전 계획 메뉴·경로 정리(D-033)
- 관련: 결정 D-033~D-038 (`Doc/docs/decisions-claude.md`), `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`, `Doc/DB/Project202701_sub01_DB_데이터사전.md`
- 관련 시험: sub01 DEV-00 완료 기준(환경 확인표, 기존 빌드/실행 결과, migration 계획)

## 현재 상태

| 항목 | 상태 |
|---|---|
| AI 구현·소스 검토 | IMPLEMENTED (2026-12-02) |
| 단위 테스트 | 없음. 이번 변경은 DB 초기 구성·migration·화면 설정이라 단위 테스트 대상 업무 규칙이 없다 |
| 개발자 검증 | VERIFIED (2026-12-02 개발자 확인, A~E절 통과) |
| 별도 취약점 점검 | DEFERRED (개발 완료 후 필요 시 별도 승인) |

- 아래 항목은 개발자가 개발 DB와 개발 PC에서 수행한다. AI는 빌드·기동·DB 접속·migration 실행을 하지 않는다(CLAUDE.md §0).
- 결과는 항목 번호별로 통과/실패와 실패 시 오류 문구·로그를 전달한다. 실패 원인은 AI가 분석·수정한다.
- 역할별 권한 시험은 메뉴가 모두 만들어진 뒤 한 번에 한다(사용자 결정). 이 목록에 넣지 않았다.
- 같은 서버에 이전 계획의 `project202701` DB와 `p27_*` 계정이 있으면 B절 전에 필요한 백업 후 환경 명세 8절로 정리한다.

## A. 빌드

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| A1 | 루트 `clean package` (Eclipse m2e 또는 `.\mvnw.cmd clean package`) | 전 모듈 빌드 성공. web WAR, db-migration JAR 생성 | D-006 | 통과 (2026-12-02) |
| A2 | db-migration JAR 내용(`jar tf`) | `db/migration/`에 `V001__base_users_roles_audit.sql`, `V002__runtime_role_grants.sql` 두 개만 있음. 이전 계획 파일은 `db/migration-legacy/`에 있음 | D-038 | 통과 (2026-12-02) |
| A3 | Eclipse에서 실행할 경우 Project > Clean 후 `db-migration/target/classes/db/migration` 확인 | V001·V002 두 파일만 있음(이전 계획 V002~V011이 남아 있으면 새 DB에 적용되므로 실행하지 않음) | D-038 | 통과 (2026-12-02) |

## B. DB 초기 구성

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| B1 | `Doc/DB/sql/00_bootstrap.sql` 실행 (환경 명세 4.2) | 두 계정 비밀번호 입력 후 `초기 구성 완료: project202701 / app / p27_migration, p27_web` 출력 | D-008, D-038 | 통과 (2026-12-02) |
| B2 | 환경 명세 4.3 조회 | 두 계정 `rolsuper`·`rolcreatedb`·`rolcreaterole` = `f`, `rolcanlogin` = `t`. DB 소유자 `p27_migration`, `UTF8`, `p27_web=c`. `app` 소유자 `p27_migration`·`p27_web=U`. 두 계정 `search_path=app`, `TimeZone=UTC` | D-008 | 통과 (2026-12-02) |
| B3 | `SELECT rolname FROM pg_roles WHERE rolname LIKE 'p27%';` | `p27_migration`, `p27_web` 두 개만(수집기 계정 없음) | D-038 | 통과 (2026-12-02) |

## C. migration (db-migration)

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| C1 | 환경 명세 5절대로 실행 | V001·V002 적용 후 정상 종료 | D-036, D-038 | 통과 (2026-12-02) |
| C2 | C1을 한 번 더 실행 | 추가 적용 없이 정상 종료 | 재실행 안전 | 통과 (2026-12-02) |
| C3 | `SELECT installed_rank, version, description, success FROM app.flyway_schema_history ORDER BY 1;` | 1, 2 두 행, 모두 `success = t` | - | 통과 (2026-12-02) |

## D. 스키마·권한

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| D1 | `\dt app.*` | `app_settings`, `audit_logs`, `flyway_schema_history`, `roles`, `user_roles`, `users` 6개 | 데이터 사전 2절 | 통과 (2026-12-02) |
| D2 | `\d app.users` | `failed_login_count integer not null default 0`, `locked_until timestamptz` 포함, 제약 `ck_users_failed_login_count` 있음 | 데이터 사전 5절 | 통과 (2026-12-02) |
| D3 | `SELECT code, name, description FROM app.roles ORDER BY code;` | 4행. 설명이 sub01 §2.2 문구(예: OPERATOR "공지·점검 대상 등록, 추출 검토, 점검, 조치, 보고서") | V001 | 통과 (2026-12-02) |
| D4 | `SELECT proname, proconfig FROM pg_proc WHERE pronamespace = 'app'::regnamespace;` | `tg_reject_modification` 1건, `proconfig`에 `search_path=app, pg_temp` | V001 | 통과 (2026-12-02) |
| D5 | `SELECT table_name, privilege_type FROM information_schema.role_table_grants WHERE grantee = 'p27_web' ORDER BY 1, 2;` | `roles` SELECT, `users` SELECT, `user_roles` SELECT·DELETE, `app_settings` SELECT, `audit_logs` SELECT만(컬럼 단위 권한은 D6) | 데이터 사전 4절 | 통과 (2026-12-02) |
| D6 | `SELECT table_name, column_name, privilege_type FROM information_schema.column_privileges WHERE grantee = 'p27_web' AND privilege_type IN ('INSERT','UPDATE') ORDER BY 1, 3, 2;` | 데이터 사전 4절 표의 INSERT·UPDATE 컬럼과 같음(SELECT 권한 때문에 모든 컬럼이 SELECT로도 나오므로 INSERT·UPDATE만 비교) | 데이터 사전 4절 | 통과 (2026-12-02) |
| D7 | `p27_migration`으로 `UPDATE app.audit_logs SET actor_label = 'x';` (행이 있을 때, E1 이후) | `P27_APPEND_ONLY`로 거부 | V001 트리거 | 통과 (2026-12-02) |

## E. 기본 관리자·웹

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| E1 | `Doc/DB/sql/01_admin_user.sql`에 비밀번호를 적고 실행 (환경 명세 6절) | 확인 조회 2건, `enabled = t`, `role_code = ADMIN`, `hash_prefix = $2a$12$`. 파일은 비밀번호 없이 되돌림 | D-021 | 통과 (2026-12-02) |
| E2 | web 기동 (환경 명세 7절) | 기동 성공, 오류 로그 없음 | - | 통과 (2026-12-02) |
| E3 | `admin`, `system`으로 각각 로그인 | 로그인 성공, 홈 화면 표시 | - | 통과 (2026-12-02) |
| E4 | 로그인 후 왼쪽 메뉴 | 메뉴 항목 없이 "사용할 수 있는 메뉴가 아직 없습니다" 표시 | D-033-3 | 통과 (2026-12-02) |
| E5 | 헤더 | 실행 환경 배지만 있고 데이터 모드(MOCK/REAL) 배지 없음 | D-033-5 | 통과 (2026-12-02) |
| E6 | 홈 "화면 준비 상태" 카드 | "업무 화면은 개발 단계별로 추가되며, 사용할 수 있는 화면만 왼쪽 메뉴에 표시됩니다." | D-033-4 | 통과 (2026-12-02) |
| E7 | 주소창에 `/assets` 입력, 개발자 도구 콘솔에서 `fetch('/api/v1/assets').then(r => console.log(r.status))` | 둘 다 404 | D-033-2 | 통과 (2026-12-02) |
| E8 | 로그인 직후 `SELECT action, outcome, actor_label FROM app.audit_logs ORDER BY occurred_at DESC LIMIT 3;` | 로그인 감사(`LOGIN`/`SUCCESS`)가 기록됨 | D-024 | 통과 (2026-12-02) |

## F. 이번 범위에서 확인하지 않는 항목

| 항목 | 시점 |
|---|---|
| sub01 업무 테이블(공지 수신·매핑 등)과 메뉴 | DEV-01 |
| Apache POI 승인, 원본 파일 저장 위치 | DEV-01 착수 전 |
| 역할별 권한 시험 | 메뉴가 모두 만들어진 뒤 일괄 |
| 이전 계획 화면(`legacy-assets` 프로필) | 이 DB에는 해당 테이블이 없어 사용 불가. 보류 계획 재개 시 |

## G. 도구 사용 기록 (CLAUDE.md §13.4)

| 도구 | 상태 | 사용 내용 | 반영 파일 |
|---|---|---|---|
| SQL 파서 | USED | pglast 8.9(libpg_query)로 V001·V002, `00_bootstrap.sql`(psql 메타 명령 제외), `01_admin_user.sql`, PL/pgSQL 본문 문법 확인. DB 적용은 아님 | `db/migration/*`, `Doc/DB/sql/*` |
| jdtls-lsp / Context7 | N/A | Java 변경은 주석뿐(D-038에서 확인 장치 제거) | - |
| db-dev | DEVELOPER_ONLY | 새 DB가 아직 없어 조회하지 않음 | - |
| code-review | FALLBACK | 변경 diff 직접 검토(권한 목록을 이전 V008·V010과 대조, migration 위치, 문서 사본 일치) | 전체 |

## H. 결과 기록

| 날짜 | 수행자 | 범위 | 결과 요약 | 후속 조치 |
|---|---|---|---|---|
| 2026-12-02 | 박소명 | 전 범위 | 전 범위 점검 완료 | |

## 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-12-02 | 최초 작성 (sub01 DEV-00 IMPLEMENTED 시점, 별도 DB project202702 기준) |
| 2026-12-02 | 계정을 새로 만드는 방식으로 변경(D-037) |
| 2026-12-02 | 이전 계획 DB 없이 `project202701`을 새로 구성하는 기준으로 다시 작성(D-038): 프로필·대상 DB 확인 항목 삭제, B3을 계정 목록 확인으로 변경 |
| 2026-12-02 | 개발자 확인 결과 반영: A~E절 통과(H절 개발자 기록), 개발자 검증 상태 VERIFIED. 웹 기동 로그 오류 없음(경고 1건은 인증 처리기 직접 등록 안내로 WP-02-01부터 있던 정상 메시지). 처음 로그인 실패는 관리자 계정 비밀번호 불일치였고 DB에서 비밀번호를 다시 설정해 해결(코드 변경 없음) |
