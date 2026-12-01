# Project202701 DEV-01 WP-01-01 개발자 검증 목록

- 작성일: 2026-11-30
- 작성: Claude Code
- 대상: DEV-01 WP-01-01 DB 물리설계 및 불변 데이터 (migration `V001`~`V007`)
- 관련: 결정 D-011, D-012, D-013, D-015, D-016, D-018 (`Doc/docs/decisions-claude.md`), `Project202701_DB_데이터사전.md`, `Project202701_DB_ERD.md`, `Project202701_DB_환경_및_계정_명세.md`
- 관련 시험: T-01, T-11, T-13, T-14, T-16, T-19, T-21, T-29, T-31, T-32, T-34 (DB 제약 범위)

## 현재 상태

| 항목 | 상태 |
|---|---|
| AI 구현·소스 검토 | IMPLEMENTED (SQL 문법 파서 검사 통과, 독립 소스 검토 지적 7건 반영) |
| 개발자 검증 | VERIFIED: A·B·C·D 통과 (2026-11-30 개발자 보고, D 수행 중 발견한 함수 search_path 결함은 V009로 수정). 결과 상세는 F절(개발자 기입) |
| 별도 취약점 점검 | DEFERRED (개발 완료 후 필요 시 별도 승인) |

- 아래 항목은 개발자가 승인된 개발 DB에서 수행한다. AI는 DB 접속·migration 실행을 하지 않는다(CLAUDE.md §0).
- 시험 데이터는 가상 값만 사용한다(예: 주소 `192.0.2.x`, 자산명 `DEV-TEST-01`). 운영 실데이터를 넣지 않는다(CLAUDE.md §4-8).
- 결과는 항목 번호별로 통과/실패와 실패 시 오류 메시지를 전달한다. 실패 원인은 AI가 분석·수정하며, 이미 적용된 migration은 수정하지 않고 새 migration으로 고친다.

## A. 사전 준비

| # | 확인 내용 | 기대 결과 | 결과 |
|---|---|---|---|
| A1 | `SELECT version();`, `SELECT uuidv7();` | PostgreSQL 18, UUID 반환 | 통과 (2026-11-30) |
| A2 | 개발 DB 백업(`pg_dump`) | 백업 파일 생성 | 통과 (2026-11-30) |
| A3 | Eclipse Maven Update(Alt+F5) 후 web `dependency:tree` | `hibernate-validator` 9.0.3.Final 해석 (D-013) | 통과 (2026-11-30) |

## B. migration 적용 (T-32)

| # | 확인 내용 | 기대 결과 | 결과 |
|---|---|---|---|
| B1 | db-migration 빌드 후 `MIGRATION_DB_*`(`p27_migration`)로 실행 | V001~V007 순서대로 적용, 정상 종료 | 통과 (2026-11-30) |
| B2 | `SELECT version, description, success FROM app.flyway_schema_history ORDER BY installed_rank;` | 001~007 7건 모두 `success = true` | 통과 (2026-11-30) |
| B3 | B1을 한 번 더 실행 | 추가 적용 없이 정상 종료(재실행 안전) | 통과 (2026-11-30) |
| B4 | (권장) 빈 DB에서 처음부터: 명세 6절 정리 → `Doc/DB/sql/00_bootstrap.sql` → db-migration | V001~V007 적용 성공 | 통과 (2026-11-30) |
| B5 | web을 `WEB_DB_*`(`p27_web`)로 기동 | 기존처럼 첫 화면 표시(회귀 없음) | 통과 (2026-11-30) |

- `Doc/DB/sql/V001~V007` 사본은 직접 실행하지 않는다. 적용은 db-migration으로만 한다.

## C. 스키마 확인

| # | 확인 내용 | 기대 결과 | 결과 |
|---|---|---|---|
| C1 | `SELECT count(*) FROM information_schema.tables WHERE table_schema = 'app' AND table_type = 'BASE TABLE';` | 41 (업무 테이블 40 + `flyway_schema_history`) | 통과 (2026-11-30) |
| C2 | `SELECT code FROM app.roles ORDER BY code;` | ADMIN, AUDITOR, OPERATOR, VIEWER | 통과 (2026-11-30) |
| C3 | `public` 스키마 객체 확인(`\dt public.*`) | 업무 테이블 없음 | 통과 (2026-11-30) |

## D. 제약·트리거 동작

- `p27_migration`으로 접속하여 `BEGIN; … ROLLBACK;` 안에서 수행하면 데이터가 남지 않는다.
- 런타임 계정(`p27_web`, `p27_collector`)은 V008 전까지 테이블 권한이 없으므로 이 단계에서는 사용하지 않는다.
- "거부"는 오류 발생이 정상이다. 트리거 오류는 SQLSTATE `55000`과 `P27_*` 메시지 접두어로 확인한다(데이터 사전 3절).

| # | 대상 | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|---|
| D1 | append-only | `audit_logs`·`observations`·`override_events` 등에 UPDATE/DELETE/TRUNCATE | `P27_APPEND_ONLY`로 거부 | T-14 | |
| D2 | 자산 | 허용 외 `env`/`os_family` 입력 | CHECK 위반 거부 | — | |
| D3 | 자산 | `active = false`인데 `deactivated_reason` 없음 | CHECK 위반 거부 | — | |
| D4 | 자산·이슈·판단 | `owner_name`에 제어문자·앞뒤 공백 | CHECK 위반 거부 | D-015 | |
| D5 | endpoint | LINUX 자산에 `enabled = true`인 `WINRM_HTTPS` | CHECK 위반 거부 | — | |
| D6 | endpoint | 한 자산에 활성 endpoint 2개 | 유일 인덱스 위반 거부 | — | |
| D7 | endpoint | 활성 SSH endpoint가 있는 LINUX 자산을 WINDOWS로 변경 | 거부(먼저 endpoint 비활성화 필요) | UI-03-F03 | |
| D8 | 설치 | 같은 자산·제품에 서로 다른 `locator_key` 2건 | **허용**(별도 인스턴스) | T-01 | |
| D9 | 설치 | 같은 (자산, 제품, `locator_key`) 중복 | 유일 제약 위반 거부 | T-01 | |
| D10 | 작업 큐 | 같은 자산에 활성 작업(PENDING/RUNNING/RETRY_PENDING) 2개 | 유일 인덱스 위반 거부 | §8.2 | |
| D11 | 작업 큐 | 같은 `request_key`로 작업 2건 | 유일 제약 위반 거부 | T-34 | |
| D12 | 작업 큐 | PENDING → SUCCESS 직접 전이 | `P27_JOB_STATE` 거부 | §8.2 | |
| D13 | 작업 큐 | 종료(SUCCESS 등)된 작업 수정 | `P27_JOB_IMMUTABLE` 거부 | T-28 일부 | |
| D14 | 작업 큐 | `job_type = DEEP` 작업 생성 | CHECK 위반 거부 | D-012 | |
| D15 | 작업 큐 | 다른 자산의 endpoint를 지정한 작업 | FK 위반 거부 | — | |
| D16 | fencing | 작업의 현재 `lease_token`과 다른 token으로 `scan_runs` 생성 | `P27_LEASE_LOST` 거부 | T-11 | |
| D17 | fencing | 작업 `lease_token` 변경(재할당) 후 이전 실행에 관측 삽입 | `P27_LEASE_LOST` 거부 | T-11 | |
| D18 | fencing | `outcome`이 확정된 실행에 관측 삽입 | `P27_RUN_CLOSED` 거부 | T-11 | |
| D19 | fencing | 실행 작업의 자산과 다른 자산의 관측·변경 이벤트 삽입 | `P27_RUN_ASSET_MISMATCH` 거부 | — | |
| D20 | fencing | 작업은 MOCK인데 실행은 REAL | `P27_RUN_MISMATCH` 거부 | T-29 | |
| D21 | fencing | lease를 잃은 실행을 `outcome = ABANDONED`로 종료 | **허용** | T-11 | |
| D22 | 보정 | 같은 필드에 활성 보정 2개 | 유일 인덱스 위반 거부 | T-19 | |
| D23 | 보정 | 활성 보정의 `manual_value`·`reason` 수정 | `P27_OVERRIDE_IMMUTABLE` 거부 | T-19 | |
| D24 | 보정 | 해제(`active = false`, `deactivated_at/by` 설정, `revision + 1`) | **허용** | T-22 | |
| D25 | 보정 | 해제된 보정을 다시 `active = true` | `P27_OVERRIDE_IMMUTABLE` 거부 | — | |
| D26 | 규칙 | VALIDATED 이후 `rule_body` 수정 | `P27_RULE_VERSION_IMMUTABLE` 거부 | FR-025 | |
| D27 | 규칙 | ACTIVE → DRAFT 전이 | `P27_RULE_VERSION_STATE` 거부 | T-13 | |
| D28 | 규칙 | `tested_at`/`tested_run_id` 없이 TESTED | CHECK 위반 거부 | T-13 | |
| D29 | 규칙 | 한 규칙에 ACTIVE 버전 2개 | 유일 인덱스 위반 거부 | — | |
| D30 | 규칙 묶음 | ACTIVE 묶음에 구성원 추가·삭제 | `P27_RULE_SET_IMMUTABLE` 거부 | — | |
| D31 | 정합성 | 활성 보정 없이 `comparison_state = MATCH` | CHECK 위반 거부 | T-20 | |
| D32 | 정합성 | `KEEP_MANUAL` 이벤트에 `reason` 없음 | CHECK 위반 거부 | T-21 | |
| D33 | 판단 | 근거(`reason`) 없이 `impact_state = AFFECTED` | CHECK 위반 거부 | BL-07 | |
| D34 | 판단 | `verification_evidence` 없이 `action_state = COMPLETED` | CHECK 위반 거부 | T-16 | |
| D35 | 판단 | 다른 자산의 설치를 지정한 판단 | FK 위반 거부 | — | |
| D36 | 엑셀 | `error_count > 0`인 batch를 COMMITTED | CHECK 위반 거부 | REV-07 | |
| D37 | 엑셀 | `original_filename`에 `/` 또는 `\` 포함 | CHECK 위반 거부 | T-31 | |
| D38 | 엑셀 | `file_size_bytes` 10 MiB 초과 또는 `row_count` 5000 초과 | CHECK 위반 거부 | D-016 | |

## E. 이번 범위에서 확인하지 않는 항목

| 항목 | 확인 시점 |
|---|---|
| T-28 역할별 권한(웹 계정으로 원본·종료 작업 변경 거부, 수집기 계정 보정 변경 거부) | WP-01-02 V008 적용 후 |
| T-32 백업·복구 후 원본/보정/작업 정합성 | 데이터가 쌓인 뒤(DEV-03 이후), DEV-09 |
| T-01, T-19 등 화면·API까지 연결된 업무 흐름 | DEV-02, DEV-06 |
| 업무 테이블 Mapper (작업 지시서 산출물 "Mapper") | 해당 테이블을 쓰는 기능 WP에서 작성 (D-018, 테이블별 작성 WP 표 참조). WP-01-01은 Mapper 공통 기반까지 |
| 제품 초기 데이터 (작업 지시서 산출물 "승인된 제품 초기 데이터") | 승인된 제품 목록을 받은 뒤 새 migration으로 추가 (D-011-5). 현재 초기 데이터는 역할 4개뿐 |
| 별도 취약점 점검 | DEFERRED |

## F. 결과 기록

| 날짜 | 수행자 | 범위 | 결과 요약 | 후속 조치 |
|---|---|---|---|---|
| 2026-11-30 | 박소명 | A, B, C, D | 전 항목 통과 | |
| 2026-11-30 | 박소명 | D | 전 항목 통과 | WP-01-02 점검 중 결함 발견으로 재점검 실행 |
| | | | | |

## G. 도구 사용 기록 (CLAUDE.md §13.4)

- 2026-12-01 Claude Code 세션 기록(2026-11-30)을 근거로 사후 정리했다. 도구 결과는 실행 시험이 아니며 DB 결과는 A~D절의 개발자 보고가 근거다.

| 도구 | 상태 | 사용 내용·근거 | 반영 파일 |
|---|---|---|---|
| Context7 | USED | PostgreSQL 문서: `uuidv7()` 기본값. Flyway 문서: PostgreSQL migration 트랜잭션 처리. MyBatis 3 문서: UUID·`OffsetDateTime` 타입 매핑 | `V001`~`V007`, `UuidTypeHandler` |
| code-review | USED (feature-dev:code-reviewer 하위 에이전트) | 적용 전 V001~V007 독립 검토. 지적 7건 반영 | `V001`~`V007` |
| jdtls-lsp | FALLBACK | 2026-11-30 설치됐으나 LSP 호출 기록 없음. Java 타입·import·호출부는 소스 직접 읽기와 검색으로 대조 | — |
| db-dev 자료 | DEVELOPER_ONLY | db-dev MCP는 쓰지 않았다(AI DB 접속 금지). 제약·권한 결과는 개발자 보고(A~D절)로 대조 | — |
| Playwright | USED (문서 확인 한정) | ERD 문서의 Mermaid 다이어그램 표시를 로컬 임시 HTML로 확인. 제품 앱·DB 접속이 아니다 | `Doc/DB/Project202701_DB_ERD.md` |
| hookify | USED | 보호 규칙 5개 설정: Maven test·package 등과 앱 기동·`psql` 차단, 테스트 소스 작성 차단, MyBatis `${` 차단, Flyway clean·검증 해제 차단, 적용된 migration 수정 경고 | `.claude/hookify.*.local.md` (개발 PC 로컬, Git 제외) |
| GitHub | UNAVAILABLE → FALLBACK | 플러그인 토큰 미설정. 로컬 git 읽기로 대체 | — |

## 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-11-30 | 최초 작성 (WP-01-01 IMPLEMENTED 시점) |
| 2026-11-30 | A·B·C·D 결과 기록 (개발자 보고: 전 항목 통과) |
| 2026-11-30 | (WP-01-02) D 확인 중 결함 발견: 트리거 함수가 search_path에 의존해 관리자 계정에서 42P01. V009로 수정(V001~V007은 수정하지 않음) |
| 2026-11-30 | D 통과(개발자 보고), 상태 VERIFIED |
| 2026-12-01 | E절에 업무 Mapper(D-018)·제품 초기 데이터(D-011-5) 처리 추가, G절 도구 사용 기록 추가 |
