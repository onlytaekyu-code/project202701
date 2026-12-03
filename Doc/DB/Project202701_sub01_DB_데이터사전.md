# Project202701 DB 데이터 사전 (sub01 기준)

- 작성일: 2026-12-02
- 작성: Claude Code (sub01 DEV-00)
- 관련: sub01 §6.1·§6.2, 결정 D-033·D-035·D-036·D-038, 환경 명세 `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`
- 기준 소스: `db-migration/src/main/resources/db/migration/V001~V004`
- 상태: VERIFIED (2026-12-02 개발자 확인: V001~V002 적용, 테이블·컬럼·권한·트리거)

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
| 공지 업로드 | `upload_batch` | V003, V004 | 삭제 없음. 업로드 시도 1건 = 1행, 같은 파일·기준월 재업로드는 `DUPLICATE` 행 |
| 공지 적재 | `import_mapping`, `advisory_receipt` | V004 | 양식은 버전 보존, 수신 행 append-only |
| 공지·추출 후보 | `advisory`, `advisory_revision`, `advisory_cve_candidate`, `advisory_affected_candidate` | V005 | 공지·판 삭제 없음. 후보는 초안(DRAFT) 판을 다시 추출할 때만 지우고 새로 넣는다 |

## 3. 무결성 보호 (트리거)

모든 트리거는 테이블 소유자(`p27_migration`)를 포함한 모든 계정에 적용된다. 위반 시 SQLSTATE `55000`과 아래 메시지 접두어로 실패한다. 원문 메시지를 사용자에게 그대로 보여주지 않는다.

| 메시지 접두어 | 발생 조건 | 대상 |
|---|---|---|
| `P27_APPEND_ONLY` | append-only 테이블 UPDATE/DELETE/TRUNCATE | `audit_logs`, `advisory_receipt` |

## 4. 역할별 권한 (V002)

`p27_migration`은 모든 객체의 소유자(DDL 전용)이며 표에 넣지 않았다. 수집기 계정은 없다(D-038). `전체`는 테이블 단위, 컬럼 이름은 컬럼 단위 권한이다. `-`는 권한 없음.

| 테이블 | SELECT | INSERT | UPDATE | DELETE |
|---|---|---|---|---|
| `roles` | 전체 | - | - | - |
| `users` | 전체 | `login_id`, `display_name`, `password_hash`, `enabled`, `password_changed_at` | `display_name`, `password_hash`, `enabled`, `password_changed_at`, `last_login_at`, `failed_login_count`, `locked_until`, `revision`, `updated_at` | - |
| `user_roles` | 전체 | `user_id`, `role_code`, `granted_by` | - | 전체 |
| `app_settings` | 전체 | `setting_key`, `value_json`, `description`, `updated_by` | `value_json`, `description`, `revision`, `updated_at`, `updated_by` | - |
| `audit_logs` | 전체 | `actor_user_id`, `actor_label`, `action`, `object_type`, `object_id`, `outcome`, `source_ip`, `correlation_id`, `request_key`, `detail` | - | - |
| `upload_batch` (V003, V004) | 전체 | `kind`, `report_month`, `original_filename`, `file_size`, `file_sha256`, `storage_root`, `storage_key`, `status`, `duplicate_of`, `note`, `sheet_summary`, `request_key`, `created_by`, `updated_by` | `status`, `sheet_summary`, `revision`, `updated_at`, `updated_by`, (V004) `sheet_index`, `header_row`, `field_map`, `header_fingerprint`, `save_template`, `preview_summary`, `import_mapping_id`, `commit_request_key`, `committed_at`, `committed_by` | - |
| `import_mapping` (V004) | 전체 | `kind`, `header_fingerprint`, `version`, `header_texts`, `field_map`, `active`, `created_by`, `updated_by` | `active`, `updated_at`, `updated_by` | - |
| `advisory` (V005) | 전체 | `origin_receipt_id`, `created_by` | - | - |
| `advisory_revision` (V005) | 전체 | `advisory_id`, `rev_no`, `receipt_id`, `status`, `rules_version`, `extracted_at`, `extracted_by`, `cve_count`, `candidate_count`, `affected_section`, `attachment_only`, `truncated`, `created_by`, `updated_by` | `status`, `rules_version`, `extracted_at`, `extracted_by`, `cve_count`, `candidate_count`, `affected_section`, `attachment_only`, `truncated`, `row_version`, `updated_at`, `updated_by` | - |
| `advisory_cve_candidate`, `advisory_affected_candidate` (V005) | 전체 | 전체 | - | 전체 |
| `advisory_receipt` (V004) | 전체 | `batch_id`, `sheet_index`, `sheet_name`, `row_no`, `status`, `exclusion_reason`, `warnings`, `tenant_name`, `registered_raw`, `registered_on`, `source`, `title`, `content`, `required_action`, `remark`, `action_detail`, `action_due_raw`, `action_due_on`, `completed_raw`, `completed_on`, `raw_cells`, `created_by` | - | - |

함수 EXECUTE: `gen_uuid_v7()`(V001, 기본 키 기본값)은 PUBLIC에서 회수하고 `p27_web`에만 준다(V002, D-054). 기본값 함수는 INSERT하는 계정 권한으로 실행된다.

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
| `storage_root` | text | Y |  |  | 업로드 당시 저장 위치. `DUPLICATE`는 NULL |
| `storage_key` | text | Y |  |  | `advisory/YYYY/MM/<UUID>.xlsx`(서버 생성). `DUPLICATE`는 NULL |
| `status` | text | N |  |  | `RECEIVED`, `MAPPED`, `PREVIEWED`, `COMMITTED`, `FAILED`, `DUPLICATE`(sub01 §4.4) |
| `duplicate_of` | uuid | Y |  | upload_batch(id) | `DUPLICATE`일 때 원래 업로드 |
| `note` | text | Y |  |  | 비고 500자 이내 |
| `sheet_summary` | jsonb | Y |  |  | 분석 결과: 시트별 이름·숨김·행 수·열 수·헤더 후보(헤더 셀 값만). 256KB 이하 |
| `request_key` | text | N |  |  | 요청 키(D-027), 유일 |
| `revision` | bigint | N | `0` |  |  |
| `created_at` | timestamptz | N | `now()` |  |  |
| `created_by` | uuid | N |  | users(id) | 업로드한 사용자 |
| `updated_at` | timestamptz | N | `now()` |  |  |
| `updated_by` | uuid | N |  | users(id) |  |

- 제약: `uq_upload_batch_request_key`, `ck_upload_batch_kind`, `ck_upload_batch_report_month`, `ck_upload_batch_filename`, `ck_upload_batch_file_size`, `ck_upload_batch_sha256`, `ck_upload_batch_status`, `ck_upload_batch_duplicate`(DUPLICATE ⇔ 원래 업로드 있음·파일 없음), `ck_upload_batch_storage_root_len`, `ck_upload_batch_storage_key`, `ck_upload_batch_note_len`, `ck_upload_batch_sheet_summary_size`, `ck_upload_batch_request_key_len`, `ck_upload_batch_revision`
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
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_import_mapping_version`(종류·지문·버전), `ck_import_mapping_kind`, `ck_import_mapping_fingerprint`, `ck_import_mapping_version`, `ck_import_mapping_header_texts_size`, `ck_import_mapping_field_map_size`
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
| `raw_cells` | jsonb | N |  |  | 값 있는 셀 전체 `[{c, v, t, f, m}]`(열, 표시값, 유형, 수식, 병합 값). 매핑하지 않은 열 포함. 1MB 이하 |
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
| `created_at`, `created_by` | | N | | users(id) | |

- 제약: `uq_advisory_origin_receipt`

### advisory_revision  (V005)

공지 판. 판마다 근거 수신 행 1건. 상태 `DRAFT`→`REVIEW_REQUIRED`→`APPROVED`, `DEFERRED`·`SUPERSEDED`(sub01 §4.4). V005는 1판(DRAFT)과 후보 추출 정보만 쓰고, 편집·승인 정보는 DEV-02-02 migration에서 추가한다.

| 컬럼 | 타입 | NULL | 기본값 | 참조 | 설명 |
|---|---|---|---|---|---|
| `id` | uuid | PK | `gen_uuid_v7()` |  |  |
| `advisory_id` | uuid | N |  | advisory(id) |  |
| `rev_no` | integer | N |  |  | 판 번호(1부터) |
| `receipt_id` | uuid | N |  | advisory_receipt(id) | 이 판의 원문. 한 수신 행은 한 판에만 쓴다 |
| `status` | text | N | `DRAFT` |  | `DRAFT`, `REVIEW_REQUIRED`, `APPROVED`, `DEFERRED`, `SUPERSEDED` |
| `rules_version` | text | N |  |  | 후보를 만든 추출 규칙 버전(코드 상수 `ExtractionModels.RULES_VERSION`) |
| `extracted_at`, `extracted_by` | timestamptz, uuid | N |  | users(id) | 마지막 추출 시각·사용자 |
| `cve_count`, `candidate_count` | integer | N |  |  | CVE 후보 수(0~500), 영향 제품 후보 수(0~300) |
| `affected_section` | boolean | N |  |  | 본문에서 영향 제품 절(□ 영향…받는…)을 찾았는지 |
| `attachment_only` | boolean | N |  |  | 영향 제품 절이 첨부파일만 가리킴(추가자료 필요 추천, 상태는 담당자가 바꿈) |
| `truncated` | boolean | N |  |  | 상한을 넘어 일부만 담음 |
| `row_version` | integer | N | 0 |  | 낙관적 잠금. 다시 추출·편집·상태 변경마다 1 증가 |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | N | | users(id) | |

- 제약: `uq_advisory_revision_no`(공지·판 번호), `uq_advisory_revision_receipt`(수신 행), `ck_advisory_revision_rev_no`, `ck_advisory_revision_status`, `ck_advisory_revision_rules_version`, `ck_advisory_revision_counts`, `ck_advisory_revision_row_version`
- 인덱스: `ix_advisory_revision_status`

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
