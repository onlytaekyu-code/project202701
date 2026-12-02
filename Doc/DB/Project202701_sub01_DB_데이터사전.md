# Project202701 DB 데이터 사전 (sub01 기준)

- 작성일: 2026-12-02
- 작성: Claude Code (sub01 DEV-00)
- 관련: sub01 §6.1·§6.2, 결정 D-033·D-035·D-036·D-038, 환경 명세 `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`
- 기준 소스: `db-migration/src/main/resources/db/migration/V001~V002`
- 상태: VERIFIED (2026-12-02 개발자 확인: V001~V002 적용, 테이블·컬럼·권한·트리거)

## 0. 범위

- 스키마 `app`의 테이블·컬럼·제약·트리거·런타임 권한을 설명한다. sub01 업무 테이블은 DEV-01(공지)부터 단계별로 추가하며 그때 이 문서에 넣는다.
- 공통 테이블(사용자·역할·설정·감사)은 이전 계획 migration(`db/migration-legacy`)의 V001+V009+V010 적용 결과와 같은 구조다(D-038). 다른 점은 `roles` 설명 문구(sub01 §2.2)뿐이다. 기존 데이터 사전: `Doc/261202/DB/Project202701_DB_데이터사전.md`.

## 1. 공통 규칙

| 항목 | 규칙 | 근거 |
|---|---|---|
| 기본 키 | `uuid DEFAULT uuidv7()` (PostgreSQL 18 내장). 코드표는 자연 키. 표시용 코드(예: `system_code`)는 별도 UNIQUE 불변 키 | D-011, sub01 §6.1 |
| 시각 | `timestamptz`. 저장 UTC, 화면 Asia/Seoul. 기준월은 `YYYY-MM` | sub01 §2.1·§6.1 |
| 코드 값 | `text` + CHECK. Java enum과 같은 값(sub01 코드는 `com.security.common.code.vuln`) | D-011, D-035-6 |
| 원문·유연 필드 | 원문은 `text`, 유연 필드는 `jsonb`(`pg_column_size` 상한) | sub01 §6.1 |
| 삭제 | 업무 데이터는 삭제 대신 상태로 관리. FK 삭제는 RESTRICT 기본 | sub01 §6.1 |
| 동시 수정 | 변경 가능한 업무 행은 `revision bigint`(sub01의 row_version). 서비스가 `expectedRevision`과 비교하여 불일치 시 409 | CLAUDE.md §8.2 |
| 멱등성 | 사용자 요청으로 생기는 행은 요청 키(8~128자) UNIQUE. 같은 키 재호출은 기존 결과, 다른 내용은 409 | D-027, sub01 §6.2 |
| 이력 | 감사·원본 수신·검토·조치 이력은 append-only(트리거) | sub01 §4.4 |
| 함수 | 정의할 때 `SET search_path = app, pg_temp`. 일반 함수는 PUBLIC EXECUTE 회수 | 기존 V009 규칙 |

## 2. 테이블 구성

| 그룹 | 테이블 | migration | 변경 정책 |
|---|---|---|---|
| 사용자·감사 | `roles`, `users`, `user_roles`, `app_settings`, `audit_logs` | V001 | `audit_logs` append-only |

## 3. 무결성 보호 (트리거)

모든 트리거는 테이블 소유자(`p27_migration`)를 포함한 모든 계정에 적용된다. 위반 시 SQLSTATE `55000`과 아래 메시지 접두어로 실패한다. 원문 메시지를 사용자에게 그대로 보여주지 않는다.

| 메시지 접두어 | 발생 조건 | 대상 |
|---|---|---|
| `P27_APPEND_ONLY` | append-only 테이블 UPDATE/DELETE/TRUNCATE | `audit_logs` |

## 4. 역할별 권한 (V002)

`p27_migration`은 모든 객체의 소유자(DDL 전용)이며 표에 넣지 않았다. 수집기 계정은 없다(D-038). `전체`는 테이블 단위, 컬럼 이름은 컬럼 단위 권한이다. `-`는 권한 없음.

| 테이블 | SELECT | INSERT | UPDATE | DELETE |
|---|---|---|---|---|
| `roles` | 전체 | - | - | - |
| `users` | 전체 | `login_id`, `display_name`, `password_hash`, `enabled`, `password_changed_at` | `display_name`, `password_hash`, `enabled`, `password_changed_at`, `last_login_at`, `failed_login_count`, `locked_until`, `revision`, `updated_at` | - |
| `user_roles` | 전체 | `user_id`, `role_code`, `granted_by` | - | 전체 |
| `app_settings` | 전체 | `setting_key`, `value_json`, `description`, `updated_by` | `value_json`, `description`, `revision`, `updated_at`, `updated_by` | - |
| `audit_logs` | 전체 | `actor_user_id`, `actor_label`, `action`, `object_type`, `object_id`, `outcome`, `source_ip`, `correlation_id`, `request_key`, `detail` | - | - |

구현 시 주의(기존과 같음):
- INSERT 목록에 권한 없는 컬럼을 넣으면 값이 NULL이어도 `permission denied`가 난다. 기본값 컬럼은 INSERT 목록에서 뺀다.
- `INSERT ... RETURNING`은 반환 컬럼의 SELECT 권한이 필요하다.
- `SELECT ... FOR UPDATE`는 잠그는 테이블의 UPDATE 권한이 필요하다.
- 권한을 바꿀 때는 런타임 계정에 직접 GRANT하지 않고 새 migration으로 추가한다.

## 5. 테이블 상세

NULL 열: `PK` 기본 키, `N` NOT NULL, `Y` NULL 허용. 제약의 정확한 조건은 migration 파일이 기준이다.

### roles  (V001)

역할 코드표. 역할 포함 관계(ADMIN > OPERATOR > VIEWER)는 애플리케이션이 적용한다(D-023).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `code` | text | PK |  |  | `VIEWER`, `OPERATOR`, `ADMIN`, `AUDITOR` |
| `name` | text | N |  |  | 조회자, 작업자, 관리자, 감사자 |
| `description` | text | N |  |  | sub01 §2.2 권한 설명 |

- 제약: `ck_roles_code`, `ck_roles_name_len`, `ck_roles_description_len`
- 초기 데이터 4건(V001).

### users  (V001)

사용자 계정. 운영 SSO/MFA는 유보.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `login_id` | text | N |  |  | 소문자 정규화 |
| `display_name` | text | N |  |  |  |
| `password_hash` | text | Y |  |  | BCrypt cost 12(`$2a$12$...`, D-020). 평문·가역 암호화 저장 금지 |
| `enabled` | boolean | N | `false` |  | 해시 없으면 활성화 불가 |
| `password_changed_at` | timestamptz | Y |  |  |  |
| `last_login_at` | timestamptz | Y |  |  |  |
| `failed_login_count` | integer | N | `0` |  | 연속 로그인 실패 횟수(D-022) |
| `locked_until` | timestamptz | Y |  |  | 로그인 잠금 해제 시각(D-022) |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |

- 제약: `uq_users_login_id`, `ck_users_login_id_format`, `ck_users_display_name_len`, `ck_users_password_hash_len`, `ck_users_enabled_requires_hash`, `ck_users_revision`, `ck_users_failed_login_count`
- 로그인 기록(`last_login_at`, `failed_login_count`, `locked_until`) 갱신은 업무 수정이 아니므로 `revision`, `updated_at`을 바꾸지 않는다. 잠금 판단은 DB 시각 기준이다.

### user_roles  (V001)

사용자-역할 매핑. 부여·회수 이력은 `audit_logs`에 기록한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `user_id` | uuid | N |  | users(id) |  |
| `role_code` | text | N |  | roles(code) |  |
| `granted_at` | timestamptz | N | `now()` |  |  |
| `granted_by` | uuid | Y |  | users(id) |  |

- 제약: `pk_user_roles`
- 인덱스: `ix_user_roles_role_code`

### app_settings  (V001)

민감정보 없는 업무 설정(키-값). 비밀 저장 금지. 값이 없으면 애플리케이션 기본값을 쓴다(초기 데이터 없음).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `setting_key` | text | PK |  |  | 예: `security.login.max-failures` |
| `value_json` | jsonb | N |  |  | 8192바이트 이하 |
| `description` | text | N |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_app_settings_key_format`, `ck_app_settings_value_size`, `ck_app_settings_description_len`, `ck_app_settings_revision`

### audit_logs  (V001)

감사 로그. append-only(UPDATE/DELETE/TRUNCATE 트리거 거부). 업무 변경과 같은 트랜잭션에서 기록한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `occurred_at` | timestamptz | N | `now()` |  |  |
| `actor_user_id` | uuid | Y |  | users(id) |  |
| `actor_label` | text | N |  |  | 사용자 로그인 ID 또는 `SYSTEM` 등 |
| `action` | text | N |  |  | 형식만 CHECK, 값 목록은 Java enum |
| `object_type` | text | N |  |  | 형식만 CHECK, 값 목록은 Java enum |
| `object_id` | text | Y |  |  | 128자 이하 |
| `outcome` | text | N |  |  | `SUCCESS`, `FAILURE`, `DENIED` |
| `source_ip` | inet | Y |  |  |  |
| `correlation_id` | text | Y |  |  | 요청 traceId |
| `request_key` | text | Y |  |  | 8~128자 |
| `detail` | jsonb | Y |  |  | 민감정보·공지 원문·파일 경로 제외, 16384바이트 이하 |

- 제약: `ck_audit_logs_action_format`, `ck_audit_logs_object_type_format`, `ck_audit_logs_outcome`, `ck_audit_logs_actor_label_len`, `ck_audit_logs_object_id_len`, `ck_audit_logs_correlation_id_len`, `ck_audit_logs_request_key_len`, `ck_audit_logs_detail_size`
- 인덱스: `ix_audit_logs_occurred_at`, `ix_audit_logs_actor`, `ix_audit_logs_object`
- 트리거: `tr_audit_logs_append_only`, `tr_audit_logs_no_truncate`

## 6. 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-12-02 | 최초 작성 (sub01 DEV-00: V001 공통 테이블, V002 웹 권한) |
| 2026-12-02 | 계정 이름을 `p2702_migration`·`p2702_web`으로 변경(D-037) |
| 2026-12-02 | 이전 계획 DB 없이 `project202701`을 새로 구성하는 기준으로 변경(D-038): 계정 `p27_migration`·`p27_web`, 기준 소스 `db/migration` |
| 2026-12-02 | 개발자 검증 통과(VERIFIED) |
