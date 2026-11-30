# Project202701 DB ERD

- 작성일: 2026-11-30
- 작성: Claude Code (DEV-01 WP-01-01)
- 기준 소스: `db-migration/src/main/resources/db/migration/V001~V007` (FK 정의를 파싱해 생성)
- 컬럼·제약 상세: `Doc/DB/Project202701_DB_데이터사전.md`
- 상태: IMPLEMENTED. migration 적용은 개발자 수행 예정(NOT_RUN)

## 읽는 법

- 가독성을 위해 그룹별로 나눴다. 각 다이어그램에는 기본 키(PK), 외래 키(FK), 주요 상태·코드 컬럼만 표시한다.
- `||--o{` 는 필수 참조(NOT NULL FK), `|o--o{` 는 선택 참조(NULL 허용 FK)다. 관계 이름은 자식 테이블의 FK 컬럼이다.
- 복합 FK는 첫 컬럼 이름으로 표시한다(예: `scan_jobs.endpoint_id` = `(endpoint_id, asset_id)`).
- `users` 참조(created_by, updated_by, author, actor 등)는 첫 다이어그램 외에는 생략했다.
- 다형 참조(`override_events.override_id`, `reconciliation.observation_id`, `change_events.*_observation_id`)는 `subject_type`에 따라 대상 테이블이 달라 FK가 없다.


## 사용자·감사·설정

```mermaid
erDiagram
    roles {
        text code PK
        text name
    }
    users {
        uuid id PK
        text login_id
        bool enabled
        bigint revision
    }
    user_roles {
        uuid user_id PK, FK
        text role_code PK, FK
        uuid granted_by FK
    }
    app_settings {
        text setting_key PK
        bigint revision
        uuid updated_by FK
    }
    audit_logs {
        uuid id PK
        timestamptz occurred_at
        uuid actor_user_id FK
        text action
        text object_type
        text outcome
        text request_key
    }
    saved_filters {
        uuid id PK
        uuid owner_user_id FK
        text name
        bigint revision
    }
    users ||--o{ user_roles : "user_id"
    roles ||--o{ user_roles : "role_code"
    users |o--o{ user_roles : "granted_by"
    users |o--o{ app_settings : "updated_by"
    users |o--o{ audit_logs : "actor_user_id"
    users ||--o{ saved_filters : "owner_user_id"
```

## 자산·제품·설치

```mermaid
erDiagram
    assets {
        uuid id PK
        text name
        text os_family
        text env
        bool active
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    asset_endpoints {
        uuid id PK
        uuid asset_id FK
        text os_family FK
        text protocol
        uuid identity_verified_by FK
        bool enabled
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    software_products {
        uuid id PK
        text canonical_name
        text version_scheme
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    product_aliases {
        uuid id PK
        uuid product_id FK
        uuid approved_by FK
        uuid created_by FK
    }
    installations {
        uuid id PK
        uuid asset_id FK
        uuid product_id FK
        text origin
        text locator_key
        text lifecycle
        uuid linked_installation_id FK
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    exposure_evidence {
        uuid id PK
        uuid asset_id FK
        uuid installation_id FK
        uuid recorded_by FK
    }
    assets ||--o{ asset_endpoints : "asset_id"
    software_products ||--o{ product_aliases : "product_id"
    assets ||--o{ installations : "asset_id"
    software_products ||--o{ installations : "product_id"
    installations |o--o{ installations : "linked_installation_id"
    assets ||--o{ exposure_evidence : "asset_id"
    installations |o--o{ exposure_evidence : "installation_id"
```

## 규칙·수집 큐

```mermaid
erDiagram
    detection_rules {
        uuid id PK
        uuid product_id FK
        text os_family
        text name
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    detection_rule_versions {
        uuid id PK
        uuid rule_id FK
        int version_no
        text state
        uuid author FK
        uuid tested_run_id FK
        uuid activated_by FK
        uuid disabled_by FK
    }
    rule_sets {
        uuid id PK
        text name
        text state
        uuid created_by FK
        uuid activated_by FK
    }
    rule_set_members {
        uuid rule_set_id PK, FK
        uuid rule_version_id PK, FK
    }
    workers {
        uuid id PK
    }
    collection_schedules {
        uuid id PK
        uuid asset_id FK
        text job_type
        bool enabled
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    scan_jobs {
        uuid id PK
        uuid asset_id FK
        uuid endpoint_id FK
        text job_type
        uuid ruleset_id FK
        text mode
        text request_key
        text status
        uuid worker_id FK
        uuid lease_token
        uuid schedule_id FK
        uuid requested_by FK
    }
    scan_runs {
        uuid id PK
        uuid job_id FK
        int attempt_no
        uuid lease_token
        uuid worker_id FK
        text mode
        text outcome
    }
    scan_coverage {
        uuid id PK
        uuid run_id FK
        text outcome
        timestamptz observed_at
    }
    assets {
        uuid id PK
        text name
        text os_family
        text env
        bool active
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    asset_endpoints {
        uuid id PK
        uuid asset_id FK
        text os_family FK
        text protocol
        uuid identity_verified_by FK
        bool enabled
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    software_products {
        uuid id PK
        text canonical_name
        text version_scheme
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    assets ||--o{ asset_endpoints : "asset_id"
    software_products ||--o{ detection_rules : "product_id"
    detection_rules ||--o{ detection_rule_versions : "rule_id"
    rule_sets ||--o{ rule_set_members : "rule_set_id"
    detection_rule_versions ||--o{ rule_set_members : "rule_version_id"
    assets |o--o{ collection_schedules : "asset_id"
    assets ||--o{ scan_jobs : "asset_id"
    rule_sets |o--o{ scan_jobs : "ruleset_id"
    workers |o--o{ scan_jobs : "worker_id"
    collection_schedules |o--o{ scan_jobs : "schedule_id"
    asset_endpoints ||--o{ scan_jobs : "endpoint_id"
    scan_jobs ||--o{ scan_runs : "job_id"
    workers ||--o{ scan_runs : "worker_id"
    scan_runs |o--o{ detection_rule_versions : "tested_run_id"
    scan_runs ||--o{ scan_coverage : "run_id"
```

## 자동 관측(A)·수동 보정(M)·정합성

```mermaid
erDiagram
    scan_runs {
        uuid id PK
        uuid job_id FK
        int attempt_no
        uuid lease_token
        uuid worker_id FK
        text mode
        text outcome
    }
    evidence {
        uuid id PK
        uuid run_id FK
        uuid rule_version_id FK
        timestamptz observed_at
    }
    os_observations {
        uuid id PK
        uuid run_id FK
        uuid asset_id FK
        text raw_version
        uuid evidence_id FK
        timestamptz observed_at
    }
    observations {
        uuid id PK
        uuid run_id FK
        uuid installation_id FK
        text raw_version
        text version_scheme
        uuid evidence_id FK
        timestamptz observed_at
    }
    latest_os {
        uuid asset_id PK, FK
        uuid observation_id FK
        uuid last_run_id FK
        text detection_state
    }
    latest_installation {
        uuid installation_id PK, FK
        uuid observation_id FK
        uuid last_run_id FK
        text detection_state
    }
    change_events {
        uuid id PK
        uuid asset_id FK
        uuid installation_id FK
        text subject_type
        text event_type
        uuid run_id FK
        timestamptz occurred_at
    }
    os_overrides {
        uuid id PK
        uuid asset_id FK
        text field_code
        uuid base_observation_id FK
        bool active
        bigint revision
        uuid author FK
        text request_key
        uuid deactivated_by FK
    }
    installation_overrides {
        uuid id PK
        uuid installation_id FK
        text field_code
        uuid base_observation_id FK
        bool active
        bigint revision
        uuid author FK
        text request_key
        uuid deactivated_by FK
    }
    override_events {
        uuid id PK
        text subject_type
        uuid subject_id
        text field_code
        text event_type
        uuid actor FK
        text request_key
        timestamptz occurred_at
    }
    reconciliation {
        text subject_type PK
        uuid subject_id PK
        text field_code PK
        text comparison_state
        text review_state
        bigint revision
    }
    reconciliation_events {
        uuid id PK
        text subject_type
        uuid subject_id
        text field_code
        text event_type
        uuid actor FK
        text request_key
        timestamptz occurred_at
    }
    assets {
        uuid id PK
        text name
        text os_family
        text env
        bool active
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    installations {
        uuid id PK
        uuid asset_id FK
        uuid product_id FK
        text origin
        text locator_key
        text lifecycle
        uuid linked_installation_id FK
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    assets ||--o{ installations : "asset_id"
    installations |o--o{ installations : "linked_installation_id"
    scan_runs ||--o{ evidence : "run_id"
    scan_runs ||--o{ os_observations : "run_id"
    assets ||--o{ os_observations : "asset_id"
    evidence |o--o{ os_observations : "evidence_id"
    scan_runs ||--o{ observations : "run_id"
    installations ||--o{ observations : "installation_id"
    evidence |o--o{ observations : "evidence_id"
    assets ||--o{ latest_os : "asset_id"
    os_observations |o--o{ latest_os : "observation_id"
    scan_runs |o--o{ latest_os : "last_run_id"
    installations ||--o{ latest_installation : "installation_id"
    observations |o--o{ latest_installation : "observation_id"
    scan_runs |o--o{ latest_installation : "last_run_id"
    assets ||--o{ change_events : "asset_id"
    scan_runs ||--o{ change_events : "run_id"
    installations |o--o{ change_events : "installation_id"
    assets ||--o{ os_overrides : "asset_id"
    os_observations |o--o{ os_overrides : "base_observation_id"
    installations ||--o{ installation_overrides : "installation_id"
    observations |o--o{ installation_overrides : "base_observation_id"
```

## 이슈·판단·엑셀

```mermaid
erDiagram
    security_issues {
        uuid id PK
        text state
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    issue_conditions {
        uuid id PK
        uuid issue_id FK
        uuid product_id FK
        text version_scheme
        text os_family
        text env
        uuid created_by FK
    }
    issue_search_runs {
        uuid id PK
        uuid issue_id FK
        uuid requested_by FK
        text request_key
    }
    issue_candidates {
        uuid id PK
        uuid search_run_id FK
        uuid asset_id FK
        uuid installation_id FK
        text match_state
        uuid basis_observation_id FK
        uuid basis_override_id FK
    }
    assessments {
        uuid id PK
        uuid issue_id FK
        uuid asset_id FK
        uuid installation_id FK
        uuid basis_search_run_id FK
        text impact_state
        text action_state
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    assessment_events {
        uuid id PK
        uuid assessment_id FK
        uuid actor FK
        text request_key
        timestamptz occurred_at
    }
    import_batches {
        uuid id PK
        text template_type
        uuid owner_user_id FK
        text status
        bigint revision
    }
    import_rows {
        uuid id PK
        uuid batch_id FK
        text status
    }
    software_products {
        uuid id PK
        text canonical_name
        text version_scheme
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    assets {
        uuid id PK
        text name
        text os_family
        text env
        bool active
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    installations {
        uuid id PK
        uuid asset_id FK
        uuid product_id FK
        text origin
        text locator_key
        text lifecycle
        uuid linked_installation_id FK
        bigint revision
        uuid created_by FK
        uuid updated_by FK
    }
    observations {
        uuid id PK
        uuid run_id FK
        uuid installation_id FK
        text raw_version
        text version_scheme
        uuid evidence_id FK
        timestamptz observed_at
    }
    installation_overrides {
        uuid id PK
        uuid installation_id FK
        text field_code
        uuid base_observation_id FK
        bool active
        bigint revision
        uuid author FK
        text request_key
        uuid deactivated_by FK
    }
    assets ||--o{ installations : "asset_id"
    software_products ||--o{ installations : "product_id"
    installations |o--o{ installations : "linked_installation_id"
    installations ||--o{ observations : "installation_id"
    installations ||--o{ installation_overrides : "installation_id"
    observations |o--o{ installation_overrides : "base_observation_id"
    security_issues ||--o{ issue_conditions : "issue_id"
    software_products ||--o{ issue_conditions : "product_id"
    security_issues ||--o{ issue_search_runs : "issue_id"
    issue_search_runs ||--o{ issue_candidates : "search_run_id"
    assets ||--o{ issue_candidates : "asset_id"
    observations |o--o{ issue_candidates : "basis_observation_id"
    installation_overrides |o--o{ issue_candidates : "basis_override_id"
    installations |o--o{ issue_candidates : "installation_id"
    security_issues ||--o{ assessments : "issue_id"
    assets ||--o{ assessments : "asset_id"
    issue_search_runs |o--o{ assessments : "basis_search_run_id"
    installations |o--o{ assessments : "installation_id"
    assessments ||--o{ assessment_events : "assessment_id"
    import_batches ||--o{ import_rows : "batch_id"
```

<!-- users 참조(created_by, updated_by, author, actor 등)는 다이어그램 가독성을 위해 1절 외에는 생략 -->
