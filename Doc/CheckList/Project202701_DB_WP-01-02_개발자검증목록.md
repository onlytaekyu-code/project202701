# Project202701 DEV-01 WP-01-02 개발자 검증 목록

- 작성일: 2026-11-30
- 작성: Claude Code
- 대상: DEV-01 WP-01-02 DB 권한·감사 및 공통 API (migration `V008`, common·persistence·web 공통 코드)
- 관련: 결정 D-008, D-011, D-013, D-017 (`Doc/docs/decisions-claude.md`), `Project202701_DB_데이터사전.md` 6절, `Project202701_DB_환경_및_계정_명세.md`
- 관련 시험: T-14, T-28, T-33, T-34 (이번 범위에서 확인 가능한 부분)

## 현재 상태

| 항목 | 상태 |
|---|---|
| AI 구현·소스 검토 | IMPLEMENTED (SQL 파서 검사, GRANT 컬럼 대조, enum-CHECK 값 대조, 독립 소스 검토 반영) |
| D-017 승인 | 승인 (2026-11-30). V008 적용 가능 |
| 개발자 검증 | VERIFIED: A~E 통과 (2026-11-30 개발자 보고, E5 보류). 결과 상세는 G절(개발자 기입). F절 항목은 DEV-02 이후로 이월 |
| 별도 취약점 점검 | DEFERRED (개발 완료 후 필요 시 별도 승인) |

- 아래 항목은 개발자가 승인된 개발 DB와 개발 PC에서 수행한다. AI는 빌드·기동·DB 접속·migration 실행을 하지 않는다(CLAUDE.md §0).
- 시험 데이터는 가상 값만 사용한다(예: 주소 `192.0.2.x`, 자산명 `DEV-TEST-01`).
- 결과는 항목 번호별로 통과/실패와 실패 시 오류 메시지를 전달한다. 실패 원인은 AI가 분석·수정하며, 적용된 migration은 수정하지 않고 새 migration으로 고친다.

## A. 사전 준비

| # | 확인 내용 | 기대 결과 | 결과 |
|---|---|---|---|
| A1 | D-017 승인 여부 | 승인됨 | 통과 (2026-11-30 승인) |
| A2 | 개발 DB 백업(`pg_dump`) | 백업 파일 생성 | |
| A3 | WP-01-01 검증목록 A·B·C 통과 상태 | V001~V007 적용 완료 | |
| A4 | Eclipse Maven Update(Alt+F5) | common·persistence·web 오류 표시 없음 | |

## B. 빌드·적용·기동

| # | 확인 내용 | 기대 결과 | 결과 |
|---|---|---|---|
| B1 | `.\mvnw.cmd -pl db-migration clean package` 후 `MIGRATION_DB_*`로 실행 (WP-01-01 B1과 같은 절차) | `... to version "008 - runtime role grants"`, `... to version "009 - function search path"` 순서로 적용, 정상 종료 | |
| B2 | `SELECT version, success FROM app.flyway_schema_history ORDER BY installed_rank;` | 001~009 9건 모두 `success = true` | |
| B3 | B1 재실행 | 추가 적용 없이 정상 종료 | |
| B4 | `.\mvnw.cmd -pl web -am clean package` | `BUILD SUCCESS` (common, persistence, web 순서로 빌드) | |
| B5 | web을 `WEB_DB_*`(`p27_web`)로 기동 | MyBatis Mapper 로딩 오류 없이 기동, 첫 화면 표시 | |
| B6 | 기동 로그 형식 | 로그 레벨 뒤에 traceId 자리 `[]`가 보임(예: `INFO [] 18112 ---`). 기동 로그와 DispatcherServlet 초기화 로그는 요청 필터 밖이라 항상 `[]`다. 값이 채워진 traceId는 요청 처리 중 로그가 남을 때만 보이며, 현재 정상 요청은 로그를 남기지 않는다 | |

- `-pl web -am`은 web이 의존하는 common, persistence를 함께 빌드한다. 저장소에 테스트 소스가 없으므로 test 단계는 실행할 테스트가 없다.

## C. 권한 조회 (p27_migration 또는 관리자 계정)

조회만 한다. 각 항목의 쿼리는 그대로 실행해도 데이터가 바뀌지 않는다.

| # | 확인 내용 | 기대 결과 | 결과 |
|---|---|---|---|
| C1 | 테이블 단위 권한: `SELECT grantee, privilege_type, count(*) FROM information_schema.role_table_grants WHERE table_schema = 'app' AND grantee IN ('p27_web','p27_collector') GROUP BY 1, 2 ORDER BY 1, 2;` | `p27_web`: SELECT 40, DELETE 3, INSERT 1. `p27_collector`: SELECT 21. UPDATE·TRUNCATE·REFERENCES·TRIGGER 없음 (나머지 INSERT/UPDATE와 수집기의 `assets`·`asset_endpoints` SELECT는 컬럼 단위라 `information_schema.column_privileges`에 나온다). `p27_migration`으로 조회한다 | |
| C2 | DELETE 대상: `SELECT grantee, table_name FROM information_schema.role_table_grants WHERE table_schema = 'app' AND grantee IN ('p27_web','p27_collector') AND privilege_type = 'DELETE' ORDER BY 1, 2;` | 3행만 나옴: `p27_web`의 `rule_set_members`, `saved_filters`, `user_roles`. `p27_collector` 행은 없음 | |
| C3 | 함수 권한: `SELECT has_function_privilege('p27_web', 'app.request_scan_job_cancel(uuid)', 'EXECUTE'), has_function_privilege('p27_collector', 'app.request_scan_job_cancel(uuid)', 'EXECUTE'), has_function_privilege('p27_web', 'app.assert_run_writable(uuid)', 'EXECUTE'), has_function_privilege('p27_collector', 'app.assert_run_writable(uuid)', 'EXECUTE');` | `t, f, f, t` | |
| C4 | Flyway 이력 접근: `SELECT has_table_privilege('p27_web', 'app.flyway_schema_history', 'SELECT'), has_table_privilege('p27_collector', 'app.flyway_schema_history', 'SELECT');` | `f, f` | |
| C5 | 컬럼 단위 예시: `SELECT has_column_privilege('p27_web', 'app.audit_logs', 'occurred_at', 'INSERT'), has_column_privilege('p27_collector', 'app.assets', 'owner_name', 'SELECT'), has_column_privilege('p27_collector', 'app.assets', 'address', 'SELECT');` | `f, f, t` | |

## D. 권한 동작 (T-28)

### 수행 방법

런타임 계정으로 직접 접속하면 다른 세션의 미확정 데이터를 볼 수 없고, 작업·관측 같은 append-only 행은 나중에 지울 수 없다. 그래서 **관리자(슈퍼유저) 계정 한 세션 안에서 역할을 바꿔 가며 수행하고 마지막에 ROLLBACK**한다.

1. `BEGIN;`
2. 준비 데이터(가상 자산·endpoint·작업 등)는 `SET LOCAL ROLE p27_migration;`으로 넣는다.
3. 확인할 계정으로 `SET LOCAL ROLE p27_web;` 또는 `SET LOCAL ROLE p27_collector;`
4. 거부가 기대되는 문장은 앞에 `SAVEPOINT s;`, 오류 확인 후 `ROLLBACK TO SAVEPOINT s;` (오류가 나면 트랜잭션 전체가 중단되므로)
5. 끝나면 `ROLLBACK;` (데이터가 남지 않는다)

- 권한 거부는 SQLSTATE `42501`(`permission denied for table ...` 또는 `... for column ...`)이 정상이다.
- 트리거 거부는 SQLSTATE `55000`과 `P27_*` 메시지다(WP-01-01과 같음).

### p27_web

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| D1 | `observations`, `os_observations`, `evidence`, `change_events`, `scan_runs`에 INSERT/UPDATE/DELETE | `42501` 거부 | T-28 | |
| D2 | `latest_os`, `latest_installation` UPDATE | `42501` 거부 | T-28 | |
| D3 | `scan_jobs` UPDATE(예: `status = 'SUCCESS'`) | `42501` 거부 | T-28 | |
| D4 | `scan_jobs` INSERT에 `status` 또는 `lease_token` 컬럼 포함 | `42501` 거부 | T-28 | |
| D5 | `scan_jobs` INSERT(요청 컬럼만) | **허용**, `status = PENDING` | §8.2 | |
| D6 | `SELECT app.request_scan_job_cancel(<PENDING 작업 id>);` | `CANCELLED` 반환, 작업 `status = CANCELLED`, `finished_at` 설정 | §8.2 | |
| D7 | 같은 함수를 RUNNING 작업에 실행 | `CANCEL_REQUESTED`, `cancel_requested = true`, 상태는 RUNNING 유지 | §8.2 | |
| D8 | 같은 함수를 종료 작업과 없는 id에 실행 | 종료 작업은 `NOT_CANCELLABLE`(변경 없음), 없는 id는 NULL | §8.2 | |
| D9 | `audit_logs` INSERT에 `occurred_at` 포함 / 포함하지 않음 | 포함하면 `42501`, 포함하지 않으면 **허용** | T-14 | |
| D10 | `audit_logs` UPDATE/DELETE | `42501` 거부 (권한 없음) | T-14 | |
| D11 | `assets` DELETE | `42501` 거부 (비활성화로만 관리) | — | |
| D12 | `detection_rule_versions` INSERT에 `state = 'ACTIVE'` 포함 | `42501` 거부 (새 버전은 DRAFT로만 생성) | T-13 | |
| D13 | `rule_set_members` INSERT (DRAFT 묶음) | **허용** (트리거의 `rule_sets` FOR SHARE 잠금 포함) | — | |
| D14 | `os_overrides` 해제(`active = false`, `deactivated_at/by`, `revision + 1`) | **허용** | T-22 | |
| D15 | 임의 테이블 TRUNCATE, `CREATE TABLE app.x (...)` | `42501` 거부 | — | |

### p27_collector

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| D16 | `os_overrides`, `installation_overrides`, `override_events` INSERT/UPDATE | `42501` 거부 | T-28 | |
| D17 | `SELECT owner_name FROM app.assets` / `SELECT id, address FROM app.assets` | 첫 문장 `42501`, 둘째 **허용** | — | |
| D18 | `reconciliation_events` INSERT에 `actor`·`reason` 포함 / 포함하지 않은 STATE_CHANGED | 포함하면 `42501`, STATE_CHANGED는 **허용** | T-21 | |
| D19 | `scan_jobs` UPDATE `cancel_requested` 또는 `request_key` | `42501` 거부 | — | |
| D20 | claim 흐름: `scan_jobs` PENDING → RUNNING(worker_id, lease_token, lease_until, started_at, attempt 설정) | **허용** | T-10 | |
| D21 | D20 작업에 같은 token으로 `scan_runs` INSERT 후 `observations` INSERT | **허용** (fencing 트리거가 수집기 권한으로 정상 동작) | T-11 | |
| D22 | `audit_logs` INSERT(허용 컬럼) / SELECT | INSERT **허용**, SELECT `42501` | T-14 | |
| D23 | `security_issues`, `assessments`, `import_batches` SELECT | `42501` 거부 | — | |

## E. 웹 공통 오류 계약 (현재 확인 가능한 범위)

API 컨트롤러는 DEV-02부터 생긴다. 지금은 컨트롤러 밖 오류 경로만 확인한다. 브라우저 개발자 도구 또는 `curl -i`로 확인한다.

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| E1 | `GET /api/v1/no-such-path` | 404, `Content-Type: application/json`, 본문 `{"code":"NOT_FOUND","message":"...","fieldErrors":[],"traceId":"..."}` | §12.1 | |
| E2 | E1 응답 헤더 | `X-Trace-Id`가 본문 traceId와 같음, `Cache-Control: no-store` | — | |
| E3 | 요청 헤더 `X-Trace-Id: test-value`를 넣고 E1 재요청 | 응답 traceId는 서버가 만든 32자리 16진수(보낸 값 아님) | — | |
| E4 | 브라우저로 `/no-such-page` | 404 공통 오류 화면(상태 코드, 안내 문구, trace ID). 스택 트레이스·경로·예외 내용 없음 | T-33 | |
| E5 | (보류) 서버 로그의 traceId 값 | 404 등 4xx는 서버 로그를 남기지 않으므로 지금은 확인할 수 없다. 5xx 오류나 DEV-02 업무 로그(감사 실패 등)가 생기면 그 로그 줄의 traceId가 응답의 traceId와 같은지 확인한다 | — | DEV-02 이후 |
| E6 | 첫 화면(`/`) | 기존처럼 정상 표시 (회귀 없음) | T-32 | |

## F. 이번 범위에서 확인하지 않는 항목

| 항목 | 확인 시점 |
|---|---|
| 400 `fieldErrors`, 401/403, 409(revision·상태), 같은 requestKey 중복 요청(T-34) | DEV-02 첫 API 구현 후 |
| 감사 서비스 실제 기록(같은 트랜잭션 롤백, 실패·거부 별도 기록) | DEV-02 로그인·자산 등록 구현 후 |
| 429 요청 제한 | 제한 기준 결정 후(D-017 남는 미결정) |
| 감사 조회·마스킹 화면(UI-19, T-14) | DEV-08 WP-08-04 |
| 수집기 실제 claim·fencing 코드, 수집기 감사 기록(AuditService) 호출 | DEV-03 WP-03-01 |
| 인증·인가 예외(401/403) 전용 처리 | WP-02-01 인증 방식 확정 후 (현재는 BusinessException으로만 401/403 응답) |
| 별도 취약점 점검 | DEFERRED |

## G. 결과 기록

| 날짜 | 수행자 | 범위 | 결과 요약 | 후속 조치 |
|---|---|---|---|---|
| 2026-11-30 | 박소명 | A, B, C | 전 항목 통과 | D 점검 중 결함 발견으로 보류 |
| 2026-11-30 | 박소명 | D, E | 전 항목 통과 | |
| | | | | |

## H. 도구 사용 기록 (CLAUDE.md §13.4)

- 2026-12-01 Claude Code 세션 기록(2026-11-30)을 근거로 사후 정리했다. 도구 결과는 실행 시험이 아니며 권한·오류 계약 결과는 A~E절의 개발자 보고가 근거다.

| 도구 | 상태 | 사용 내용·근거 | 반영 파일 |
|---|---|---|---|
| Context7 | USED | PostgreSQL 문서: 컬럼 단위 GRANT, `FOR SHARE`·트리거 실행에 필요한 권한, `SECURITY DEFINER` 함수의 `search_path` 고정, `ALTER DEFAULT PRIVILEGES`. MyBatis·mybatis-spring-boot 문서: `BaseTypeHandler`, `type-handlers-package`, `default-statement-timeout`, record 파라미터. Spring Boot 4.0 문서: 사용자 정의 `ErrorController`, `spring.web.error.*` 키 변경, Jackson 3 `fail-on-unknown-properties`, MDC 로그 패턴, `FilterRegistrationBean`. Spring Framework 문서: `HandlerMethodValidationException` | `V008`, `V009`, `JsonbTypeHandler`, `PersistenceConfiguration`, `AppErrorController`, `ApiExceptionHandler`, `TraceIdFilter`, `WebSupportConfiguration`, web `application.properties` |
| security-guidance | USED | 턴 종료 시 자동 검토 훅이 실행됐다(세션 기록). §8~9 방어(`#{}` 바인딩, 컬럼 단위 권한, 오류 상세 비노출, 서버 생성 traceId, 계약 외 필드 거부)는 코드에 직접 반영했다. 개별 지적 내역은 따로 보존하지 않았다. 경고가 없다는 것은 취약점이 없다는 뜻이 아니며, 별도 점검은 DEFERRED | 위 반영 파일과 같음 |
| code-review | USED (feature-dev:code-reviewer 하위 에이전트) | WP-01-02 변경 전체 독립 검토, 지적 반영 | common·persistence·web 변경 파일, `V008` |
| jdtls-lsp | FALLBACK | LSP 호출 기록 없음. 타입·import·호출부는 소스 직접 읽기와 검색으로 대조 | — |
| db-dev 자료 | DEVELOPER_ONLY | AI DB 접속 없음. GRANT·권한 거부 결과는 개발자 보고(C·D절)로 대조 | — |
| GitHub | UNAVAILABLE → FALLBACK | 플러그인 토큰 미설정. 로컬 git 읽기로 대체 | — |

## 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-11-30 | 최초 작성 (WP-01-02 IMPLEMENTED 시점, D-017 승인 대기) |
| 2026-11-30 | D-017 승인 반영 (A1) |
| 2026-11-30 | B6 기대 결과 정정(정상 요청은 로그를 남기지 않아 `[]`만 보이는 것이 정상), E5는 DEV-02 이후로 보류 |
| 2026-11-30 | D 확인 중 함수 search_path 결함 발견(관리자 계정에서 트리거가 42P01) → V009 추가, B1·B2 기대 결과 갱신 |
| 2026-11-30 | A~E 통과(개발자 보고), 상태 VERIFIED |
| 2026-12-01 | H절 도구 사용 기록 추가 |


