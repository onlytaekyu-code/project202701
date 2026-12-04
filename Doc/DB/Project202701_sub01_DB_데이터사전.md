# Project202701 DB 데이터 사전 (sub01 기준)

- 작성일: 2026-12-02
- 작성: Claude Code (sub01 DEV-00)
- 관련: sub01 §6.1·§6.2, 결정 D-033·D-035·D-036·D-038, 환경 명세 `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`
- 기준 소스: `db-migration/src/main/resources/db/migration/V001~V013` (사본 `Doc/DB/sql`)
- 상태: V001~V005 VERIFIED (2026-12-02, D-054 수정 전 파일·PostgreSQL 18 기준). D-054 수정 후 로컬 DB(PostgreSQL 13 이상, D-053) 재구성 확인과 V006~V010은 IMPLEMENTED, 개발자 적용·확인 대기(sub01 DEV-02, D-060, D-062). V011~V013은 IMPLEMENTED, 개발자 적용·확인 대기(sub01 DEV-03, D-063·D-064)

## 0. 범위

- 스키마 `app`의 테이블·컬럼·제약·트리거·런타임 권한을 설명한다. sub01 업무 테이블은 DEV-01(공지)부터 단계별로 추가하며 그때 이 문서에 넣는다.
- 공통 테이블(사용자·역할·설정·감사)은 이전 계획 migration(`db/migration-legacy`)의 V001+V009+V010 적용 결과와 같은 구조다(D-038). 다른 점은 `roles` 설명 문구(sub01 §2.2)뿐이다. 기존 데이터 사전: `Doc/261202/DB/Project202701_DB_데이터사전.md`.

## 1. 공통 규칙

| 항목 | 규칙 | 근거 |
|---|---|---|
| 기본 키 | `uuid DEFAULT gen_uuid_v7()` (V001 정의 SQL 함수, UUIDv7 형식, PostgreSQL 13 이상. 18 전용 내장 `uuidv7()`은 쓰지 않는다, D-054). 코드표는 자연 키. 표시용 코드(예: `system_code`)는 별도 UNIQUE 불변 키 | D-011, sub01 §6.1 |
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
| 공지 업로드 | `upload_batch` | V003, V004, V014 | 삭제 없음. 업로드 시도 1건 = 1행, 같은 파일·기준월 재업로드는 `DUPLICATE` 행, 형식 검사 거부는 `FAILED` 행(V014) |
| 공지 적재 | `import_mapping`, `advisory_receipt` | V004 | 양식은 버전 보존, 수신 행 append-only |
| 공지·추출 후보 | `advisory`, `advisory_revision`, `advisory_cve_candidate`, `advisory_affected_candidate` | V005, V007, V008 | 공지·판 삭제 없음. 후보는 초안(DRAFT) 판을 다시 추출할 때만 지우고 새로 넣는다 |
| 표준 제품 | `product_category`, `product_master`, `product_master_history`, `product_alias` | V006 | 삭제 없음(상태 ACTIVE/INACTIVE). 이력 append-only |
| 공지 편집·승인 규칙 | `advisory_draft`, `product_request`, `vulnerability`, `vulnerability_internal_seq`, `advisory_vulnerability`, `affected_product`, `affected_product_vulnerability`, `affected_version_rule` | V007, V008 | 편집본은 DRAFT 판만 갱신. 승인 규칙은 삭제·수정 없음(재검토 표시·효력 종료만) |
| 조직·시스템 | `company`, `organization_team`, `system_code_seq`, `system_master`, `organization_history` | V011 | 하위 항목이 없을 때만 관리자가 삭제(D-063-3), 그 밖에는 상태로 관리. 이관·이름 변경에도 ID·코드 불변. 이력 append-only(대상 삭제 후에도 남도록 FK 없음) |
| 자산·설치 제품 | `asset_type`, `asset_code_seq`, `asset`, `asset_history`, `asset_software`, `asset_software_history` | V012 | 자산은 설치 제품이 없을 때만 관리자가 삭제. 설치 제품은 삭제 없음(상태·점검 포함으로 관리). 이력 append-only |
| 공통코드 | `product_category`(V013 컬럼 추가), `asset_type`, `code_history` | V013 | 코드 값 불변, 라벨·순서·사용 여부만 변경. 삭제 없음. 예약 코드(`OS`, `LOGICAL`)는 사용 중지 불가 |

## 3. 무결성 보호 (트리거)

모든 트리거는 테이블 소유자(`p27_migration`)를 포함한 모든 계정에 적용된다. 위반 시 SQLSTATE `55000`과 아래 메시지 접두어로 실패한다. 원문 메시지를 사용자에게 그대로 보여주지 않는다.

| 메시지 접두어 | 발생 조건 | 대상 |
|---|---|---|
| `P27_APPEND_ONLY` | append-only 테이블 UPDATE/DELETE/TRUNCATE | `audit_logs`, `advisory_receipt`, `product_master_history`(V006), `organization_history`(V011), `asset_history`·`asset_software_history`(V012), `code_history`(V013) |

## 4. 역할별 권한 (V002)

`p27_migration`은 모든 객체의 소유자(DDL 전용)이며 표에 넣지 않았다. 수집기 계정은 없다(D-038). `전체`는 테이블 단위, 컬럼 이름은 컬럼 단위 권한이다. `-`는 권한 없음.

| 테이블 | SELECT | INSERT | UPDATE | DELETE |
|---|---|---|---|---|
| `roles` | 전체 | - | - | - |
| `users` | 전체 | `login_id`, `display_name`, `password_hash`, `enabled`, `password_changed_at` | `display_name`, `password_hash`, `enabled`, `password_changed_at`, `last_login_at`, `failed_login_count`, `locked_until`, `revision`, `updated_at` | - |
| `user_roles` | 전체 | `user_id`, `role_code`, `granted_by` | - | 전체 |
| `app_settings` | 전체 | `setting_key`, `value_json`, `description`, `updated_by` | `value_json`, `description`, `revision`, `updated_at`, `updated_by` | - |
| `audit_logs` | 전체 | `actor_user_id`, `actor_label`, `action`, `object_type`, `object_id`, `outcome`, `source_ip`, `correlation_id`, `request_key`, `detail` | - | - |
| `upload_batch` (V003, V004, V014) | 전체 | `kind`, `report_month`, `original_filename`, `file_size`, `file_sha256`, `storage_root`, `storage_key`, `status`, `duplicate_of`, `note`, `sheet_summary`, `request_key`, `created_by`, `updated_by`, (V014) `failure_reason` | `status`, `sheet_summary`, `revision`, `updated_at`, `updated_by`, (V004) `sheet_index`, `header_row`, `field_map`, `header_fingerprint`, `save_template`, `preview_summary`, `import_mapping_id`, `commit_request_key`, `committed_at`, `committed_by` | - |
| `import_mapping` (V004, V009) | 전체 | `kind`, `header_fingerprint`, `version`, `header_texts`, `field_map`, `active`, `created_by`, `updated_by` | `active`, `updated_at`, `updated_by`, (V009) `template_name` | - |
| `advisory` (V005, V007) | 전체 | `origin_receipt_id`, `created_by` | (V007) `internal_vulnerability_id` | - |
| `advisory_revision` (V005, V007, V008, V015) | 전체 | `advisory_id`, `rev_no`, `receipt_id`, `status`, `rules_version`, `extracted_at`, `extracted_by`, `cve_count`, `candidate_count`, `affected_section`, `attachment_only`, `truncated`, `created_by`, `updated_by`, (V008) `based_on_revision_id` | `status`, `rules_version`, `extracted_at`, `extracted_by`, `cve_count`, `candidate_count`, `affected_section`, `attachment_only`, `truncated`, `row_version`, `updated_at`, `updated_by`, (V007) `source_input`, `review_note`, `submitted_at`, `submitted_by`, `decided_at`, `decided_by`, `decision_note`, `defer_reason`, `linked_advisory_id`, `linked_at`, `linked_by`, `candidate_changed`, (V015) `classification`, `classification_reason` | - |
| `advisory_cve_candidate`, `advisory_affected_candidate` (V005) | 전체 | 전체 | - | 전체 |
| `product_category` (V006, V013) | 전체 | (V013) `code`, `label`, `sort_order`, `updated_by` | (V013) `label`, `active`, `sort_order`, `row_version`, `updated_at`, `updated_by` | - |
| `product_master` (V006) | 전체 | `vendor_name`, `product_name`, `vendor_norm`, `product_norm`, `category_code`, `version_scheme`, `omitted_component`, `cpe`, `purl`, `created_by`, `updated_by` | 위 이름·분류·버전 규칙·식별자 컬럼, `status`, `row_version`, `updated_at`, `updated_by` | - |
| `product_master_history` (V006) | 전체 | `product_id`, `change_type`, `before_value`, `after_value`, `reason`, `affected_rule_count`, `rereview_rule_count`, `changed_by` | - | - |
| `product_alias` (V006) | 전체 | `product_id`, `vendor_alias`, `product_alias`, `vendor_alias_norm`, `product_alias_norm`, `created_by`, `updated_by` | `status`, `row_version`, `updated_at`, `updated_by` | - |
| `advisory_draft` (V007) | 전체 | `revision_id`, `content`, `base_rules_version`, `created_by`, `updated_by` | `content`, `updated_at`, `updated_by` | - |
| `product_request` (V007, V010) | 전체 | `revision_id`, `vendor_raw`, `product_raw`, `note`, `requested_by`, (V010) `vendor_name`, `product_name`, `category_code`, `version_scheme`, `omitted_component`, `cpe`, `purl` | `status`, `product_id`, `resolve_note`, `resolved_by`, `resolved_at`, `row_version` | - |
| `vulnerability` (V007) | 전체 | `identifier`, `identifier_type`, `created_by` | - | - |
| `vulnerability_internal_seq` (V007) | 전체 | `year`, `last_no` | `last_no` | - |
| `advisory_vulnerability` (V007) | 전체 | `revision_id`, `vulnerability_id`, `origin`, `reason` | - | - |
| `affected_product` (V007, V008) | 전체 | `revision_id`, `seq`, `product_id`, `vendor_raw`, `product_raw`, `qualifiers`, `config_check_required`, `fixed_version`, `fixed_raw`, `evidence_line`, `evidence_text`, `condition_signature`, `created_by` | `rereview_required`, `rereview_marked_at`, (V008) `retired_at`, `retired_by`, `retired_reason` | - |
| `affected_product_vulnerability` (V007) | 전체 | 전체 | - | - |
| `affected_version_rule` (V007) | 전체 | `affected_product_id`, `seq`, `version_scheme`, `kind`, `lower_bound`, `lower_inclusive`, `upper_bound`, `upper_inclusive`, `exact_version`, `branch`, `raw_text`, `flags` | - | - |
| `company` (V011) | 전체 | `name`, `name_norm`, `note`, `created_by`, `updated_by` | `name`, `name_norm`, `note`, `status`, `row_version`, `updated_at`, `updated_by` | 전체 |
| `organization_team` (V011) | 전체 | `company_id`, `name`, `name_norm`, `note`, `created_by`, `updated_by` | `name`, `name_norm`, `note`, `status`, `row_version`, `updated_at`, `updated_by` (회사 이관 없음) | 전체 |
| `system_master` (V011) | 전체 | `team_id`, `name`, `name_norm`, `environment`, `criticality`, `manager`, `note`, `created_by`, `updated_by` | `team_id`, `name`, `name_norm`, `environment`, `status`, `criticality`, `manager`, `note`, `status_reason`, `row_version`, `updated_at`, `updated_by` (`system_code` 불변) | 전체 |
| `organization_history` (V011) | 전체 | `object_type`, `object_id`, `change_type`, `before_value`, `after_value`, `reason`, `changed_by` | - | - |
| `asset_type` (V012) | 전체 | `code`, `label`, `sort_order`, `updated_by` | `label`, `active`, `sort_order`, `row_version`, `updated_at`, `updated_by` | - |
| `asset` (V012) | 전체 | `system_id`, `hostname`, `hostname_norm`, `asset_type`, `role`, `ip_addresses`, `note`, `created_by`, `updated_by` | `system_id`, `hostname`, `hostname_norm`, `asset_type`, `role`, `ip_addresses`, `status`, `status_reason`, `note`, `row_version`, `updated_at`, `updated_by` (`asset_code` 불변) | 전체 |
| `asset_history` (V012) | 전체 | `asset_id`, `change_type`, `before_value`, `after_value`, `reason`, `changed_by` | - | - |
| `asset_software` (V012) | 전체 | `asset_id`부터 `note`까지 업무 컬럼 전체, `created_by`, `updated_by` | 업무 컬럼 전체(`asset_id` 포함: 논리 자산에서 이동), `row_version`, `updated_at`, `updated_by` | - |
| `asset_software_history` (V012) | 전체 | `software_id`, `change_type`, `before_value`, `after_value`, `reason`, `source`, `changed_by` | - | - |
| `code_history` (V013) | 전체 | `code_group`, `code`, `change_type`, `before_value`, `after_value`, `changed_by` | - | - |
| `advisory_receipt` (V004) | 전체 | `batch_id`, `sheet_index`, `sheet_name`, `row_no`, `status`, `exclusion_reason`, `warnings`, `tenant_name`, `registered_raw`, `registered_on`, `source`, `title`, `content`, `required_action`, `remark`, `action_detail`, `action_due_raw`, `action_due_on`, `completed_raw`, `completed_on`, `raw_cells`, `created_by` | - | - |

함수 EXECUTE: `gen_uuid_v7()`(V001, 기본 키 기본값)은 PUBLIC에서 회수하고 `p27_web`에만 준다(V002, D-054). 기본값 함수는 INSERT하는 계정 권한으로 실행된다.

시퀀스 USAGE: `system_code_seq`(V011), `asset_code_seq`(V012)는 `p27_web`에 USAGE를 준다(표시 코드 기본값 `nextval`).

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
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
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
- 사용 중인 키:
  | 키 | 값 | 기본값(없을 때) | 변경 |
  |---|---|---|---|
  | `security.session.idle-timeout-minutes`, `security.session.cookie-secure`, `security.login.max-failures`, `security.login.lock-minutes`, `security.login.rate-limit-per-minute` | 숫자·true/false (D-022) | 코드 기본값 | 설정 화면 추가 예정 |
  | `storage.root-path` | JSON 문자열(절대 경로) | 없음: 공지 업로드 불가(503) | 시스템 설정 화면(관리자, revision·감사 `SETTING_UPDATE`, D-039-2) |

### audit_logs  (V001)

감사 로그. append-only(UPDATE/DELETE/TRUNCATE 트리거 거부). 업무 변경과 같은 트랜잭션에서 기록한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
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

### upload_batch  (V003)

업로드 기록(공지 XLSX, sub01 SCR-02·DEV-01). 업로드 시도 1건 = 1행. 원본 파일은 DB 밖 저장 위치에 두고 위치와 키만 기록한다(D-039-2).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `kind` | text | N |  |  | `ADVISORY`(공지). 이후 대상 XLSX 등 추가 |
| `report_month` | text | N |  |  | 기준월 `YYYY-MM`(사용자 확인 값) |
| `original_filename` | text | N |  |  | 표시용 원본 파일명(경로 제외, 255자 이하). 파일 접근에 쓰지 않음 |
| `file_size` | bigint | N |  |  | 바이트, 1~20MB |
| `file_sha256` | text | N |  |  | 소문자 16진수 64자 |
| `storage_root` | text | Y |  |  | 업로드 당시 저장 위치. `DUPLICATE`·`FAILED`는 NULL |
| `storage_key` | text | Y |  |  | `advisory/YYYY/MM/<UUID>.xlsx`(서버 생성). `DUPLICATE`·`FAILED`는 NULL |
| `status` | text | N |  |  | `RECEIVED`, `MAPPED`, `PREVIEWED`, `COMMITTED`, `FAILED`, `DUPLICATE`(sub01 §4.4) |
| `duplicate_of` | uuid | Y |  | upload_batch(id) | `DUPLICATE`일 때 원래 업로드 |
| `note` | text | Y |  |  | 비고 500자 이내 |
| `sheet_summary` | jsonb | Y |  |  | 분석 결과: 시트별 이름·숨김·행 수·열 수·헤더 후보(헤더 셀 값만), 통합 문서 경고 `warnings`(예: `EXTERNAL_LINKS`, 2026-12-04 이후 업로드부터, D-066). 256KB 이하 |
| `request_key` | text | N |  |  | 요청 키(D-027), 유일 |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | N |  | users(id) | 업로드한 사용자 |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | N |  | users(id) |  |

- 제약: `uq_upload_batch_request_key`, `ck_upload_batch_kind`, `ck_upload_batch_report_month`, `ck_upload_batch_filename`, `ck_upload_batch_file_size`, `ck_upload_batch_sha256`, `ck_upload_batch_status`, `ck_upload_batch_file_presence`(V014, `ck_upload_batch_duplicate` 대체: DUPLICATE는 원래 업로드 있음·파일 없음, FAILED는 원래 업로드·파일 없음, 나머지는 파일 있음), `ck_upload_batch_failure_reason`(V014: FAILED ⇔ 사유 코드 있음), `ck_upload_batch_storage_root_len`, `ck_upload_batch_storage_key`, `ck_upload_batch_note_len`, `ck_upload_batch_sheet_summary_size`, `ck_upload_batch_request_key_len`, `ck_upload_batch_revision`
- 인덱스: `uq_upload_batch_active_file`(종류·SHA-256·기준월 유일, `DUPLICATE`·`FAILED` 제외: 같은 파일·기준월을 두 번 적재하지 않음), `ix_upload_batch_sha256`, `ix_upload_batch_created_at`, `ix_upload_batch_status`
- V004 추가 컬럼(매핑·미리보기·확정, 업로드 1건 = 공지 시트 1개):

  | 컬럼 | 타입 | 설명 |
  |---|---|---|
  | `sheet_index`, `header_row` | integer | 선택한 시트(0~19)·헤더 행(1~30) |
  | `field_map` | jsonb | 표준 필드 이름 -> 열 번호 |
  | `header_fingerprint` | text | 헤더 지문(SHA-256) |
  | `save_template` | boolean | 확정 때 양식 저장 여부(기본 false) |
  | `preview_summary` | jsonb | 마지막 미리보기·확정 건수 요약(행 내용 없음) |
  | `import_mapping_id` | uuid | 확정 때 사용·저장한 양식(import_mapping) |
  | `commit_request_key`, `committed_at`, `committed_by` | text, timestamptz, uuid | 확정 요청 키(유일)·시각·사용자 |

  제약: `ck_upload_batch_mapping_present`(MAPPED·PREVIEWED·COMMITTED는 매핑 필수), `ck_upload_batch_committed`(확정 정보는 COMMITTED와 함께), `uq_upload_batch_commit_request_key` 외 범위·크기 제약.
- V014 추가 컬럼(업로드 실패 기록, D-065):

  | 컬럼 | 타입 | 설명 |
  |---|---|---|
  | `failure_reason` | text | `FAILED`일 때 거부 사유 코드: `NOT_XLSX`, `ENCRYPTED`, `MACRO_NOT_ALLOWED`, `UNREADABLE`, `EMPTY`, `TOO_MANY_SHEETS`, `TOO_MANY_ROWS`, `TOO_MANY_COLUMNS`, `TOO_LARGE`, `EMPTY_FILE`. 그 밖에는 NULL |

  파일 내용 검사(형식·암호·매크로·손상·한도)에서 거부된 업로드는 파일을 저장하지 않고 `FAILED` 행으로 남긴다(별도 트랜잭션). 크기 초과·빈 파일·입력 오류는 서버가 파일을 받기 전에 거부하므로 행을 남기지 않는다. 같은 요청 키로 다시 보내면 같은 400을 돌려준다.
- 중복 판단(D-039-3): 같은 SHA-256·같은 기준월이면 파일명과 관계없이 `DUPLICATE` 행을 남기고 원래 업로드를 가리킨다. 같은 파일이 다른 기준월로만 있으면 사용자 확인 후 새 업로드로 받는다. 서비스는 요청 키와 파일 해시로 트랜잭션 advisory lock을 잡고 판단한다.

### import_mapping  (V004)

저장한 양식: 헤더 지문별 표준 필드 매핑(SCR-03 "양식 저장", TC-02). 지문마다 사용 중 버전은 하나이고 이전 버전은 보존한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `kind` | text | N |  |  | `ADVISORY` |
| `header_fingerprint` | text | N |  |  | 헤더 행 정규화 값(1열부터 마지막 헤더 열까지, 빈 열 포함)의 SHA-256 |
| `version` | integer | N |  |  | 1부터 |
| `header_texts` | jsonb | N |  |  | 저장 당시 헤더 표시값 목록 |
| `field_map` | jsonb | N |  |  | 표준 필드 이름 -> 열 번호 |
| `active` | boolean | N | `true` |  | 사용 중 여부 |
| `template_name` | text | Y |  |  | (V009) 양식 이름(관리자 입력, 1~100자). 버전마다 따로 둔다 |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_import_mapping_version`(종류·지문·버전), `ck_import_mapping_kind`, `ck_import_mapping_fingerprint`, `ck_import_mapping_version`, `ck_import_mapping_header_texts_size`, `ck_import_mapping_field_map_size`, (V009) `ck_import_mapping_template_name`
- 인덱스: `uq_import_mapping_active`(종류·지문, 사용 중만 유일)

### advisory_receipt  (V004)

공지 원본 수신 행(확정 적재). 엑셀 행 하나 = 1행. append-only(UPDATE/DELETE/TRUNCATE 트리거 거부). 같은 제목·본문이어도 행마다 보존한다(TC-05).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `batch_id` | uuid | N |  | upload_batch(id) |  |
| `sheet_index`, `sheet_name` | integer, text | N |  |  | 시트 순서(0부터)·이름 |
| `row_no` | integer | N |  |  | 엑셀 행 번호(1부터, 물리 좌표) |
| `status` | text | N |  |  | `RECEIVED`(제목·내용 있음), `CANDIDATE`(둘 중 하나 없음, 승인 제한), `EXCLUDED` |
| `exclusion_reason` | text | Y |  |  | `EXCLUDED`일 때 `REPEATED_HEADER` 또는 `NO_TITLE_CONTENT` |
| `warnings` | jsonb | N | `[]` |  | 경고 코드 배열: `SOURCE_MISSING`, `TITLE_MISSING`, `CONTENT_MISSING`, `REGISTERED_AT_UNPARSED`, `ACTION_DUE_DATE_UNPARSED`, `COMPLETED_AT_UNPARSED`, `FORMULA_IN_CORE_FIELD`, `MERGED_VALUE` |
| `tenant_name` | text | Y |  |  | 기관명(조직과 자동 연결하지 않음, sub01 §1.4) |
| `registered_raw`, `registered_on` | text, date | Y |  |  | 등록일 원문과 해석 결과 |
| `source`, `title`, `content` | text | Y |  |  | 출처·제목·내용(앞뒤 공백만 정리, 줄바꿈 보존) |
| `required_action`, `remark`, `action_detail` | text | Y |  |  | 조치 필요사항·비고·조치 내용(원문) |
| `action_due_raw`, `action_due_on` | text, date | Y |  |  | 조치 예정일 원문과 해석 결과 |
| `completed_raw`, `completed_on` | text, date | Y |  |  | 조치일 원문과 해석 결과 |
| `raw_cells` | jsonb | N |  |  | 값 있는 셀 전체 `[{c, v, t, f, m, r?, x?, k?}]`(열, 표시값, 유형, 수식, 병합 값, 원래 값(숫자·날짜·참거짓·오류가 표시값과 다를 때), 수식 원문(수식 셀), 저장된 수식 결과 없음이면 `k: false`, 숨김 열이면 `h: true`). `r`·`x`·`k`·`h`는 2026-12-04 이후 적재분부터 있고 없으면 생략(D-065, D-066). 매핑하지 않은 열 포함. 1MB 이하 |
| `created_at`, `created_by` | | N | | users(id) | |

- 제약: `uq_advisory_receipt_row`(업로드·시트·행), `ck_advisory_receipt_sheet_index`, `ck_advisory_receipt_sheet_name`, `ck_advisory_receipt_row_no`, `ck_advisory_receipt_status`, `ck_advisory_receipt_exclusion`, `ck_advisory_receipt_warnings`, `ck_advisory_receipt_text_len`(셀당 32,767자), `ck_advisory_receipt_raw_cells`
- 인덱스: `ix_advisory_receipt_batch_status`
- 트리거: `tr_advisory_receipt_append_only`, `tr_advisory_receipt_no_truncate`
- 완전히 빈 행은 수신 행을 만들지 않고 업로드 기록의 건수 요약(`preview_summary.emptyRows`)에만 남긴다.

### advisory  (V005)

공지. 처음 등록한 수신 행 1건 = 공지 1건(D-047-2). 같은 제목·출처여도 자동으로 묶지 않는다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `origin_receipt_id` | uuid | N |  | advisory_receipt(id) | 공지를 처음 등록한 수신 행 |
| `internal_vulnerability_id` | uuid | Y |  | vulnerability(id) | (V007) CVE 없는 공지에 부여한 내부 ID. 정정판 승인 때 재사용 |
| `created_at`, `created_by` | | N | | users(id) | |

- 제약: `uq_advisory_origin_receipt`

### advisory_revision  (V005)

공지 판. 1판은 근거 수신 행 1건, 정정판(2판부터)은 승인판을 복사하며 수신 행이 없다(V008). 상태 `DRAFT`→`REVIEW_REQUIRED`→`APPROVED`, `DEFERRED`·`SUPERSEDED`(sub01 §4.4). 정정판을 승인하면 이전 승인판이 `SUPERSEDED`가 된다. 편집·검토·연결 컬럼은 V007, 정정 컬럼은 V008.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `advisory_id` | uuid | N |  | advisory(id) |  |
| `rev_no` | integer | N |  |  | 판 번호(1부터) |
| `receipt_id` | uuid | Y(V008) |  | advisory_receipt(id) | 1판의 원문. 한 수신 행은 한 판에만 쓴다. 정정판은 NULL(원문은 공지의 처음 수신 행) |
| `based_on_revision_id` | uuid | Y |  | advisory_revision(id) | (V008) 정정판이 복사한 승인판 |
| `status` | text | N | `DRAFT` |  | `DRAFT`, `REVIEW_REQUIRED`, `APPROVED`, `DEFERRED`, `SUPERSEDED` |
| `rules_version` | text | N |  |  | 후보를 만든 추출 규칙 버전(코드 상수 `ExtractionModels.RULES_VERSION`) |
| `extracted_at`, `extracted_by` | timestamptz, uuid | N |  | users(id) | 마지막 추출 시각·사용자 |
| `cve_count`, `candidate_count` | integer | N |  |  | CVE 후보 수(0~500), 영향 제품 후보 수(0~300) |
| `affected_section` | boolean | N |  |  | 본문에서 영향 제품 절(□ 영향…받는…)을 찾았는지 |
| `attachment_only` | boolean | N |  |  | 영향 제품 절이 첨부파일만 가리킴(추가자료 필요 추천, 상태는 담당자가 바꿈) |
| `truncated` | boolean | N |  |  | 상한을 넘어 일부만 담음 |
| `row_version` | integer | N | 0 |  | 낙관적 잠금. 다시 추출·편집·상태 변경마다 1 증가 |
| `source_input` | text | Y |  |  | (V007) 원문에 출처가 없을 때 담당자가 입력한 출처(200자) |
| `review_note` | text | Y |  |  | (V007) 근거·검토 의견(2,000자, 검토 요청·승인에 필수) |
| `submitted_at`, `submitted_by` | timestamptz, uuid | Y |  | users(id) | (V007) 검토 요청 |
| `decided_at`, `decided_by`, `decision_note` | timestamptz, uuid, text | Y |  | users(id) | (V007) 승인·반려 시각·관리자·메모(반려 사유, 상충 확인 사유, 1,000자) |
| `defer_reason` | text | Y |  |  | (V007) 보류 사유(1,000자) |
| `linked_advisory_id`, `linked_at`, `linked_by` | uuid, timestamptz, uuid | Y |  | advisory(id), users(id) | (V007) 재수신 연결 대상 공지(D-052-2). 셋 다 있거나 셋 다 없음 |
| `candidate_changed` | boolean | N | `false` |  | (V007) 편집본을 만든 뒤 다시 추출해 후보가 바뀜(편집본 저장 시 해제, 이 동안 검토 요청 불가) |
| `classification` | text | N | `VULNERABILITY` |  | (V015) 판 분류. `VULNERABILITY`(승인하면 취약점 목록 반영), `NOTICE`(안내 사항, 취약점 목록 미반영 종결, D-068) |
| `classification_reason` | text | Y |  |  | (V015) 안내로 분류한 사유(1~1,000자). `NOTICE`일 때만 있고 반드시 있음 |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_advisory_revision_no`(공지·판 번호), `uq_advisory_revision_receipt`(수신 행), `ck_advisory_revision_rev_no`, `ck_advisory_revision_status`, `ck_advisory_revision_rules_version`, `ck_advisory_revision_counts`, `ck_advisory_revision_row_version`, (V007) `ck_advisory_revision_review_text`, `ck_advisory_revision_link`, (V008) `ck_advisory_revision_basis`(1판은 수신 행 있음·근거 판 없음, 정정판은 반대), (V015) `ck_advisory_revision_classification`(분류 값, NOTICE면 사유 필수·그 밖에는 없음)
- 인덱스: `ix_advisory_revision_status`, (V007) `ix_advisory_revision_linked`, (V008) `uq_advisory_revision_open`(공지당 DRAFT·REVIEW_REQUIRED·DEFERRED 판 1개), `uq_advisory_revision_approved`(공지당 APPROVED 판 1개)

### advisory_cve_candidate  (V005)

본문(내용)에서 정규식으로 찾은 CVE 후보. 발급 여부는 확인하지 않는다(sub01 §1.4).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `revision_id` | uuid | PK | | advisory_revision(id) |  |
| `cve_id` | text | PK | |  | `CVE-YYYY-NNNN…`(대문자) |
| `seq` | integer | N | |  | 본문에 처음 나온 순서(1부터) |
| `occurrences` | integer | N | |  | 본문에 나온 횟수 |
| `first_line` | integer | N | |  | 처음 나온 줄 번호(1부터) |

- 제약: PK(`revision_id`, `cve_id`), `uq_advisory_cve_candidate_seq`, `ck_advisory_cve_candidate_id`, `ck_advisory_cve_candidate_numbers`
- 인덱스: `ix_advisory_cve_candidate_cve`(CVE 검색)

### advisory_affected_candidate  (V005)

영향 제품·버전 후보. 원문 줄과 해석(조건 후보)을 함께 둔다. 담당자 확인·관리자 승인 전에는 판정에 쓰지 않는다(D-047).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `revision_id` | uuid | N |  | advisory_revision(id) |  |
| `seq` | integer | N |  |  | 원문 순서(1부터) |
| `cve_id` | text | Y |  |  | 같은 줄의 CVE |
| `vendor_raw`, `product_raw` | text | Y |  |  | 제조사·제품 원문(500자 이하) |
| `affected_raw` | text | N |  |  | 영향 버전 원문 |
| `fixed_raw` | text | Y |  |  | 해결 버전(또는 해결 방안) 원문 |
| `fixed_version` | text | Y |  |  | 해결 버전(원문이 숫자 점 형식일 때만, 추정 금지) |
| `form` | text | N |  |  | `TABLE`(머리글 있는 표) 또는 `KEY_VALUE`(항목 : 값) |
| `line_no` | integer | N |  |  | 근거 줄 번호(내용 기준, 1부터) |
| `evidence` | text | Y |  |  | 근거 줄 원문(500자 이하) |
| `conditions` | jsonb | N |  |  | 조건 후보 배열 `[{kind, lower, lowerInclusive, upper, upperInclusive, exact, branch, flags[], raw}]`. `kind`: `RANGE`, `EXACT`, `BRANCH_ALL`, `RAW_ONLY`. `flags`: `BRANCH_ESTIMATED`, `REVIEW_REQUIRED`, `VENDOR_SPECIFIC`, `WILDCARD`, `UNPARSED` |

- 제약: `uq_advisory_affected_candidate_seq`, `ck_advisory_affected_candidate_seq`, `ck_advisory_affected_candidate_cve`, `ck_advisory_affected_candidate_form`, `ck_advisory_affected_candidate_text_len`, `ck_advisory_affected_candidate_conditions`(64KB 이하)

### product_category  (V006)

제품 분류 코드(D-047-10). 표준 제품의 속성이며 고유 키에 넣지 않는다(D-050-1). 관리 화면은 취약점 설정 > 공통코드 탭(DEV-03-03, V013 컬럼 추가, D-063-12).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `code` | text | PK |  |  | `OS`, `WEB_WAS`, `DBMS`, `MIDDLEWARE`, `APPLICATION`, `NETWORK_SECURITY`, `LIBRARY`, `ETC`(초기값) |
| `label` | text | N |  |  | 표시 이름(50자) |
| `active` | boolean | N | `true` |  | 새 제품에 고를 수 있는지 |
| `sort_order` | integer | N |  |  | 표시 순서 |
| `reserved` | boolean | N | `false` |  | (V013) 업무 규칙이 쓰는 예약 코드. `OS`만 true(자산 OS, D-063-7). 사용 중지 불가 |
| `row_version` | integer | N | 0 |  | (V013) 낙관적 잠금 |
| `updated_at`, `updated_by` | timestamptz, uuid | N, Y | `now()` | users(id) | (V013) 마지막 변경. 초기값 행은 `updated_by` NULL |

- 제약: `ck_product_category_code`, `ck_product_category_label`, `ck_product_category_sort`, (V013) `ck_product_category_reserved`(예약이면 사용), `ck_product_category_row_version`

### product_master  (V006)

표준 제품. 관리자만 등록·수정(D-047-6). 공지 규칙의 버전 비교 방식은 표준 제품이 정한다(D-047-9).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `vendor_name`, `product_name` | text | N |  |  | 표시 이름(공백 정리, 200자) |
| `vendor_norm`, `product_norm` | text | N |  |  | 정규화 이름(NFKC·소문자·공백 하나). 고유 키 |
| `category_code` | text | N |  | product_category(code) |  |
| `version_scheme` | text | N |  |  | `NUMERIC_DOTTED`(숫자 점 비교), `VENDOR_DEFINED`(정확히 같을 때만), `UNSUPPORTED`(비교 불가, 확인 필요) |
| `omitted_component` | text | Y |  |  | 숫자 점일 때만 필수: `ZERO_FILL`(2.4 = 2.4.0), `AS_WRITTEN`(2.4는 2.4 계열) |
| `cpe`, `purl` | text | Y |  |  | 선택 식별자(형식만 검사, 500자, D-050-4) |
| `status` | text | N | `ACTIVE` |  | `ACTIVE`, `INACTIVE`(사용 중지해도 기존 승인 규칙은 유지) |
| `row_version` | integer | N | 0 |  | 낙관적 잠금 |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_product_master_name`(정규화 제조사·제품), `ck_product_master_names`, `ck_product_master_scheme`, `ck_product_master_omitted`, `ck_product_master_cpe`, `ck_product_master_purl`, `ck_product_master_status`, `ck_product_master_row_version`
- 인덱스: `ix_product_master_category`

### product_master_history  (V006)

표준 제품 변경 이력. append-only(트리거). 버전 규칙 변경은 사유 필수이며 영향 승인 규칙 수와 재검토 필요로 바꾼 규칙 수를 남긴다(D-047-9).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `product_id` | uuid | N |  | product_master(id) |  |
| `change_type` | text | N |  |  | `CREATE`, `UPDATE`, `SCHEME_CHANGE`, `STATUS` |
| `before_value`, `after_value` | jsonb | Y, N |  |  | 바꾸기 전후 값(각 8KB 이하) |
| `reason` | text | Y |  |  | 사유(1,000자) |
| `affected_rule_count`, `rereview_rule_count` | integer | N | 0 |  | 효력 있는 승인 규칙 수, 재검토 필요로 표시한 수 |
| `changed_by`, `changed_at` | uuid, timestamptz | N |  | users(id) |  |

- 인덱스: `ix_product_master_history_product`. 트리거: `tr_product_master_history_append_only`, `tr_product_master_history_no_truncate`

### product_alias  (V006)

제품 별칭: 원문 제조사명+제품명 → 표준 제품(D-050-3). 같은 별칭이 다른 사용 중 표준 제품에도 있으면 편집본에서 자동으로 고르지 않는다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `product_id` | uuid | N |  | product_master(id) |  |
| `vendor_alias`, `product_alias` | text | N |  |  | 표시 별칭(제조사는 빈 문자열 가능, 200자) |
| `vendor_alias_norm`, `product_alias_norm` | text | N |  |  | 정규화 별칭 |
| `status` | text | N | `ACTIVE` |  | `ACTIVE`, `INACTIVE` |
| `row_version` | integer | N | 0 |  |  |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_product_alias`(제품·정규화 별칭), `ck_product_alias_text`, `ck_product_alias_status`, `ck_product_alias_row_version`
- 인덱스: `ix_product_alias_norm`(사용 중 별칭)

### advisory_draft  (V007)

공지 판의 편집본(CVE·제품 행·조건). 자동 후보와 다른 테이블(D-049-3). 잠금은 `advisory_revision.row_version`.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `revision_id` | uuid | PK |  | advisory_revision(id) |  |
| `content` | jsonb | N |  |  | `{cves:[{cveId, origin EXTRACTED/MANUAL, excluded, reason}], products:[{candidateSeq, productId, vendorRaw, productRaw, cveIds[], qualifiers, configCheckRequired, fixedVersion, fixedRaw, evidenceLine, evidenceText, conditions:[{kind, lower, lowerInclusive, upper, upperInclusive, exact, branch, raw, flags[], confirmed}]}]}`. 1MB 이하 |
| `base_rules_version` | text | Y |  |  | 편집본을 만든 후보의 추출 규칙 버전 |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `ck_advisory_draft_content`, `ck_advisory_draft_rules_version`

### product_request  (V007, V010)

작업자의 표준 제품 등록 요청(D-047-6, D-052-7, D-062). 요청할 때 등록할 표준 제품 정보를 함께 적고, 관리자가 승인하면 그 정보(관리자가 고친 값)로 표준 제품을 바로 등록하거나 이미 있는 표준 제품에 연결한다. 반려는 사유 필수.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `revision_id` | uuid | Y |  | advisory_revision(id) | 요청한 공지 판 |
| `vendor_raw`, `product_raw` | text | Y, N |  |  | 원문 제조사·제품(200자) |
| `note` | text | Y |  |  | 요청 메모(1,000자) |
| `status` | text | N | `PENDING` |  | `PENDING`, `REGISTERED`, `REJECTED` |
| `product_id` | uuid | Y |  | product_master(id) | 등록 완료 때 연결한 표준 제품 |
| `resolve_note` | text | Y |  |  | 처리 메모(반려 사유 필수) |
| `requested_by`, `requested_at` | uuid, timestamptz | N |  | users(id) |  |
| `resolved_by`, `resolved_at` | uuid, timestamptz | Y |  | users(id) |  |
| `row_version` | integer | N | 0 |  |  |
| `vendor_name`, `product_name` | text | Y |  |  | (V010) 등록할 표준 제품 제조사·제품명(1~200자) |
| `category_code` | text | Y |  | product_category(code) | (V010) 등록할 표준 제품 분류 |
| `version_scheme` | text | Y |  |  | (V010) `NUMERIC_DOTTED`, `VENDOR_DEFINED`, `UNSUPPORTED` |
| `omitted_component` | text | Y |  |  | (V010) 숫자 점일 때만 `ZERO_FILL`, `AS_WRITTEN` |
| `cpe`, `purl` | text | Y |  |  | (V010) 선택, 형식만 검사(500자) |

- 제약: `ck_product_request_text`, `ck_product_request_status`, `ck_product_request_resolution`(상태별 필수 값), `ck_product_request_row_version`, `ck_product_request_proposal`(V010: 제안 값이 모두 없거나(V010 전 요청) 필수 값을 모두 갖춤. 형식은 `product_master`와 같음)
- 인덱스: `ix_product_request_status`

### vulnerability  (V007)

취약점: CVE 또는 내부 ID(CVE 없는 공지, D-047-5). 같은 CVE의 여러 출처는 `advisory_vulnerability`로 연결한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `identifier` | text | N |  |  | `CVE-YYYY-NNNN…` 또는 `P27-YYYY-NNNN` |
| `identifier_type` | text | N |  |  | `CVE`, `INTERNAL` |
| `created_at`, `created_by` | | N | | users(id) | |

- 제약: `uq_vulnerability_identifier`, `ck_vulnerability_identifier`

### vulnerability_internal_seq  (V007)

내부 ID 연도별 순번. 연도는 부여한 해(KST, D-049-5). 한 해 9999개까지.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `year` | integer | PK |  |  |  |
| `last_no` | integer | N |  |  | 마지막으로 쓴 순번(1~9999) |

### advisory_vulnerability  (V007)

승인 판에 포함한 취약점.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `revision_id` | uuid | PK |  | advisory_revision(id) |  |
| `vulnerability_id` | uuid | PK |  | vulnerability(id) |  |
| `origin` | text | N |  |  | `EXTRACTED`(본문 추출), `MANUAL`(수동 추가, 사유 필수, D-052-6), `INTERNAL`(내부 ID) |
| `reason` | text | Y |  |  | 수동 추가 사유(1,000자) |

- 제약: `ck_advisory_vulnerability_origin`, `ck_advisory_vulnerability_reason`. 인덱스: `ix_advisory_vulnerability_vuln`

### affected_product  (V007, V008)

승인 판의 영향 제품 행(표준 제품 연결). 승인 후 바꾸지 않으며 재검토 표시와 효력 종료만 한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `revision_id` | uuid | N |  | advisory_revision(id) |  |
| `seq` | integer | N |  |  | 편집본 행 순서(1~300) |
| `product_id` | uuid | N |  | product_master(id) |  |
| `vendor_raw`, `product_raw`, `qualifiers` | text | Y |  |  | 원문 제조사·제품, 부가 조건 |
| `config_check_required` | boolean | N |  |  | 설정 확인 필요 |
| `fixed_version`, `fixed_raw` | text | Y |  |  | 해결 버전(숫자 점 제품은 형식 검사)과 원문 |
| `evidence_line`, `evidence_text` | integer, text | Y |  |  | 근거 줄·문구(둘 중 하나 필수) |
| `condition_signature` | text | N |  |  | 조건 서명(상충 판단용, 조건 순서·원문 문구 제외) |
| `rereview_required`, `rereview_marked_at` | boolean, timestamptz | N, Y | `false` |  | 표준 제품 버전 규칙 변경으로 재검토 필요(D-047-9) |
| `retired_at`, `retired_by`, `retired_reason` | timestamptz, uuid, text | Y |  | users(id) | (V008) 효력 종료(관리자, 사유 필수, 삭제 안 함, D-052-4) |
| `created_at`, `created_by` | | N | | users(id) | |

- 제약: `uq_affected_product_seq`, `ck_affected_product_seq`, `ck_affected_product_text`, `ck_affected_product_evidence`, `ck_affected_product_rereview`, (V008) `ck_affected_product_retired`
- 인덱스: `ix_affected_product_product`

### affected_product_vulnerability  (V007)

영향 제품 행 × 취약점(적용 CVE 또는 내부 ID, D-049-2). PK(`affected_product_id`, `vulnerability_id`), 인덱스 `ix_affected_product_vulnerability_vuln`.

### affected_version_rule  (V007)

영향 버전 조건. 같은 제품 행의 조건끼리는 OR, 한 조건의 상·하한은 AND(sub01 §4.2).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `affected_product_id` | uuid | N |  | affected_product(id) |  |
| `seq` | integer | N |  |  | 1~20 |
| `version_scheme` | text | N |  |  | 승인 때 표준 제품의 비교 방식 |
| `kind` | text | N |  |  | `RANGE`(하한·상한 중 하나 이상, 정확한 버전 없음), `EXACT`(정확한 버전만), `BRANCH_ALL`(계열만) |
| `lower_bound`, `lower_inclusive`, `upper_bound`, `upper_inclusive` | text, boolean | Y, N | `false` |  | 범위(각 100자) |
| `exact_version`, `branch` | text | Y |  |  | 정확한 버전, 계열 |
| `raw_text` | text | Y |  |  | 원문(500자) |
| `flags` | jsonb | N | `[]` |  | 확인 표시 배열(1KB 이하) |

- 제약: `uq_affected_version_rule_seq`, `ck_affected_version_rule_seq`, `ck_affected_version_rule_scheme`, `ck_affected_version_rule_kind`, `ck_affected_version_rule_text`, `ck_affected_version_rule_flags`

### company  (V011)

점검 대상 회사(SCR-07). 회사 > 팀 > 시스템 3단 고정(D-063-2).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `name`, `name_norm` | text | N |  |  | 표시 이름(100자), 정규화 이름(NFKC·소문자·공백 정리, 고유) |
| `status` | text | N | `ACTIVE` |  | `ACTIVE` 사용, `INACTIVE` 미사용(새 팀 등록 불가) |
| `note` | text | Y |  |  | 비고(1,000자) |
| `row_version` | integer | N | 0 |  | 낙관적 잠금 |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_company_name`, `ck_company_name`, `ck_company_note`, `ck_company_status`, `ck_company_row_version`

### organization_team  (V011)

회사 소속 팀. 회사 안에서 이름 고유. 팀의 회사 이관은 없다(`company_id` UPDATE 권한 없음).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `company_id` | uuid | N |  | company(id) |  |
| `name`, `name_norm` | text | N |  |  | 100자. (`company_id`, `name_norm`) 고유 |
| `status` | text | N | `ACTIVE` |  | `ACTIVE`, `INACTIVE`(새 시스템 등록·이관 대상 불가) |
| `note` | text | Y |  |  | 1,000자 |
| `row_version`, `created_*`, `updated_*` | | N | | users(id) | |

- 제약: `uq_organization_team_name`, `ck_organization_team_name`, `ck_organization_team_note`, `ck_organization_team_status`, `ck_organization_team_row_version`

### system_master  (V011)

점검 대상 시스템. 이관(팀 변경)·이름 변경에도 ID·코드 불변(TC-07). 폐기 시스템에는 자산을 새로 등록·이관하지 않는다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `team_id` | uuid | N |  | organization_team(id) | 바뀌면 이관(MOVE 이력) |
| `system_code` | text | N | `'SYS-' \|\| lpad(nextval('system_code_seq'), 6, '0')` |  | 표시 코드 `SYS-000001`(고유, 불변) |
| `name`, `name_norm` | text | N |  |  | 100자. (`team_id`, `name_norm`) 고유 |
| `environment` | text | N |  |  | `PROD` 운영, `DEV` 개발, `TEST` 검증, `DR` |
| `status` | text | N | `OPERATING` |  | `OPERATING` 운영, `SUSPENDED` 중지, `RETIRED` 폐기(신규 점검 기본 제외, 과거 결과 조회 가능) |
| `criticality` | text | N | `UNDECIDED` |  | `HIGH`, `MEDIUM`, `LOW`, `UNDECIDED` |
| `manager`, `note`, `status_reason` | text | Y |  |  | 담당자 100자, 비고 1,000자, 마지막 중지·폐기 사유 1,000자 |
| `row_version`, `created_*`, `updated_*` | | N | | users(id) | |

- 제약: `uq_system_master_code`, `uq_system_master_name`, `ck_system_master_code`, `ck_system_master_name`, `ck_system_master_environment`, `ck_system_master_status`, `ck_system_master_criticality`, `ck_system_master_text`, `ck_system_master_row_version`
- 인덱스: `ix_system_master_team`, `ix_system_master_status`

### organization_history  (V011)

회사·팀·시스템 변경 이력. append-only(트리거). 대상을 삭제해도 남도록 `object_id`에 FK를 두지 않는다(D-063-3).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `object_type` | text | N |  |  | `COMPANY`, `TEAM`, `SYSTEM` |
| `object_id` | uuid | N |  |  | 대상 ID(FK 없음) |
| `change_type` | text | N |  |  | `CREATE`, `UPDATE`, `MOVE`(시스템 이관), `STATUS`, `DELETE` |
| `before_value`, `after_value` | jsonb | Y |  |  | 바꾸기 전후 값(둘 중 하나 이상, 각 16KB 이하) |
| `reason` | text | Y |  |  | 1,000자 |
| `changed_by`, `changed_at` | uuid, timestamptz | N |  | users(id) |  |

- 제약: `ck_organization_history_object`, `ck_organization_history_type`, `ck_organization_history_values`, `ck_organization_history_reason`, `ck_organization_history_size`
- 인덱스: `ix_organization_history_object`. 트리거: `tr_organization_history_append_only`, `tr_organization_history_no_truncate`

### asset_type  (V012)

자산 유형 공통코드(D-063-12). 초기값 `SERVER` 서버, `NETWORK` 네트워크 장비, `SECURITY` 보안 장비, `STORAGE` 스토리지, `ETC` 기타, `LOGICAL` 임시 논리 자산(예약, D-063-8).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `code` | text | PK |  |  | 대문자·숫자·밑줄 2~32자(불변) |
| `label` | text | N |  |  | 50자 |
| `active` | boolean | N | `true` |  | 사용 중지하면 신규 선택 목록에서만 뺀다 |
| `sort_order` | integer | N |  |  | 1~9999 |
| `reserved` | boolean | N | `false` |  | 예약 코드(`LOGICAL`). 사용 중지 불가 |
| `row_version` | integer | N | 0 |  |  |
| `updated_at`, `updated_by` | timestamptz, uuid | N, Y | `now()` | users(id) | 초기값 행은 `updated_by` NULL |

- 제약: `ck_asset_type_code`, `ck_asset_type_label`, `ck_asset_type_sort`, `ck_asset_type_reserved`, `ck_asset_type_row_version`

### asset  (V012)

시스템 소속 자산(서버·장비, SCR-08). IP는 여러 개 저장하되 식별 키로 쓰지 않는다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `system_id` | uuid | N |  | system_master(id) | 바뀌면 이관(MOVE 이력) |
| `asset_code` | text | N | `'AST-' \|\| lpad(nextval('asset_code_seq'), 6, '0')` |  | 표시 코드 `AST-000001`(고유, 불변) |
| `hostname`, `hostname_norm` | text | N |  |  | 서버 hostname 또는 장비 식별명(200자). (`system_id`, `hostname_norm`) 고유. 다른 시스템의 같은 이름은 경고만 |
| `asset_type` | text | N |  | asset_type(code) |  |
| `role` | text | Y |  |  | 100자 |
| `ip_addresses` | text[] | N | `'{}'` |  | 정규화한 IPv4·IPv6(최대 16개) |
| `status` | text | N | `ACTIVE` |  | `ACTIVE`, `RETIRED`(사유 필수) |
| `status_reason`, `note` | text | Y |  |  | 1,000자 |
| `row_version`, `created_*`, `updated_*` | | N | | users(id) | |

- 제약: `uq_asset_code`, `uq_asset_hostname`, `ck_asset_code`, `ck_asset_hostname`, `ck_asset_ip`, `ck_asset_status`, `ck_asset_text`, `ck_asset_row_version`
- 인덱스: `ix_asset_system`, `ix_asset_hostname`

### asset_history  (V012)

자산 변경 이력. append-only(트리거). 자산을 삭제해도 남도록 `asset_id`에 FK를 두지 않는다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `asset_id` | uuid | N |  |  | FK 없음 |
| `change_type` | text | N |  |  | `CREATE`, `UPDATE`, `MOVE`(시스템 변경), `STATUS`, `DELETE` |
| `before_value`, `after_value` | jsonb | Y |  |  | 둘 중 하나 이상, 각 16KB 이하 |
| `reason` | text | Y |  |  | 1,000자 |
| `changed_by`, `changed_at` | uuid, timestamptz | N |  | users(id) |  |

- 제약: `ck_asset_history_type`, `ck_asset_history_values`, `ck_asset_history_reason`, `ck_asset_history_size`
- 인덱스: `ix_asset_history_asset`. 트리거: `tr_asset_history_append_only`, `tr_asset_history_no_truncate`

### asset_software  (V012)

자산의 설치 제품(제품 설치 인스턴스, §5.1). 수동 입력(DEV-03)·표준 XLSX(DEV-04)·오프라인 수집(DEV-07)의 공통 저장 위치. 삭제하지 않고 상태로 관리한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `asset_id` | uuid | N |  | asset(id) | 논리 자산에서 같은 시스템의 실제 자산으로만 이동 |
| `product_id` | uuid | Y |  | product_master(id) | 연결한 표준 제품 |
| `mapping_status` | text | N |  |  | `LINKED`(product_id 있음), `UNMAPPED`(맞는 표준 제품 없음), `AMBIGUOUS`(여럿에 맞음, 확인 필요) |
| `vendor_raw`, `product_raw` | text | N |  |  | 원문 제조사·제품명(200자) |
| `category_code` | text | N |  | product_category(code) |  |
| `version_raw` | text | Y |  |  | 원본 버전 문자열(200자). 미확인이면 NULL |
| `version_status` | text | N |  |  | `KNOWN`(버전 있음), `UNKNOWN`(NULL, 0·최신으로 저장 금지) |
| `edition`, `build`, `patch` | text | Y |  |  | 각 100자(OS는 build에 커널) |
| `architecture` | text | Y |  |  | 50자 |
| `package_name`, `install_path` | text | Y |  |  | 200자, 500자. 같은 제품의 여러 설치 구분 |
| `ports` | integer[] | Y |  |  | 1~65535, 1~16개 |
| `cpe`, `purl` | text | Y |  |  | 형식만 검사(500자, 표준 제품과 같은 규칙) |
| `instance_key` | text | N |  |  | 설치 구분 키(서버 생성 SHA-256 16진 64자). (`asset_id`, `instance_key`) 고유 |
| `status` | text | N | `IN_USE` |  | `IN_USE` 사용, `NOT_USED` 미사용(근거 필수), `RETIRED` 폐기 |
| `check_enabled` | boolean | N | `true` |  | 점검 포함. false면 `exclude_reason` 필수 |
| `exclude_reason`, `evidence` | text | Y |  |  | 1,000자 |
| `verified_on` | date | Y |  |  | 확인일. `verified_unknown`과 둘 중 하나만 |
| `verified_unknown` | boolean | N | `false` |  | 확인일 미상 명시 |
| `effective_source` | text | N |  |  | 현재 값의 출처 `MANUAL`, `XLSX`, `COLLECTOR` |
| `note` | text | Y |  |  | 1,000자 |
| `row_version`, `created_*`, `updated_*` | | N | | users(id) | |

- 제약: `uq_asset_software_instance`, `ck_asset_software_mapping`, `ck_asset_software_names`, `ck_asset_software_version`, `ck_asset_software_detail`, `ck_asset_software_ports`, `ck_asset_software_cpe`, `ck_asset_software_purl`, `ck_asset_software_instance_key`, `ck_asset_software_status`, `ck_asset_software_exclude`, `ck_asset_software_exclude_len`, `ck_asset_software_evidence`, `ck_asset_software_verified`, `ck_asset_software_source`, `ck_asset_software_row_version`
- 인덱스: `ix_asset_software_asset`, `ix_asset_software_product`, `ix_asset_software_status`

### asset_software_history  (V012)

설치 제품 변경 이력. append-only(트리거). 값의 출처를 함께 남긴다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `software_id` | uuid | N |  | asset_software(id) |  |
| `change_type` | text | N |  |  | `CREATE`, `UPDATE`, `STATUS`, `MOVE`(논리 자산에서 이동) |
| `before_value`, `after_value` | jsonb | Y, N |  |  | 각 32KB 이하 |
| `reason` | text | Y |  |  | 1,000자 |
| `source` | text | N |  |  | `MANUAL`, `XLSX`, `COLLECTOR` |
| `changed_by`, `changed_at` | uuid, timestamptz | N |  | users(id) |  |

- 제약: `ck_asset_software_history_type`, `ck_asset_software_history_reason`, `ck_asset_software_history_source`, `ck_asset_software_history_size`
- 인덱스: `ix_asset_software_history_software`. 트리거: `tr_asset_software_history_append_only`, `tr_asset_software_history_no_truncate`

### code_history  (V013)

공통코드(제품 분류·자산 유형) 변경 이력. append-only(트리거).

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `code_group` | text | N |  |  | `PRODUCT_CATEGORY`, `ASSET_TYPE` |
| `code` | text | N |  |  | 코드 값 |
| `change_type` | text | N |  |  | `CREATE`, `UPDATE`(라벨·순서), `STATUS`(사용 여부, 그때의 사용 건수 포함) |
| `before_value`, `after_value` | jsonb | Y, N |  |  | 각 4KB 이하 |
| `changed_by`, `changed_at` | uuid, timestamptz | N |  | users(id) |  |

- 제약: `ck_code_history_group`, `ck_code_history_code`, `ck_code_history_type`, `ck_code_history_size`
- 인덱스: `ix_code_history_code`. 트리거: `tr_code_history_append_only`, `tr_code_history_no_truncate`

## 6. 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-12-02 | 최초 작성 (sub01 DEV-00: V001 공통 테이블, V002 웹 권한) |
| 2026-12-02 | 계정 이름을 `p2702_migration`·`p2702_web`으로 변경(D-037) |
| 2026-12-02 | 이전 계획 DB 없이 `project202701`을 새로 구성하는 기준으로 변경(D-038): 계정 `p27_migration`·`p27_web`, 기준 소스 `db/migration` |
| 2026-12-02 | 개발자 검증 통과(VERIFIED) |
| 2026-12-02 | V003 `upload_batch`(sub01 DEV-01-01), 권한 표 추가, `app_settings` 사용 키(`storage.root-path`) 추가 |
| 2026-12-02 | V004 `import_mapping`·`advisory_receipt` 추가, `upload_batch` 매핑·확정 컬럼, 권한 표 갱신(sub01 DEV-01-02) |
| 2026-12-02 | V003·V004 개발자 검증 통과(DEV-01-01·DEV-01-02) |
| 2026-12-02 | V005 `advisory`·`advisory_revision`·`advisory_cve_candidate`·`advisory_affected_candidate` 추가, 권한 표 갱신(sub01 DEV-02-01) |
| 2026-12-03 | 기본 키 기본값을 `uuidv7()`(PostgreSQL 18 전용)에서 `gen_uuid_v7()`(V001 정의, PostgreSQL 13 이상)로 변경, 함수 EXECUTE 권한 추가(D-054). 기존 DB는 다시 구성 |
| 2026-12-03 | V006 표준 제품(`product_category`·`product_master`·`product_master_history`·`product_alias`), V007 편집·승인 규칙(`advisory_draft`·`product_request`·`vulnerability`·`vulnerability_internal_seq`·`advisory_vulnerability`·`affected_product`·`affected_product_vulnerability`·`affected_version_rule`, `advisory_revision`·`advisory` 컬럼), V008 정정판·효력 종료, V009 양식 이름 추가, 권한 표 갱신(sub01 DEV-02, D-060). 개발자 적용 대기 |
| 2026-12-03 | V010 `product_request` 등록할 표준 제품 제안 컬럼(제조사·제품명·분류·버전 비교 방식·생략 자리·CPE·PURL)과 `ck_product_request_proposal`, 웹 계정 INSERT 권한 추가(D-062) |
| 2026-12-04 | JSON 항목 추가(스키마 변경 없음): `upload_batch.sheet_summary.warnings`, `advisory_receipt.raw_cells` 항목 `h`, 수신 행 경고 `HIDDEN_ROW`·`HIDDEN_COLUMN`(D-066) |
| 2026-12-04 | V014 `upload_batch.failure_reason`, `ck_upload_batch_duplicate` → `ck_upload_batch_file_presence`·`ck_upload_batch_failure_reason`, 웹 계정 INSERT 권한 추가. `advisory_receipt.raw_cells` 항목 `r`·`x`·`k` 추가(스키마 변경 없음)(sub01 DEV-01 보완, D-065). 개발자 적용 대기 |
| 2026-12-04 | V011 조직·시스템(`company`·`organization_team`·`system_code_seq`·`system_master`·`organization_history`), V012 자산·설치 제품(`asset_type`·`asset_code_seq`·`asset`·`asset_history`·`asset_software`·`asset_software_history`), V013 공통코드 관리(`product_category` 예약·잠금 컬럼, `code_history`) 추가, 트리거·권한 표 갱신(sub01 DEV-03, D-063·D-064). 개발자 적용 대기 |
