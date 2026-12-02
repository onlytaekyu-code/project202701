# Project202701 DB 데이터 사전

- 작성일: 2026-11-30
- 작성: Claude Code (DEV-01 WP-01-01)
- 관련: 기획안 v0.4 §6·§7, 설계서 v1.4 §4·§5, 결정 D-008·D-011·D-012, ERD `Doc/DB/Project202701_DB_ERD.md`
- 기준 소스: `db-migration/src/main/resources/db/migration/V001~V011` (4절 컬럼 표, 6절 권한 표는 migration SQL을 파싱해 생성)
- 상태: VERIFIED (2026-11-30 개발자 확인: V001~V009 적용, 제약·트리거·런타임 권한 동작)

## 0. 이 문서의 범위와 한계

- 스키마 `app`의 테이블·컬럼·제약·트리거를 설명한다. 역할별 권한(GRANT)은 WP-01-02의 V008에서 추가했고 6절에 정리했다(D-017).
- 문법은 PostgreSQL 파서(libpg_query, pglast 7.25)로 확인했다(DDL, PL/pgSQL 본문). 실제 DB 적용, 제약·트리거 동작은 확인하지 않았다.
- 소스 검토: feature-dev code-reviewer 에이전트 독립 검토에서 나온 지적 7건(규칙 버전 DRAFT 복귀 우회, 작업-endpoint 자산 불일치, fencing 잠금 누락, CHECK NULL 허점 2건, 설치-자산 불일치, 변경 이벤트 fencing 누락)을 반영했다.
- 코드 값(enum)의 근거는 D-012다. 값을 바꾸려면 새 migration으로 CHECK를 다시 정의한다.

## 1. 공통 규칙

| 항목 | 규칙 | 근거 |
|---|---|---|
| 기본 키 | `uuid DEFAULT uuidv7()` (PostgreSQL 18 내장, 시간순 정렬). 코드표(`roles`)와 projection(`latest_*`, `reconciliation`)은 자연 키 | D-011 |
| 시각 | `timestamptz`. 저장 UTC, 화면 Asia/Seoul | 기획안 §7 |
| 코드 값 | `text` + CHECK. Java `common` enum과 같은 값 | D-011, D-012 |
| 삭제 | 업무 데이터는 삭제 대신 상태(`active`, `lifecycle`, `state`)로 관리 | 기획안 §7 |
| 동시 수정 | 변경 가능한 업무 행은 `revision bigint`. 서비스가 `expectedRevision`과 비교하여 불일치 시 409 | CLAUDE.md §8.2 |
| 멱등성 | 사용자 요청으로 생기는 행은 `request_key`(8~128자) UNIQUE | T-34 |
| 길이·크기 | 모든 자유 텍스트는 길이 CHECK, JSONB는 `pg_column_size` 상한 | 자원 고갈 방어 |
| 비밀 | 원격 자격증명·개인키·비밀번호 평문은 어떤 테이블에도 저장하지 않는다. endpoint는 수집기 로컬 프로필 참조 ID만 저장 | BL-02 |

## 2. 테이블 구성

| 그룹 | 테이블 | migration | 변경 정책 |
|---|---|---|---|
| 사용자·감사 | `roles`, `users`, `user_roles`, `app_settings`, `audit_logs` | V001 | `audit_logs` append-only |
| 자산·제품 | `assets`, `asset_endpoints`, `software_products`, `product_aliases`, `installations`, `exposure_evidence` | V002 | `exposure_evidence` append-only |
| 탐지 규칙 | `detection_rules`, `detection_rule_versions`, `rule_sets`, `rule_set_members` | V003 | 확정 버전 본문 불변, 묶음은 DRAFT일 때만 구성 변경 |
| 수집 큐 | `workers`, `collection_schedules`, `scan_jobs`, `scan_runs`, `scan_coverage` | V004 | 종료 작업·종료 실행 불변, lease fencing |
| 자동 관측(A) | `evidence`, `os_observations`, `observations`, `latest_os`, `latest_installation`, `change_events` | V005 | 원본·증거·이벤트 append-only, `latest_*`는 projection |
| 수동 보정(M)·정합성 | `os_overrides`, `installation_overrides`, `override_events`, `reconciliation`, `reconciliation_events` | V006 | 보정 내용 불변(해제만), 이력 append-only |
| 이슈·판단·엑셀 | `security_issues`, `issue_conditions`, `issue_search_runs`, `issue_candidates`, `assessments`, `assessment_events`, `import_batches`, `import_rows`, `saved_filters` | V007 | 조건·스냅샷·이력 append-only |

## 3. 무결성 보호 (트리거)

모든 트리거는 테이블 소유자(`p27_migration`)를 포함한 모든 계정에 적용된다. 위반 시 SQLSTATE `55000`(object_not_in_prerequisite_state)과 아래 메시지 접두어로 실패한다. 서비스는 접두어로 원인을 구분하되, 원문 메시지를 사용자에게 그대로 보여주지 않는다(CLAUDE.md §8.1).

| 메시지 접두어 | 발생 조건 | 대상 |
|---|---|---|
| `P27_APPEND_ONLY` | append-only 테이블 UPDATE/DELETE/TRUNCATE | `audit_logs`, `exposure_evidence`, `scan_coverage`, `evidence`, `os_observations`, `observations`, `change_events`, `override_events`, `reconciliation_events`, `issue_conditions`, `issue_search_runs`, `issue_candidates`, `assessment_events` (+ `scan_runs`, 보정 테이블 TRUNCATE) |
| `P27_JOB_IMMUTABLE` | 종료 작업 변경, 요청 컬럼 변경, 작업 삭제 | `scan_jobs` |
| `P27_JOB_STATE` | 허용되지 않은 상태 전이, 취소 요청 철회 | `scan_jobs` |
| `P27_LEASE_LOST` | 현재 lease를 갖지 않은 워커의 실행 생성·결과 저장 | `scan_runs`, `scan_coverage`, `evidence`, `os_observations`, `observations` |
| `P27_RUN_CLOSED` / `P27_RUN_NOT_FOUND` | 종료된 실행에 결과 추가 / 없는 실행 | 실행 하위 결과 테이블 |
| `P27_RUN_MISMATCH` | 실행의 mode·worker·attempt가 작업과 다름(모의/실제 혼합 방지) | `scan_runs` |
| `P27_RUN_ASSET_MISMATCH` | 관측·변경 이벤트의 자산이 실행 작업의 자산과 다름 | `os_observations`, `observations`, `change_events` |
| `P27_RUN_IMMUTABLE` | 종료 실행 변경, 식별 컬럼 변경, 삭제 | `scan_runs` |
| `P27_OVERRIDE_IMMUTABLE` / `P27_OVERRIDE_REVISION` | 보정 내용 변경·삭제·해제된 보정 변경 / revision 미증가 | `os_overrides`, `installation_overrides` |
| `P27_RULE_VERSION_IMMUTABLE` / `P27_RULE_VERSION_STATE` | 검증 이후 본문 변경, 삭제 / 허용되지 않은 전이(아래 3.4) | `detection_rule_versions` |
| `P27_RULE_SET_IMMUTABLE` / `P27_RULE_SET_STATE` | DRAFT 아닌 묶음의 구성 변경, 삭제 / DRAFT 복귀·RETIRED 재활성 | `rule_sets`, `rule_set_members` |

### 3.1 작업 상태 전이 (`scan_jobs`)

```text
PENDING ──► RUNNING ──► SUCCESS | FAILED | TIMEOUT | CANCELLED   (종료 후 불변)
   │           │
   │           └──► RETRY_PENDING ──► PENDING
   └──► CANCELLED              └──► CANCELLED
```

- RUNNING은 `worker_id`, `lease_token`, `lease_until`, `started_at`이 있어야 한다. FAILED·TIMEOUT은 `error_code`가 있어야 한다.
- 같은 자산에는 활성 작업(PENDING/RUNNING/RETRY_PENDING)이 하나만 있다(`uq_scan_jobs_active_per_asset`).
- `job_type = DEEP`은 값으로는 예약되어 있으나 `ck_scan_jobs_deep_reserved`로 생성이 거부된다. 기능 구현 시 새 migration으로 이 제약만 제거한다.

### 3.2 수집 결과 저장 순서 (fencing, DEV-03 수집기 구현 기준)

수집기는 한 트랜잭션에서 아래 순서로 저장해야 한다. 순서가 바뀌면 트리거가 거부한다.

1. 작업이 RUNNING이고 자신의 `lease_token`을 가진 상태에서 `scan_runs` 행 생성. `attempt_no`·`mode`·`worker_id`는 작업 값과 같아야 한다(claim 시 작업 `attempt`를 1 증가)
2. `scan_coverage`, `evidence`, `os_observations`, `observations` 삽입 (`assert_run_writable` 검사, 작업 행 `FOR SHARE` 잠금, 자산 일치 검사)
3. `change_events` 삽입(같은 검사), `latest_*` projection 갱신
4. `scan_runs.outcome`·`finished_at` 확정
5. `scan_jobs.status`를 종료 상태로 변경

- lease를 잃은 실행은 `outcome = ABANDONED`로만 닫을 수 있다(lease 없이 허용).
- 원격 작업 중에는 DB 트랜잭션을 열어 두지 않는다. 결과는 원격 작업 종료 후 짧은 트랜잭션으로 저장한다(기획안 §8.2).
- 결과를 쓰는 동안 작업 행이 `FOR SHARE`로 잠기므로, lease 회수·재할당 UPDATE는 그 트랜잭션이 끝날 때까지 기다린다.

### 3.4 규칙 버전 상태 전이 (`detection_rule_versions`)

```text
DRAFT ──► VALIDATED ──► TESTED ──► ACTIVE ◄──► DISABLED
  │           │            │                      │
  └───────────┴────────────┴──────► RETIRED ◄─────┘   (RETIRED에서 나가는 전이 없음)
```

- DRAFT로 되돌릴 수 없다. 본문 수정은 새 버전(`version_no` 증가)으로만 한다.
- 롤백은 DISABLED 상태의 이전 버전을 다시 ACTIVE로 바꾸는 방식이다. 규칙당 ACTIVE는 하나(`uq_detection_rule_versions_active`).

### 3.5 부모 일치 복합 FK

| 테이블 | 복합 FK | 목적 |
|---|---|---|
| `asset_endpoints` | `(asset_id, os_family)` → `assets(id, os_family)` | 활성 endpoint의 OS군·프로토콜 호환 |
| `scan_jobs` | `(endpoint_id, asset_id)` → `asset_endpoints(id, asset_id)` | 다른 자산의 endpoint로 접속·결과 오귀속 방지 |
| `exposure_evidence`, `change_events`, `issue_candidates`, `assessments` | `(installation_id, asset_id)` → `installations(id, asset_id)` | 설치가 같은 자산의 것인지 보장. `installation_id`가 NULL이면 검사하지 않음(MATCH SIMPLE) |

### 3.3 수동 보정 처리 (`*_overrides`, DEV-06 기준)

- 생성: 새 행(`active = true`). 같은 필드에 활성 보정이 이미 있으면 유일 인덱스 위반.
- 재수정(REEDIT): 기존 행 해제(`active = false`, `deactivated_at/by`, `revision + 1`) 후 새 행 생성. 같은 트랜잭션에서 `override_events`, `reconciliation(_events)`, `audit_logs` 기록.
- 자동값 적용(ACCEPT_AUTO): 기존 행 해제만. 행은 삭제하지 않는다.

## 4. 애플리케이션 구현 참고 (persistence, DEV-02 이후)

- **UUID 매핑**: MyBatis 3.5.19에는 `java.util.UUID` 전용 기본 TypeHandler가 없다(context7, MyBatis typeHandlers 문서). persistence 모듈에 UUID TypeHandler를 두거나 PostgreSQL JDBC `setObject`/`getObject(UUID.class)`를 사용한다.
- **시각 매핑**: `timestamptz`는 `java.time.OffsetDateTime`(MyBatis 기본 `OffsetDateTimeTypeHandler`)으로 매핑한다.
- **JSONB 매핑**: 기본 TypeHandler가 없다. persistence에 JSONB TypeHandler(문자열 ↔ `PGobject` 또는 `?::jsonb` 캐스트)를 둔다. 검증되지 않은 타입으로 역직렬화하지 않는다(CLAUDE.md §9.1).
- **신선도**: `freshness`는 저장하지 않는다. `latest_*.last_success_at`과 `app_settings`의 기준 시간으로 조회 시 계산한다(FRESH/STALE/NEVER_COLLECTED).
- **자산 중복 확인**: 환경·구역·정규화 주소·포트 조합 중복(기획안 §5.1)은 `assets`와 `asset_endpoints`에 걸쳐 있어 DB 유일 제약으로 표현하지 않았다. DEV-02 서비스에서 같은 트랜잭션 안에서 조회·검증한다.
- **OS군 변경**: 자산 `os_family` 변경은 FK `ON UPDATE CASCADE`로 endpoint에 전파된다. 활성 endpoint의 프로토콜이 새 OS군과 맞지 않으면 변경 전체가 실패하므로, 서비스는 endpoint를 먼저 비활성화한 뒤 OS군을 바꾸고 새 endpoint를 등록한다(UI-03-F03).
- **SQL 바인딩**: 모든 Mapper는 `#{}` 바인딩만 사용한다. 정렬은 enum allowlist와 `<choose>`로 고정한다(CLAUDE.md §8.1).

## 5. 테이블 상세

아래 표의 NULL 열: `PK` 기본 키, `N` NOT NULL, `Y` NULL 허용. 테이블 단위 제약(복합 FK 등)은 제약 목록에 이름으로 표시한다. 제약의 정확한 조건은 해당 migration 파일을 기준으로 한다.

- 복합 FK는 참조 열에 나오지 않고 제약 목록에 이름으로 나온다(3.5절).
- `detection_rule_versions.tested_run_id` → `scan_runs(id)` FK는 V004에서 `fk_detection_rule_versions_tested_run`으로 추가한다.

### roles  (V001)

역할 코드표 (D-011 초기 데이터 대상)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `code` | text | PK |  |  |  |
| `name` | text | N |  |  |  |
| `description` | text | N |  |  |  |

- 제약: `ck_roles_code`, `ck_roles_name_len`, `ck_roles_description_len`

### users  (V001)

개발용 사용자 계정. 운영 SSO/MFA는 유보(DEC-11)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `login_id` | text | N |  |  |  |
| `display_name` | text | N |  |  |  |
| `password_hash` | text | Y |  |  | 비밀번호 해시. 평문·가역 암호화 저장 금지 |
| `enabled` | boolean | N | `FALSE` |  |  |
| `password_changed_at` | timestamptz | Y |  |  |  |
| `last_login_at` | timestamptz | Y |  |  |  |
| `failed_login_count` | integer | N | `0` |  | 연속 로그인 실패 횟수. 성공 또는 잠금 시 0 (V010, D-022) |
| `locked_until` | timestamptz | Y |  |  | 로그인 잠금 해제 시각. NULL 또는 지난 시각이면 잠금 아님 (V010, D-022) |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |

- 제약: `uq_users_login_id`, `ck_users_login_id_format`, `ck_users_display_name_len`, `ck_users_password_hash_len`, `ck_users_enabled_requires_hash`, `ck_users_revision`, `ck_users_failed_login_count`(V010)
- 로그인 기록(`last_login_at`, `failed_login_count`, `locked_until`) 갱신은 업무 수정이 아니므로 `revision`, `updated_at`을 바꾸지 않는다. 잠금 판단은 DB 시각(`now()`) 기준이다(V010).
- 비밀번호 해시는 BCrypt cost 12(`$2a$12$...`, D-020).

### user_roles  (V001)

사용자-역할 매핑. 부여·회수 이력은 audit_logs에 기록한다

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `user_id` | uuid | N |  | users(id) |  |
| `role_code` | text | N |  | roles(code) |  |
| `granted_at` | timestamptz | N | `now()` |  |  |
| `granted_by` | uuid | Y |  | users(id) |  |

- 제약: `pk_user_roles`

- 인덱스: `ix_user_roles_role_code`

### app_settings  (V001)

민감정보 없는 업무 설정(키-값). 비밀·수집기 정책 저장 금지

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `setting_key` | text | PK |  |  |  |
| `value_json` | jsonb | N |  |  |  |
| `description` | text | N |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_app_settings_key_format`, `ck_app_settings_value_size`, `ck_app_settings_description_len`, `ck_app_settings_revision`

### audit_logs  (V001)

감사 로그. append-only(UPDATE/DELETE/TRUNCATE 트리거 거부)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `occurred_at` | timestamptz | N | `now()` |  |  |
| `actor_user_id` | uuid | Y |  | users(id) |  |
| `actor_label` | text | N |  |  | 행위 주체 표시값(사용자 로그인 ID 또는 COLLECTOR:<worker>, SYSTEM 등) |
| `action` | text | N |  |  |  |
| `object_type` | text | N |  |  |  |
| `object_id` | text | Y |  |  |  |
| `outcome` | text | N |  |  |  |
| `source_ip` | inet | Y |  |  |  |
| `correlation_id` | text | Y |  |  | 요청 traceId |
| `request_key` | text | Y |  |  |  |
| `detail` | jsonb | Y |  |  | 민감정보를 제거한 부가 정보 |

- 제약: `ck_audit_logs_action_format`, `ck_audit_logs_object_type_format`, `ck_audit_logs_outcome`, `ck_audit_logs_actor_label_len`, `ck_audit_logs_object_id_len`, `ck_audit_logs_correlation_id_len`, `ck_audit_logs_request_key_len`, `ck_audit_logs_detail_size`

- 인덱스: `ix_audit_logs_occurred_at`, `ix_audit_logs_actor`, `ix_audit_logs_object`

- 트리거: `tr_audit_logs_append_only`, `tr_audit_logs_no_truncate`

### assets  (V002)

관리 대상 자산. 불변 ID, 삭제 대신 비활성화(FR-001)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `name` | text | N |  |  |  |
| `address` | text | N |  |  | 정규화된 IP/FQDN. IP만으로 자산을 병합하지 않는다(§5.1) |
| `os_family` | text | N |  |  |  |
| `env` | text | N |  |  | DEV/TEST/PROD. 환경 값으로 수집을 차단하지 않으며 실제 수집은 수집기 게이트를 따른다(D-012) |
| `owner_name` | text | Y |  |  | 자산 담당자 표시명(조직·외부 담당자 포함). 시스템 사용자와 연결하지 않음(D-015) |
| `criticality` | text | Y |  |  |  |
| `description` | text | Y |  |  |  |
| `active` | boolean | N | `TRUE` |  |  |
| `deactivated_at` | timestamptz | Y |  |  |  |
| `deactivated_reason` | text | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |
| `create_request_key` | text | Y |  |  | 등록 요청 키. 같은 키의 재요청은 같은 자산으로 처리 (V011, D-027) |

- 제약: `uq_assets_id_os_family`, `ck_assets_name_len`, `ck_assets_address_format`, `ck_assets_os_family`, `ck_assets_env`, `ck_assets_owner_name`, `ck_assets_criticality`, `ck_assets_description_len`, `ck_assets_deactivation`, `ck_assets_revision`, `uq_assets_create_request_key`(V011), `ck_assets_create_request_key_len`(V011)

- 인덱스: `ix_assets_address`, `ix_assets_os_family_env`, `ix_assets_owner_name`

### asset_endpoints  (V002)

자산 접속 endpoint. 자격증명은 수집기 로컬 프로필 참조만 저장(BL-02)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `asset_id` | uuid | N |  |  |  |
| `os_family` | text | N |  |  |  |
| `protocol` | text | N |  |  |  |
| `port` | integer | N |  |  |  |
| `network_zone` | text | Y |  |  |  |
| `credential_ref` | text | Y |  |  | 수집기 로컬에서 허용한 비밀 없는 프로필 참조 ID(UI-03-F10) |
| `identity_fingerprint` | text | Y |  |  | 검증된 SSH 호스트 키 지문 또는 WinRM 인증서 식별 정보(UI-03-F11) |
| `identity_verified_at` | timestamptz | Y |  |  |  |
| `identity_verified_by` | uuid | Y |  | users(id) |  |
| `authorization_ref` | text | Y |  |  | 실제 수집 허가 기록 참조. 없으면 REAL 수집은 CONFIG_REQUIRED(UI-03-F13) |
| `enabled` | boolean | N | `FALSE` |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `uq_asset_endpoints_id_asset`, `fk_asset_endpoints_asset`, `ck_asset_endpoints_os_family`, `ck_asset_endpoints_protocol`, `ck_asset_endpoints_protocol_compat`, `ck_asset_endpoints_port`, `ck_asset_endpoints_zone_format`, `ck_asset_endpoints_credential_ref_format`, `ck_asset_endpoints_fingerprint_len`, `ck_asset_endpoints_verified`, `ck_asset_endpoints_authorization_ref_len`, `ck_asset_endpoints_revision`

- 인덱스: `uq_asset_endpoints_enabled_per_asset (UNIQUE)`, `ix_asset_endpoints_asset`

### software_products  (V002)

제품 사전. 식별 ID 불변, 임의 병합 금지(UI-16)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `vendor` | text | Y |  |  |  |
| `canonical_name` | text | N |  |  |  |
| `category` | text | N |  |  |  |
| `version_scheme` | text | N |  |  | 버전 비교 체계. OPAQUE는 비교 불가로 항상 확인 필요 |
| `support_level` | text | N |  |  |  |
| `description` | text | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |
| `create_request_key` | text | Y |  |  | 등록 요청 키. 같은 키의 재요청은 같은 제품으로 처리 (V011, D-027) |

- 제약: `ck_software_products_vendor_len`, `ck_software_products_name_len`, `ck_software_products_category`, `ck_software_products_version_scheme`, `ck_software_products_support_level`, `ck_software_products_description_len`, `ck_software_products_revision`, `uq_software_products_create_request_key`(V011), `ck_software_products_create_request_key_len`(V011)

- 인덱스: `uq_software_products_vendor_name (UNIQUE)`

### product_aliases  (V002)

제품 별칭. 같은 출처의 같은 별칭은 한 제품에만 연결(충돌 방지)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `product_id` | uuid | N |  | software_products(id) |  |
| `alias` | text | N |  |  |  |
| `scheme` | text | N |  |  | 별칭 출처(패키지 관리자, Windows Uninstall 표시명, 프로세스 등) |
| `mapping_revision` | integer | N | `1` |  |  |
| `approved_flag` | boolean | N | `FALSE` |  |  |
| `approved_at` | timestamptz | Y |  |  |  |
| `approved_by` | uuid | Y |  | users(id) |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_product_aliases_alias_len`, `ck_product_aliases_scheme`, `ck_product_aliases_mapping_revision`, `ck_product_aliases_approval`

- 인덱스: `uq_product_aliases_scheme_alias (UNIQUE)`, `ix_product_aliases_product`

### installations  (V002)

설치 인스턴스. (자산, 제품, locator) 단위로 구분하며 버전은 관측값(FR-007/019)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `product_id` | uuid | N |  | software_products(id) |  |
| `origin` | text | N |  |  | AUTO=수집 발견, MANUAL=작업자 수동 등록(D-012 신규 컬럼) |
| `locator_key` | text | N |  |  | 안정적 위치 식별자(패키지 ID, 설치 경로 등). MANUAL은 서비스가 생성 |
| `package_id` | text | Y |  |  |  |
| `install_path` | text | Y |  |  |  |
| `lifecycle` | text | N | `'ACTIVE'` |  |  |
| `linked_installation_id` | uuid | Y |  | installations(id) | 수동 등록 인스턴스를 검토 후 연결한 자동 수집 인스턴스 |
| `first_seen_at` | timestamptz | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `uq_installations_locator`, `uq_installations_id_asset`, `ck_installations_origin`, `ck_installations_locator_len`, `ck_installations_package_id_len`, `ck_installations_install_path_len`, `ck_installations_lifecycle`, `ck_installations_link`, `ck_installations_revision`

- 인덱스: `ix_installations_asset_product`, `ix_installations_product`, `ix_installations_linked`

### exposure_evidence  (V002)

내부 접근/외부 노출 근거 이력. append-only, 최신 근거가 현재 상태

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `installation_id` | uuid | Y |  |  |  |
| `exposure_type` | text | N |  |  |  |
| `claim` | text | N | `'UNKNOWN'` |  |  |
| `source` | text | N |  |  |  |
| `confidence` | text | N |  |  |  |
| `evidence_note` | text | Y |  |  |  |
| `checked_at` | timestamptz | N |  |  |  |
| `recorded_by` | uuid | Y |  | users(id) |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `request_key` | text | Y |  |  | 기록 요청 키. 같은 키의 재요청은 같은 근거로 처리 (V011, D-032) |

- 제약: `fk_exposure_evidence_installation`, `ck_exposure_evidence_type`, `ck_exposure_evidence_claim`, `ck_exposure_evidence_source`, `ck_exposure_evidence_confidence`, `ck_exposure_evidence_note_len`, `ck_exposure_evidence_admin_recorder`, `uq_exposure_evidence_request_key`(V011), `ck_exposure_evidence_request_key_len`(V011)

- 인덱스: `ix_exposure_evidence_asset`

- 트리거: `tr_exposure_evidence_append_only`, `tr_exposure_evidence_no_truncate`

### detection_rules  (V003)

탐지 규칙 헤더(제품·OS군 단위)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `product_id` | uuid | N |  | software_products(id) |  |
| `os_family` | text | N |  |  |  |
| `name` | text | N |  |  |  |
| `description` | text | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_detection_rules_os_family`, `ck_detection_rules_name_len`, `ck_detection_rules_description_len`, `ck_detection_rules_revision`

- 인덱스: `uq_detection_rules_product_os_name (UNIQUE)`

### detection_rule_versions  (V003)

규칙 버전. 본문 불변, 상태 DRAFT→VALIDATED→TESTED→ACTIVE→DISABLED/RETIRED

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `rule_id` | uuid | N |  | detection_rules(id) |  |
| `version_no` | integer | N |  |  |  |
| `schema_version` | integer | N |  |  |  |
| `rule_body` | jsonb | N |  |  | 구조화 규칙(JSONB). 카탈로그 프로브 ID·허용 경로 프로필·안전 패턴만 포함 |
| `limits_profile` | text | N |  |  |  |
| `state` | text | N | `'DRAFT'` |  |  |
| `author` | uuid | N |  | users(id) |  |
| `validated_at` | timestamptz | Y |  |  |  |
| `tested_at` | timestamptz | Y |  |  |  |
| `tested_run_id` | uuid | Y |  |  | 지정 개발 서버 시험 실행(scan_runs.id). FK는 V004에서 추가 |
| `activated_at` | timestamptz | Y |  |  |  |
| `activated_by` | uuid | Y |  | users(id) |  |
| `disabled_at` | timestamptz | Y |  |  |  |
| `disabled_by` | uuid | Y |  | users(id) |  |
| `created_at` | timestamptz | N | `now()` |  |  |

- 제약: `uq_detection_rule_versions_no`, `ck_detection_rule_versions_no`, `ck_detection_rule_versions_schema`, `ck_detection_rule_versions_body`, `ck_detection_rule_versions_limits`, `ck_detection_rule_versions_state`, `ck_detection_rule_versions_validated`, `ck_detection_rule_versions_tested`, `ck_detection_rule_versions_activated`, `ck_detection_rule_versions_disabled`

- 인덱스: `uq_detection_rule_versions_active (UNIQUE)`, `ix_detection_rule_versions_state`

- 트리거: `tr_detection_rule_versions_guard`

### rule_sets  (V003)

불변 규칙 묶음. 작업은 생성 시점의 ruleset을 고정 참조

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `name` | text | N |  |  |  |
| `state` | text | N | `'DRAFT'` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `activated_at` | timestamptz | Y |  |  |  |
| `activated_by` | uuid | Y |  | users(id) |  |
| `retired_at` | timestamptz | Y |  |  |  |

- 제약: `ck_rule_sets_name_len`, `ck_rule_sets_state`, `ck_rule_sets_activated`, `ck_rule_sets_retired`

- 트리거: `tr_rule_sets_guard`

### rule_set_members  (V003)

규칙 묶음 구성 버전. 묶음이 DRAFT일 때만 추가·삭제 가능

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `rule_set_id` | uuid | N |  | rule_sets(id) |  |
| `rule_version_id` | uuid | N |  | detection_rule_versions(id) |  |

- 제약: `pk_rule_set_members`

- 인덱스: `ix_rule_set_members_version`

- 트리거: `tr_rule_set_members_guard`

### workers  (V004)

수집기 워커 상태. heartbeat 만료 여부는 last_heartbeat_at으로 계산

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `worker_name` | text | N |  |  |  |
| `engine_version` | text | N |  |  |  |
| `capabilities` | jsonb | N | `CAST('{}' AS jsonb)` |  |  |
| `health` | text | N | `'ACTIVE'` |  |  |
| `active_jobs` | integer | N | `0` |  |  |
| `started_at` | timestamptz | N | `now()` |  |  |
| `last_heartbeat_at` | timestamptz | N | `now()` |  |  |

- 제약: `uq_workers_name`, `ck_workers_name_format`, `ck_workers_engine_version_len`, `ck_workers_capabilities`, `ck_workers_health`, `ck_workers_active_jobs`

### collection_schedules  (V004)

정기 수집 일정. 스케줄 기본 OFF(enabled=false)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `target_type` | text | N |  |  |  |
| `asset_id` | uuid | Y |  | assets(id) |  |
| `group_key` | text | Y |  |  |  |
| `job_type` | text | N | `'BASIC'` |  |  |
| `cadence` | text | N |  |  |  |
| `enabled` | boolean | N | `FALSE` |  |  |
| `next_run_at` | timestamptz | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_collection_schedules_target_type`, `ck_collection_schedules_target`, `ck_collection_schedules_group_key`, `ck_collection_schedules_job_type`, `ck_collection_schedules_deep_reserved`, `ck_collection_schedules_cadence`, `ck_collection_schedules_next_run`, `ck_collection_schedules_revision`

- 인덱스: `ix_collection_schedules_due`

### scan_jobs  (V004)

DB 작업 큐. PENDING→RUNNING→SUCCESS/FAILED/TIMEOUT/CANCELLED, RETRY_PENDING→PENDING

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `endpoint_id` | uuid | N |  |  |  |
| `job_type` | text | N |  |  |  |
| `ruleset_id` | uuid | Y |  | rule_sets(id) |  |
| `mode` | text | N |  |  |  |
| `priority` | text | N | `'NORMAL'` |  |  |
| `request_key` | text | N |  |  |  |
| `status` | text | N | `'PENDING'` |  |  |
| `cancel_requested` | boolean | N | `FALSE` |  | 웹의 취소 요청 플래그. 워커가 확인 후 CANCELLED로 종료 |
| `worker_id` | uuid | Y |  | workers(id) |  |
| `lease_token` | uuid | Y |  |  | claim마다 새로 발급. 결과 저장 시 현재 값과 일치해야 한다(fencing) |
| `lease_until` | timestamptz | Y |  |  |  |
| `heartbeat_at` | timestamptz | Y |  |  |  |
| `attempt` | integer | N | `0` |  |  |
| `max_attempts` | integer | N | `3` |  |  |
| `next_retry_at` | timestamptz | Y |  |  |  |
| `error_code` | text | Y |  |  |  |
| `error_detail` | text | Y |  |  |  |
| `schedule_id` | uuid | Y |  | collection_schedules(id) |  |
| `requested_by` | uuid | Y |  | users(id) |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `started_at` | timestamptz | Y |  |  |  |
| `finished_at` | timestamptz | Y |  |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |

- 제약: `fk_scan_jobs_endpoint`, `uq_scan_jobs_request_key`, `ck_scan_jobs_request_key_len`, `ck_scan_jobs_job_type`, `ck_scan_jobs_deep_reserved`, `ck_scan_jobs_mode`, `ck_scan_jobs_priority`, `ck_scan_jobs_status`, `ck_scan_jobs_attempt`, `ck_scan_jobs_running_lease`, `ck_scan_jobs_retry_at`, `ck_scan_jobs_finished`, `ck_scan_jobs_error_code`, `ck_scan_jobs_failure_code`, `ck_scan_jobs_error_detail_len`

- 인덱스: `uq_scan_jobs_active_per_asset (UNIQUE)`, `ix_scan_jobs_claim`, `ix_scan_jobs_lease`, `ix_scan_jobs_asset_created`

- 트리거: `tr_scan_jobs_guard`

### scan_runs  (V004)

작업 시도별 실행 기록. 종료(outcome 확정) 후 불변

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `job_id` | uuid | N |  | scan_jobs(id) |  |
| `attempt_no` | integer | N |  |  |  |
| `lease_token` | uuid | N |  |  |  |
| `worker_id` | uuid | N |  | workers(id) |  |
| `mode` | text | N |  |  |  |
| `started_at` | timestamptz | N | `now()` |  |  |
| `finished_at` | timestamptz | Y |  |  |  |
| `outcome` | text | Y |  |  | PARTIAL_SUCCESS는 일부 범위만 성공. ABANDONED는 lease 상실로 결과 폐기 |
| `error_code` | text | Y |  |  |  |
| `engine_version` | text | N |  |  |  |
| `policy_version` | text | N |  |  |  |
| `coverage_summary` | jsonb | Y |  |  |  |

- 제약: `uq_scan_runs_job_attempt`, `ck_scan_runs_attempt`, `ck_scan_runs_mode`, `ck_scan_runs_outcome`, `ck_scan_runs_finished`, `ck_scan_runs_error_code`, `ck_scan_runs_versions_len`, `ck_scan_runs_coverage_summary`

- 인덱스: `ix_scan_runs_job`, `ix_scan_runs_started`

- 트리거: `tr_scan_runs_guard`, `tr_scan_runs_no_truncate`

### scan_coverage  (V004)

실행별 수집 범위 결과. append-only

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `run_id` | uuid | N |  | scan_runs(id) |  |
| `probe_id` | text | N |  |  |  |
| `scope` | text | N |  |  |  |
| `outcome` | text | N |  |  |  |
| `reason_code` | text | Y |  |  |  |
| `observed_at` | timestamptz | N |  |  |  |

- 제약: `ck_scan_coverage_probe_id`, `ck_scan_coverage_scope`, `ck_scan_coverage_outcome`, `ck_scan_coverage_reason_code`, `ck_scan_coverage_reason_required`

- 인덱스: `ix_scan_coverage_run`

- 트리거: `tr_scan_coverage_fencing`, `tr_scan_coverage_append_only`, `tr_scan_coverage_no_truncate`

### evidence  (V005)

관측 증거. 비밀 제거 메타데이터+해시만 저장, append-only

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `run_id` | uuid | N |  | scan_runs(id) |  |
| `probe_id` | text | N |  |  |  |
| `rule_version_id` | uuid | Y |  | detection_rule_versions(id) |  |
| `scope` | text | N |  |  |  |
| `sanitized_metadata` | jsonb | N |  |  |  |
| `content_hash` | text | N |  |  |  |
| `observed_at` | timestamptz | N |  |  |  |

- 제약: `ck_evidence_probe_id`, `ck_evidence_scope`, `ck_evidence_metadata`, `ck_evidence_hash`

- 인덱스: `ix_evidence_run`

- 트리거: `tr_evidence_fencing`, `tr_evidence_append_only`, `tr_evidence_no_truncate`

### os_observations  (V005)

OS 자동 관측(A) 원본. 불변

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `run_id` | uuid | N |  | scan_runs(id) |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `raw_os` | text | Y |  |  |  |
| `raw_version` | text | Y |  |  |  |
| `kernel` | text | Y |  |  |  |
| `arch` | text | Y |  |  |  |
| `source` | text | N |  |  |  |
| `confidence` | text | N |  |  |  |
| `evidence_id` | uuid | Y |  | evidence(id) |  |
| `observed_at` | timestamptz | N |  |  |  |

- 제약: `ck_os_observations_lengths`, `ck_os_observations_any_value`, `ck_os_observations_source`, `ck_os_observations_confidence`

- 인덱스: `ix_os_observations_asset_observed`, `ix_os_observations_run`

- 트리거: `tr_os_observations_fencing`, `tr_os_observations_append_only`, `tr_os_observations_no_truncate`

### observations  (V005)

설치 인스턴스 자동 관측(A) 원본. 원문 버전·비교 체계·epoch/release 보존, 불변

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `run_id` | uuid | N |  | scan_runs(id) |  |
| `installation_id` | uuid | N |  | installations(id) |  |
| `raw_version` | text | N |  |  | 수집 원문 버전(표시·근거용). 비교는 version_scheme별 비교기가 수행 |
| `normalized_version` | text | Y |  |  |  |
| `version_scheme` | text | N |  |  |  |
| `epoch` | integer | Y |  |  |  |
| `release` | text | Y |  |  |  |
| `running_state` | text | N | `'UNKNOWN'` |  |  |
| `evidence_id` | uuid | Y |  | evidence(id) |  |
| `confidence` | text | N |  |  |  |
| `observed_at` | timestamptz | N |  |  |  |

- 제약: `ck_observations_raw_version_len`, `ck_observations_normalized_len`, `ck_observations_version_scheme`, `ck_observations_epoch`, `ck_observations_release_len`, `ck_observations_running_state`, `ck_observations_confidence`

- 인덱스: `ix_observations_installation_observed`, `ix_observations_run`

- 트리거: `tr_observations_fencing`, `tr_observations_append_only`, `tr_observations_no_truncate`

### latest_os  (V005)

자산별 최신 OS 관측 projection. 실패 시 마지막 정상 관측 보존(FR-010)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `asset_id` | uuid | PK |  | assets(id) |  |
| `observation_id` | uuid | Y |  | os_observations(id) |  |
| `last_success_at` | timestamptz | Y |  |  |  |
| `last_attempt_at` | timestamptz | N |  |  |  |
| `last_run_id` | uuid | Y |  | scan_runs(id) |  |
| `detection_state` | text | N |  |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |

- 제약: `ck_latest_os_detection_state`, `ck_latest_os_success`

### latest_installation  (V005)

설치별 최신 관측 projection. 미발견은 범위 내 결과일 뿐 미설치 확정 아님

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `installation_id` | uuid | PK |  | installations(id) |  |
| `observation_id` | uuid | Y |  | observations(id) |  |
| `last_success_at` | timestamptz | Y |  |  |  |
| `last_attempt_at` | timestamptz | N |  |  |  |
| `last_run_id` | uuid | Y |  | scan_runs(id) |  |
| `detection_state` | text | N |  |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |

- 제약: `ck_latest_installation_detection_state`, `ck_latest_installation_success`

- 인덱스: `ix_latest_installation_state`

### change_events  (V005)

신규·변경·삭제 후보 이벤트(FR-009). 관측 ID는 subject_type에 따라 os_observations 또는 observations를 가리킨다

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `installation_id` | uuid | Y |  |  |  |
| `subject_type` | text | N |  |  |  |
| `event_type` | text | N |  |  |  |
| `run_id` | uuid | N |  | scan_runs(id) |  |
| `old_observation_id` | uuid | Y |  |  |  |
| `new_observation_id` | uuid | Y |  |  |  |
| `coverage` | jsonb | Y |  |  |  |
| `occurred_at` | timestamptz | N | `now()` |  |  |

- 제약: `fk_change_events_installation`, `ck_change_events_subject_type`, `ck_change_events_subject`, `ck_change_events_event_type`, `ck_change_events_coverage`

- 인덱스: `ix_change_events_asset_occurred`, `ix_change_events_installation`

- 트리거: `tr_change_events_fencing`, `tr_change_events_append_only`, `tr_change_events_no_truncate`

### os_overrides  (V006)

OS 필드 수동 보정(M). 필드당 활성 1건, 해제는 active=false

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `field_code` | text | N |  |  |  |
| `manual_value` | jsonb | N |  |  |  |
| `base_observation_id` | uuid | Y |  | os_observations(id) | 보정 시점에 기준으로 본 자동 관측. 관측이 없으면 NULL(수동 등록) |
| `active` | boolean | N | `TRUE` |  |  |
| `revision` | bigint | N | `0` |  |  |
| `author` | uuid | N |  | users(id) |  |
| `reason` | text | N |  |  |  |
| `source` | text | N |  |  |  |
| `request_key` | text | N |  |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `deactivated_at` | timestamptz | Y |  |  |  |
| `deactivated_by` | uuid | Y |  | users(id) |  |

- 제약: `uq_os_overrides_request_key`, `ck_os_overrides_field_code`, `ck_os_overrides_value`, `ck_os_overrides_reason_len`, `ck_os_overrides_source`, `ck_os_overrides_request_key_len`, `ck_os_overrides_deactivation`, `ck_os_overrides_revision`

- 인덱스: `uq_os_overrides_active_field (UNIQUE)`, `ix_os_overrides_asset`

- 트리거: `tr_os_overrides_guard`, `tr_os_overrides_no_truncate`

### installation_overrides  (V006)

설치 인스턴스 필드 수동 보정(M). 필드당 활성 1건, 해제는 active=false

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `installation_id` | uuid | N |  | installations(id) |  |
| `field_code` | text | N |  |  |  |
| `manual_value` | jsonb | N |  |  |  |
| `base_observation_id` | uuid | Y |  | observations(id) |  |
| `active` | boolean | N | `TRUE` |  |  |
| `revision` | bigint | N | `0` |  |  |
| `author` | uuid | N |  | users(id) |  |
| `reason` | text | N |  |  |  |
| `source` | text | N |  |  |  |
| `request_key` | text | N |  |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `deactivated_at` | timestamptz | Y |  |  |  |
| `deactivated_by` | uuid | Y |  | users(id) |  |

- 제약: `uq_installation_overrides_request_key`, `ck_installation_overrides_field_code`, `ck_installation_overrides_value`, `ck_installation_overrides_reason_len`, `ck_installation_overrides_source`, `ck_installation_overrides_request_key_len`, `ck_installation_overrides_deactivation`, `ck_installation_overrides_revision`

- 인덱스: `uq_installation_overrides_active_field (UNIQUE)`, `ix_installation_overrides_installation`

- 트리거: `tr_installation_overrides_guard`, `tr_installation_overrides_no_truncate`

### override_events  (V006)

보정 생성·재수정·해제·연결 이력(수정자/사유/출처/시각). append-only

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `subject_type` | text | N |  |  |  |
| `subject_id` | uuid | N |  |  |  |
| `override_id` | uuid | N |  |  | subject_type에 따라 os_overrides 또는 installation_overrides의 ID |
| `field_code` | text | N |  |  |  |
| `event_type` | text | N |  |  |  |
| `previous_value` | jsonb | Y |  |  |  |
| `next_value` | jsonb | Y |  |  |  |
| `actor` | uuid | N |  | users(id) |  |
| `source` | text | N |  |  |  |
| `reason` | text | N |  |  |  |
| `request_key` | text | N |  |  |  |
| `correlation_id` | text | Y |  |  |  |
| `occurred_at` | timestamptz | N | `now()` |  |  |

- 제약: `ck_override_events_subject_type`, `ck_override_events_field_code`, `ck_override_events_event_type`, `ck_override_events_source`, `ck_override_events_reason_len`, `ck_override_events_request_key_len`, `ck_override_events_values_size`

- 인덱스: `ix_override_events_subject`, `ix_override_events_actor`

- 트리거: `tr_override_events_append_only`, `tr_override_events_no_truncate`

### reconciliation  (V006)

필드별 비교·검토 상태 projection. 계산 로직은 DEV-06 서비스(D-011)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `subject_type` | text | N |  |  |  |
| `subject_id` | uuid | N |  |  |  |
| `field_code` | text | N |  |  |  |
| `comparison_state` | text | N |  |  |  |
| `review_state` | text | N | `'NONE'` |  |  |
| `observation_id` | uuid | Y |  |  | 비교 기준 자동 관측 ID(subject_type에 따라 os_observations 또는 observations) |
| `override_id` | uuid | Y |  |  |  |
| `override_revision` | bigint | Y |  |  |  |
| `has_manual_override` | boolean | N | `FALSE` |  |  |
| `ever_manually_edited` | boolean | N | `FALSE` |  | 한 번이라도 수동 보정된 적이 있으면 true. 일치해도 유지 |
| `checked_at` | timestamptz | N | `now()` |  |  |
| `revision` | bigint | N | `0` |  |  |

- 제약: `pk_reconciliation`, `ck_reconciliation_subject_type`, `ck_reconciliation_field_code`, `ck_reconciliation_comparison_state`, `ck_reconciliation_review_state`, `ck_reconciliation_manual_flags`, `ck_reconciliation_revision`

- 인덱스: `ix_reconciliation_states`

### reconciliation_events  (V006)

정합성 상태 전이·검토 처리 이력. basis에 기준 관측 ID·보정 revision 보존. append-only

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `subject_type` | text | N |  |  |  |
| `subject_id` | uuid | N |  |  |  |
| `field_code` | text | N |  |  |  |
| `event_type` | text | N |  |  |  |
| `from_comparison_state` | text | Y |  |  |  |
| `to_comparison_state` | text | N |  |  |  |
| `from_review_state` | text | Y |  |  |  |
| `to_review_state` | text | N |  |  |  |
| `basis` | jsonb | N |  |  |  |
| `actor` | uuid | Y |  | users(id) |  |
| `reason` | text | Y |  |  |  |
| `request_key` | text | Y |  |  |  |
| `occurred_at` | timestamptz | N | `now()` |  |  |

- 제약: `ck_reconciliation_events_subject_type`, `ck_reconciliation_events_event_type`, `ck_reconciliation_events_states`, `ck_reconciliation_events_review_actor`, `ck_reconciliation_events_basis`, `ck_reconciliation_events_request_key_len`

- 인덱스: `ix_reconciliation_events_subject`

- 트리거: `tr_reconciliation_events_append_only`, `tr_reconciliation_events_no_truncate`

### security_issues  (V007)

신규 보안 이슈(조사 기준). 취약점 DB 자체 운영은 범위 밖

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `external_id` | text | Y |  |  |  |
| `title` | text | N |  |  |  |
| `source_url` | text | N |  |  |  |
| `state` | text | N | `'NEW'` |  |  |
| `owner_name` | text | Y |  |  |  |
| `condition_revision` | integer | N | `1` |  | 현재 조건 세트 revision. 조건 변경 시 증가하고 이전 조건은 보존 |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_security_issues_external_id`, `ck_security_issues_title_len`, `ck_security_issues_source_url`, `ck_security_issues_state`, `ck_security_issues_owner_name`, `ck_security_issues_condition_revision`, `ck_security_issues_revision`

- 인덱스: `uq_security_issues_external_id (UNIQUE)`, `ix_security_issues_state`

### issue_conditions  (V007)

이슈 영향 조건(제품·비교 체계·버전 구간). revision 단위 불변

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `issue_id` | uuid | N |  | security_issues(id) |  |
| `condition_revision` | integer | N |  |  |  |
| `product_id` | uuid | N |  | software_products(id) |  |
| `version_scheme` | text | N |  |  |  |
| `lower_bound` | text | Y |  |  |  |
| `lower_inclusive` | boolean | N | `TRUE` |  |  |
| `upper_bound` | text | Y |  |  |  |
| `upper_inclusive` | boolean | N | `FALSE` |  |  |
| `os_family` | text | Y |  |  |  |
| `env` | text | Y |  |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | Y |  | users(id) |  |

- 제약: `ck_issue_conditions_revision`, `ck_issue_conditions_version_scheme`, `ck_issue_conditions_bounds`, `ck_issue_conditions_os_family`, `ck_issue_conditions_env`

- 인덱스: `ix_issue_conditions_issue`

- 트리거: `tr_issue_conditions_append_only`, `tr_issue_conditions_no_truncate`

### issue_search_runs  (V007)

이슈 조건 검색 스냅샷. 기본 BOTH(자동/관리 중 하나라도 일치하면 후보)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `issue_id` | uuid | N |  | security_issues(id) |  |
| `condition_revision` | integer | N |  |  |  |
| `source_mode` | text | N | `'BOTH'` |  |  |
| `query_at` | timestamptz | N | `now()` |  |  |
| `requested_by` | uuid | N |  | users(id) |  |
| `request_key` | text | N |  |  |  |
| `candidate_count` | integer | N | `0` |  |  |
| `needs_review_count` | integer | N | `0` |  |  |

- 제약: `uq_issue_search_runs_request_key`, `ck_issue_search_runs_source_mode`, `ck_issue_search_runs_counts`, `ck_issue_search_runs_request_key_len`

- 인덱스: `ix_issue_search_runs_issue`

- 트리거: `tr_issue_search_runs_append_only`, `tr_issue_search_runs_no_truncate`

### issue_candidates  (V007)

검색 스냅샷의 후보·확인 필요 항목. 한 대상이 두 목록에 모두 있을 수 있다

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `search_run_id` | uuid | N |  | issue_search_runs(id) |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `installation_id` | uuid | Y |  |  |  |
| `match_state` | text | N |  |  |  |
| `reasons` | text[] | N |  |  | 후보/확인 필요 사유 코드 목록(D-012) |
| `basis_observation_id` | uuid | Y |  | observations(id) |  |
| `basis_override_id` | uuid | Y |  | installation_overrides(id) |  |
| `auto_value` | text | Y |  |  |  |
| `effective_value` | text | Y |  |  |  |

- 제약: `fk_issue_candidates_installation`, `ck_issue_candidates_match_state`, `ck_issue_candidates_reasons`, `ck_issue_candidates_values_len`

- 인덱스: `uq_issue_candidates_target (UNIQUE)`, `ix_issue_candidates_installation`

- 트리거: `tr_issue_candidates_append_only`, `tr_issue_candidates_no_truncate`

### assessments  (V007)

이슈별 대상 영향 판단·조치 현재 상태. 변경 이력은 assessment_events

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `issue_id` | uuid | N |  | security_issues(id) |  |
| `asset_id` | uuid | N |  | assets(id) |  |
| `installation_id` | uuid | Y |  |  |  |
| `basis_search_run_id` | uuid | Y |  | issue_search_runs(id) |  |
| `impact_state` | text | N | `'NEEDS_REVIEW'` |  | AFFECTED는 관리자 근거 필수(D-012). 자동 취약 확정 금지 |
| `action_state` | text | N | `'NOT_STARTED'` |  |  |
| `reason` | text | Y |  |  |  |
| `evidence` | jsonb | Y |  |  |  |
| `verification_evidence` | jsonb | Y |  |  |  |
| `owner_name` | text | Y |  |  |  |
| `due_at` | timestamptz | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | N |  | users(id) |  |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | N |  | users(id) |  |

- 제약: `uq_assessments_target`, `fk_assessments_installation`, `ck_assessments_impact_state`, `ck_assessments_action_state`, `ck_assessments_owner_name`, `ck_assessments_reason_len`, `ck_assessments_impact_reason`, `ck_assessments_completed_evidence`, `ck_assessments_evidence_size`, `ck_assessments_revision`

- 인덱스: `ix_assessments_issue_state`, `ix_assessments_asset`

### assessment_events  (V007)

판단·조치·재검증 이력. append-only

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `assessment_id` | uuid | N |  | assessments(id) |  |
| `from_impact_state` | text | Y |  |  |  |
| `to_impact_state` | text | N |  |  |  |
| `from_action_state` | text | Y |  |  |  |
| `to_action_state` | text | N |  |  |  |
| `reason` | text | N |  |  |  |
| `evidence` | jsonb | Y |  |  |  |
| `actor` | uuid | N |  | users(id) |  |
| `request_key` | text | N |  |  |  |
| `occurred_at` | timestamptz | N | `now()` |  |  |

- 제약: `uq_assessment_events_request_key`, `ck_assessment_events_states`, `ck_assessment_events_reason_len`, `ck_assessment_events_evidence_size`, `ck_assessment_events_request_key_len`

- 인덱스: `ix_assessment_events_assessment`

- 트리거: `tr_assessment_events_append_only`, `tr_assessment_events_no_truncate`

### import_batches  (V007)

엑셀 업로드 검증·확정 단위. 파일 원본은 저장하지 않음, 만료 후 확정 불가

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `template_type` | text | N |  |  |  |
| `template_version` | text | N |  |  |  |
| `owner_user_id` | uuid | N |  | users(id) |  |
| `status` | text | N | `'UPLOADED'` |  |  |
| `original_filename` | text | N |  |  |  |
| `file_sha256` | text | N |  |  |  |
| `file_size_bytes` | bigint | N |  |  |  |
| `row_count` | integer | N | `0` |  |  |
| `error_count` | integer | N | `0` |  |  |
| `warning_count` | integer | N | `0` |  |  |
| `commit_request_key` | text | Y |  |  |  |
| `expires_at` | timestamptz | N |  |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `validated_at` | timestamptz | Y |  |  |  |
| `committed_at` | timestamptz | Y |  |  |  |
| `revision` | bigint | N | `0` |  |  |

- 제약: `uq_import_batches_commit_request_key`, `ck_import_batches_template_type`, `ck_import_batches_template_version`, `ck_import_batches_status`, `ck_import_batches_filename`, `ck_import_batches_sha256`, `ck_import_batches_file_size`, `ck_import_batches_counts`, `ck_import_batches_validated`, `ck_import_batches_committed`, `ck_import_batches_commit_key_len`, `ck_import_batches_revision`

- 인덱스: `ix_import_batches_owner`, `ix_import_batches_expires`

### import_rows  (V007)

엑셀 행별 검증 결과. 오류행 다운로드 근거

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `batch_id` | uuid | N |  | import_batches(id) |  |
| `row_no` | integer | N |  |  |  |
| `operation` | text | N |  |  |  |
| `status` | text | N |  |  |  |
| `target_id` | uuid | Y |  |  |  |
| `expected_revision` | bigint | Y |  |  |  |
| `validated_payload` | jsonb | Y |  |  |  |
| `errors` | jsonb | Y |  |  |  |

- 제약: `uq_import_rows_batch_row`, `ck_import_rows_row_no`, `ck_import_rows_operation`, `ck_import_rows_status`, `ck_import_rows_target`, `ck_import_rows_payload`, `ck_import_rows_error_detail`

### saved_filters  (V007)

사용자별 저장 검색 조건(민감정보·SQL 조각 저장 금지)

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `uuidv7()` |  |  |
| `owner_user_id` | uuid | N |  | users(id) |  |
| `screen_code` | text | N |  |  |  |
| `name` | text | N |  |  |  |
| `filter_json` | jsonb | N |  |  |  |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `updated_at` | timestamptz | N | `now()` |  |  |

- 제약: `ck_saved_filters_screen_code`, `ck_saved_filters_name_len`, `ck_saved_filters_json`, `ck_saved_filters_revision`

- 인덱스: `uq_saved_filters_owner_screen_name (UNIQUE)`


## 6. 역할별 권한 (V008, D-017)

기준: `V008__runtime_role_grants.sql`. 아래 표는 V008을 파싱해 생성했다. `p27_migration`은 모든 테이블의 소유자(DDL 전용)이며 표에 넣지 않았다.

### 6.1 원칙

| 항목 | 내용 | 근거 |
|---|---|---|
| 부여 단위 | 테이블 전체가 아니라 필요한 명령·컬럼만 허용. 목록에 없는 컬럼(id, created_at, occurred_at, scan_runs.started_at 등)은 DB 기본값만 쓴다 | D-017-1 |
| 웹 | 관측 원본(`scan_runs`, `scan_coverage`, `evidence`, `os_observations`, `observations`, `change_events`, `latest_*`)은 조회만. `scan_jobs`는 INSERT(요청 컬럼)만, 취소는 `request_scan_job_cancel(uuid)` 함수로만 | T-28, D-017-2 |
| 수집기 | 보정(`os_overrides`, `installation_overrides`, `override_events`)은 조회 또는 권한 없음. 작업 생성 불가(WP-08-02에서 결정). 자산은 수집에 필요한 컬럼만 조회 | T-28, D-017-3·4 |
| DELETE | `user_roles`, `rule_set_members`, `saved_filters`(웹)만 | D-017-1 |
| 함수 | `assert_run_writable(uuid)`: 수집기만 EXECUTE(PUBLIC 회수). `request_scan_job_cancel(uuid)`: 웹만 EXECUTE, SECURITY DEFINER(`search_path = app, pg_temp`) | D-017-2 |
| 보호 트리거 | 권한과 별개로 모든 계정(소유자 포함)에 적용된다 | D-011-4 |

### 6.2 애플리케이션 구현 시 주의

- INSERT 목록에 권한 없는 컬럼을 넣으면 값이 NULL이어도 `permission denied`가 난다. 기본값 컬럼은 INSERT 목록에서 빼고, 선택 컬럼은 값이 있을 때만 넣는다(예: `AuditLogMapper.xml`).
- `INSERT ... RETURNING`은 반환 컬럼의 SELECT 권한이 필요하다. 수집기는 `audit_logs` 조회 권한이 없으므로 RETURNING을 쓰지 않는다.
- `SELECT ... FOR UPDATE/SHARE`는 잠그는 테이블의 UPDATE 권한(컬럼 1개 이상)이 필요하다. 웹은 `scan_jobs` UPDATE가 없으므로 작업 행을 잠글 수 없다(취소 함수 사용).
- `ON CONFLICT DO UPDATE`(예: `latest_*` upsert)는 갱신 컬럼의 UPDATE 권한이 필요하다.
- 수집기의 `assets`, `asset_endpoints` 조회는 컬럼 단위라 `SELECT *`를 쓸 수 없다. 필요한 컬럼을 나열한다.
- 권한을 바꿀 때는 런타임 계정에 직접 GRANT하지 않고 새 migration으로 추가한다.
- 새로 만드는 일반 함수(트리거 함수 제외)는 PUBLIC EXECUTE를 회수하고 필요한 계정에만 부여한다.
- 모든 함수(트리거 함수 포함)는 정의할 때 `SET search_path = app, pg_temp`를 붙인다. 붙이지 않으면 search_path에 `app`이 없는 세션(관리자 계정, pg_dump 복원)에서 테이블을 찾지 못한다(V009에서 기존 함수 일괄 고정).

### 6.3 테이블별 권한

`전체`는 테이블 단위, 컬럼 이름은 컬럼 단위 권한이다. `-`는 권한 없음.

| 테이블 | 역할 | SELECT | INSERT | UPDATE | DELETE |
|---|---|---|---|---|---|
| `roles` | web | 전체 | - | - | - |
| `roles` | collector | - | - | - | - |
| `users` | web | 전체 | `login_id`, `display_name`, `password_hash`, `enabled`, `password_changed_at` | `display_name`, `password_hash`, `enabled`, `password_changed_at`, `last_login_at`, `revision`, `updated_at`, `failed_login_count`(V010), `locked_until`(V010) | - |
| `users` | collector | - | - | - | - |
| `user_roles` | web | 전체 | `user_id`, `role_code`, `granted_by` | - | 전체 |
| `user_roles` | collector | - | - | - | - |
| `app_settings` | web | 전체 | `setting_key`, `value_json`, `description`, `updated_by` | `value_json`, `description`, `revision`, `updated_at`, `updated_by` | - |
| `app_settings` | collector | - | - | - | - |
| `audit_logs` | web | 전체 | `actor_user_id`, `actor_label`, `action`, `object_type`, `object_id`, `outcome`, `source_ip`, `correlation_id`, `request_key`, `detail` | - | - |
| `audit_logs` | collector | - | `actor_label`, `action`, `object_type`, `object_id`, `outcome`, `correlation_id`, `detail` | - | - |
| `assets` | web | 전체 | `name`, `address`, `os_family`, `env`, `owner_name`, `criticality`, `description`, `created_by`, `updated_by`, `create_request_key`(V011), `active`(V011), `deactivated_at`(V011), `deactivated_reason`(V011) | `name`, `address`, `os_family`, `env`, `owner_name`, `criticality`, `description`, `active`, `deactivated_at`, `deactivated_reason`, `revision`, `updated_at`, `updated_by` | - |
| `assets` | collector | `id`, `name`, `address`, `os_family`, `env`, `active`, `revision` | - | - | - |
| `asset_endpoints` | web | 전체 | `asset_id`, `os_family`, `protocol`, `port`, `network_zone`, `credential_ref`, `identity_fingerprint`, `identity_verified_at`, `identity_verified_by`, `authorization_ref`, `enabled`, `created_by`, `updated_by` | `protocol`, `port`, `network_zone`, `credential_ref`, `identity_fingerprint`, `identity_verified_at`, `identity_verified_by`, `authorization_ref`, `enabled`, `revision`, `updated_at`, `updated_by` | - |
| `asset_endpoints` | collector | `id`, `asset_id`, `os_family`, `protocol`, `port`, `network_zone`, `credential_ref`, `identity_fingerprint`, `identity_verified_at`, `authorization_ref`, `enabled`, `revision` | - | - | - |
| `software_products` | web | 전체 | `vendor`, `canonical_name`, `category`, `version_scheme`, `support_level`, `description`, `created_by`, `updated_by`, `create_request_key`(V011) | `vendor`, `canonical_name`, `category`, `version_scheme`, `support_level`, `description`, `revision`, `updated_at`, `updated_by` | - |
| `software_products` | collector | 전체 | - | - | - |
| `product_aliases` | web | 전체 | `product_id`, `alias`, `scheme`, `mapping_revision`, `approved_flag`, `approved_at`, `approved_by`, `created_by` | `product_id`, `mapping_revision`, `approved_flag`, `approved_at`, `approved_by` | - |
| `product_aliases` | collector | 전체 | - | - | - |
| `installations` | web | 전체 | `asset_id`, `product_id`, `origin`, `locator_key`, `package_id`, `install_path`, `lifecycle`, `linked_installation_id`, `created_by`, `updated_by` | `lifecycle`, `linked_installation_id`, `revision`, `updated_at`, `updated_by` | - |
| `installations` | collector | 전체 | `asset_id`, `product_id`, `origin`, `locator_key`, `package_id`, `install_path`, `lifecycle`, `first_seen_at` | `package_id`, `install_path`, `lifecycle`, `first_seen_at`, `revision`, `updated_at` | - |
| `exposure_evidence` | web | 전체 | `asset_id`, `installation_id`, `exposure_type`, `claim`, `source`, `confidence`, `evidence_note`, `checked_at`, `recorded_by`, `request_key`(V011) | - | - |
| `exposure_evidence` | collector | - | `asset_id`, `installation_id`, `exposure_type`, `claim`, `source`, `confidence`, `evidence_note`, `checked_at` | - | - |
| `detection_rules` | web | 전체 | `product_id`, `os_family`, `name`, `description`, `created_by`, `updated_by` | `name`, `description`, `revision`, `updated_at`, `updated_by` | - |
| `detection_rules` | collector | 전체 | - | - | - |
| `detection_rule_versions` | web | 전체 | `rule_id`, `version_no`, `schema_version`, `rule_body`, `limits_profile`, `author` | `schema_version`, `rule_body`, `limits_profile`, `state`, `validated_at`, `tested_at`, `tested_run_id`, `activated_at`, `activated_by`, `disabled_at`, `disabled_by` | - |
| `detection_rule_versions` | collector | 전체 | - | - | - |
| `rule_sets` | web | 전체 | `name`, `created_by` | `name`, `state`, `activated_at`, `activated_by`, `retired_at` | - |
| `rule_sets` | collector | 전체 | - | - | - |
| `rule_set_members` | web | 전체 | 전체 | - | 전체 |
| `rule_set_members` | collector | 전체 | - | - | - |
| `workers` | web | 전체 | - | - | - |
| `workers` | collector | 전체 | `worker_name`, `engine_version`, `capabilities`, `health`, `active_jobs` | `engine_version`, `capabilities`, `health`, `active_jobs`, `started_at`, `last_heartbeat_at` | - |
| `collection_schedules` | web | 전체 | `target_type`, `asset_id`, `group_key`, `job_type`, `cadence`, `enabled`, `next_run_at`, `created_by`, `updated_by` | `target_type`, `asset_id`, `group_key`, `job_type`, `cadence`, `enabled`, `next_run_at`, `revision`, `updated_at`, `updated_by` | - |
| `collection_schedules` | collector | 전체 | - | - | - |
| `scan_jobs` | web | 전체 | `asset_id`, `endpoint_id`, `job_type`, `ruleset_id`, `mode`, `priority`, `request_key`, `schedule_id`, `requested_by` | - | - |
| `scan_jobs` | collector | 전체 | - | `status`, `worker_id`, `lease_token`, `lease_until`, `heartbeat_at`, `attempt`, `next_retry_at`, `error_code`, `error_detail`, `started_at`, `finished_at` | - |
| `scan_runs` | web | 전체 | - | - | - |
| `scan_runs` | collector | 전체 | `job_id`, `attempt_no`, `lease_token`, `worker_id`, `mode`, `engine_version`, `policy_version`, `coverage_summary` | `finished_at`, `outcome`, `error_code`, `coverage_summary` | - |
| `scan_coverage` | web | 전체 | - | - | - |
| `scan_coverage` | collector | 전체 | `run_id`, `probe_id`, `scope`, `outcome`, `reason_code`, `observed_at` | - | - |
| `evidence` | web | 전체 | - | - | - |
| `evidence` | collector | 전체 | `run_id`, `probe_id`, `rule_version_id`, `scope`, `sanitized_metadata`, `content_hash`, `observed_at` | - | - |
| `os_observations` | web | 전체 | - | - | - |
| `os_observations` | collector | 전체 | `run_id`, `asset_id`, `raw_os`, `raw_version`, `kernel`, `arch`, `source`, `confidence`, `evidence_id`, `observed_at` | - | - |
| `observations` | web | 전체 | - | - | - |
| `observations` | collector | 전체 | `run_id`, `installation_id`, `raw_version`, `normalized_version`, `version_scheme`, `epoch`, `release`, `running_state`, `evidence_id`, `confidence`, `observed_at` | - | - |
| `latest_os` | web | 전체 | - | - | - |
| `latest_os` | collector | 전체 | `asset_id`, `observation_id`, `last_success_at`, `last_attempt_at`, `last_run_id`, `detection_state`, `updated_at` | `observation_id`, `last_success_at`, `last_attempt_at`, `last_run_id`, `detection_state`, `updated_at` | - |
| `latest_installation` | web | 전체 | - | - | - |
| `latest_installation` | collector | 전체 | `installation_id`, `observation_id`, `last_success_at`, `last_attempt_at`, `last_run_id`, `detection_state`, `updated_at` | `observation_id`, `last_success_at`, `last_attempt_at`, `last_run_id`, `detection_state`, `updated_at` | - |
| `change_events` | web | 전체 | - | - | - |
| `change_events` | collector | 전체 | `asset_id`, `installation_id`, `subject_type`, `event_type`, `run_id`, `old_observation_id`, `new_observation_id`, `coverage` | - | - |
| `os_overrides` | web | 전체 | `asset_id`, `field_code`, `manual_value`, `base_observation_id`, `author`, `reason`, `source`, `request_key` | `active`, `revision`, `deactivated_at`, `deactivated_by` | - |
| `os_overrides` | collector | 전체 | - | - | - |
| `installation_overrides` | web | 전체 | `installation_id`, `field_code`, `manual_value`, `base_observation_id`, `author`, `reason`, `source`, `request_key` | `active`, `revision`, `deactivated_at`, `deactivated_by` | - |
| `installation_overrides` | collector | 전체 | - | - | - |
| `override_events` | web | 전체 | `subject_type`, `subject_id`, `override_id`, `field_code`, `event_type`, `previous_value`, `next_value`, `actor`, `source`, `reason`, `request_key`, `correlation_id` | - | - |
| `override_events` | collector | - | - | - | - |
| `reconciliation` | web | 전체 | `subject_type`, `subject_id`, `field_code`, `comparison_state`, `review_state`, `observation_id`, `override_id`, `override_revision`, `has_manual_override`, `ever_manually_edited`, `checked_at` | `comparison_state`, `review_state`, `observation_id`, `override_id`, `override_revision`, `has_manual_override`, `ever_manually_edited`, `checked_at`, `revision` | - |
| `reconciliation` | collector | 전체 | `subject_type`, `subject_id`, `field_code`, `comparison_state`, `review_state`, `observation_id`, `override_id`, `override_revision`, `has_manual_override`, `ever_manually_edited`, `checked_at` | `comparison_state`, `review_state`, `observation_id`, `override_id`, `override_revision`, `has_manual_override`, `ever_manually_edited`, `checked_at`, `revision` | - |
| `reconciliation_events` | web | 전체 | `subject_type`, `subject_id`, `field_code`, `event_type`, `from_comparison_state`, `to_comparison_state`, `from_review_state`, `to_review_state`, `basis`, `actor`, `reason`, `request_key` | - | - |
| `reconciliation_events` | collector | - | `subject_type`, `subject_id`, `field_code`, `event_type`, `from_comparison_state`, `to_comparison_state`, `from_review_state`, `to_review_state`, `basis` | - | - |
| `security_issues` | web | 전체 | `external_id`, `title`, `source_url`, `state`, `owner_name`, `created_by`, `updated_by` | `external_id`, `title`, `source_url`, `state`, `owner_name`, `condition_revision`, `revision`, `updated_at`, `updated_by` | - |
| `security_issues` | collector | - | - | - | - |
| `issue_conditions` | web | 전체 | `issue_id`, `condition_revision`, `product_id`, `version_scheme`, `lower_bound`, `lower_inclusive`, `upper_bound`, `upper_inclusive`, `os_family`, `env`, `created_by` | - | - |
| `issue_conditions` | collector | - | - | - | - |
| `issue_search_runs` | web | 전체 | `issue_id`, `condition_revision`, `source_mode`, `requested_by`, `request_key`, `candidate_count`, `needs_review_count` | - | - |
| `issue_search_runs` | collector | - | - | - | - |
| `issue_candidates` | web | 전체 | `search_run_id`, `asset_id`, `installation_id`, `match_state`, `reasons`, `basis_observation_id`, `basis_override_id`, `auto_value`, `effective_value` | - | - |
| `issue_candidates` | collector | - | - | - | - |
| `assessments` | web | 전체 | `issue_id`, `asset_id`, `installation_id`, `basis_search_run_id`, `impact_state`, `action_state`, `reason`, `evidence`, `verification_evidence`, `owner_name`, `due_at`, `created_by`, `updated_by` | `basis_search_run_id`, `impact_state`, `action_state`, `reason`, `evidence`, `verification_evidence`, `owner_name`, `due_at`, `revision`, `updated_at`, `updated_by` | - |
| `assessments` | collector | - | - | - | - |
| `assessment_events` | web | 전체 | `assessment_id`, `from_impact_state`, `to_impact_state`, `from_action_state`, `to_action_state`, `reason`, `evidence`, `actor`, `request_key` | - | - |
| `assessment_events` | collector | - | - | - | - |
| `import_batches` | web | 전체 | `template_type`, `template_version`, `owner_user_id`, `original_filename`, `file_sha256`, `file_size_bytes`, `row_count`, `error_count`, `warning_count`, `expires_at` | `status`, `row_count`, `error_count`, `warning_count`, `commit_request_key`, `validated_at`, `committed_at`, `revision` | - |
| `import_batches` | collector | - | - | - | - |
| `import_rows` | web | 전체 | `batch_id`, `row_no`, `operation`, `status`, `target_id`, `expected_revision`, `validated_payload`, `errors` | - | - |
| `import_rows` | collector | - | - | - | - |
| `saved_filters` | web | 전체 | `owner_user_id`, `screen_code`, `name`, `filter_json` | `name`, `filter_json`, `revision`, `updated_at` | 전체 |
| `saved_filters` | collector | - | - | - | - |

## 7. 변경 이력

| 날짜 | 내용 | 근거 |
|---|---|---|
| 2026-11-30 | 최초 작성. V001~V007 반영, 독립 소스 검토 지적 7건 반영 | D-011, D-012 |
| 2026-11-30 | 담당자 컬럼(자산·이슈·판단) users FK 제거, `owner_name` 텍스트로 변경 | D-015 |
| 2026-11-30 | 6절 역할별 권한 추가(V008, 작업 취소 함수 포함) | D-017 |
| 2026-11-30 | V009: 기존 함수 9개 search_path 고정(관리자 계정에서 트리거 42P01 결함 수정) | D-011-4, T-32 |
| 2026-12-01 | V010: `users.failed_login_count`, `users.locked_until` 추가, `p27_web` 두 컬럼 UPDATE 권한(로그인 실패 잠금) | D-022, WP-02-01 |
| 2026-12-01 | V011: `assets`·`software_products`에 `create_request_key`, `exposure_evidence`에 `request_key` 추가(유일, 8~128자), `p27_web` 세 컬럼 INSERT 권한(신규 등록 중복 요청 방지), `assets.active`·`deactivated_at`·`deactivated_reason` INSERT 권한(등록 시 활성 여부 지정) | D-027, D-032, WP-02-02 |
