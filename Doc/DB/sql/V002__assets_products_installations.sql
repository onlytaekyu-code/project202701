-- [문서용 사본] 원본: db-migration/src/main/resources/db/migration/V002__assets_products_installations.sql
-- 이 파일을 DB 클라이언트로 직접 실행하지 않는다. 적용은 db-migration(Flyway)으로만 한다(D-005).
-- 직접 실행하면 Flyway 이력(flyway_schema_history)과 어긋나 이후 migration이 실패한다.
-- 원본이 바뀌면 이 사본도 같이 갱신한다. 내용 차이가 있으면 원본이 기준이다.

-- =====================================================================
-- V002 자산·endpoint·노출 근거, 제품 사전·별칭, 설치 인스턴스
-- 관련: DEV-01 WP-01-01, FR-001/006/007/017/019, 기획안 v0.4 §5.1·§5.3·§7, D-012
-- 원칙: 삭제 대신 상태(비활성화). 원격 자격증명·개인키는 저장하지 않는다(BL-02).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 자산
-- ---------------------------------------------------------------------
CREATE TABLE assets (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    name               text NOT NULL,
    address            text NOT NULL,
    os_family          text NOT NULL,
    env                text NOT NULL,
    owner_name         text,
    criticality        text,
    description        text,
    active             boolean NOT NULL DEFAULT true,
    deactivated_at     timestamptz,
    deactivated_reason text,
    revision           bigint NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid REFERENCES users (id),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    updated_by         uuid REFERENCES users (id),
    -- endpoint의 OS군·프로토콜 호환 검증용 복합 참조 대상
    CONSTRAINT uq_assets_id_os_family UNIQUE (id, os_family),
    CONSTRAINT ck_assets_name_len CHECK (char_length(name) BETWEEN 1 AND 100 AND name = btrim(name)),
    -- address는 서비스에서 정규화(소문자, 공백 제거)한 IP/FQDN. 형식 상세 검증은 서비스 책임
    CONSTRAINT ck_assets_address_format CHECK (char_length(address) BETWEEN 1 AND 253 AND address ~ '^[a-z0-9:.\-\[\]%]+$'),
    CONSTRAINT ck_assets_os_family CHECK (os_family IN ('LINUX', 'UNIX', 'WINDOWS')),
    CONSTRAINT ck_assets_env CHECK (env IN ('DEV', 'TEST', 'PROD')),
    -- 담당자는 시스템 사용자가 아닐 수 있어 users FK를 두지 않는다(D-015). 앞뒤 공백·제어문자 금지
    CONSTRAINT ck_assets_owner_name CHECK (
        owner_name IS NULL
        OR (char_length(owner_name) BETWEEN 1 AND 100 AND owner_name = btrim(owner_name) AND owner_name !~ '[[:cntrl:]]')),
    CONSTRAINT ck_assets_criticality CHECK (criticality IS NULL OR criticality IN ('HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_assets_description_len CHECK (description IS NULL OR char_length(description) <= 1000),
    CONSTRAINT ck_assets_deactivation CHECK (
        (active AND deactivated_at IS NULL AND deactivated_reason IS NULL)
        OR (NOT active AND deactivated_at IS NOT NULL AND deactivated_reason IS NOT NULL
            AND char_length(deactivated_reason) BETWEEN 1 AND 500)),
    CONSTRAINT ck_assets_revision CHECK (revision >= 0)
);

COMMENT ON TABLE assets IS '관리 대상 자산. 불변 ID, 삭제 대신 비활성화(FR-001)';
COMMENT ON COLUMN assets.address IS '정규화된 IP/FQDN. IP만으로 자산을 병합하지 않는다(§5.1)';
COMMENT ON COLUMN assets.owner_name IS '자산 담당자 표시명(조직·외부 담당자 포함). 시스템 사용자와 연결하지 않음(D-015)';
COMMENT ON COLUMN assets.env IS 'DEV/TEST/PROD. 환경 값으로 수집을 차단하지 않으며 실제 수집은 수집기 게이트를 따른다(D-012)';

CREATE INDEX ix_assets_address ON assets (address);
CREATE INDEX ix_assets_os_family_env ON assets (os_family, env) WHERE active;
CREATE INDEX ix_assets_owner_name ON assets (owner_name) WHERE owner_name IS NOT NULL;

-- ---------------------------------------------------------------------
-- 2. 접속 endpoint (비밀 없음)
-- ---------------------------------------------------------------------
CREATE TABLE asset_endpoints (
    id                   uuid PRIMARY KEY DEFAULT uuidv7(),
    asset_id             uuid NOT NULL,
    os_family            text NOT NULL,
    protocol             text NOT NULL,
    port                 integer NOT NULL,
    network_zone         text,
    credential_ref       text,
    identity_fingerprint text,
    identity_verified_at timestamptz,
    identity_verified_by uuid REFERENCES users (id),
    authorization_ref    text,
    enabled              boolean NOT NULL DEFAULT false,
    revision             bigint NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    created_by           uuid REFERENCES users (id),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    updated_by           uuid REFERENCES users (id),
    -- 작업이 (endpoint, 자산) 쌍을 함께 참조하기 위한 대상(다른 자산의 endpoint 사용 방지)
    CONSTRAINT uq_asset_endpoints_id_asset UNIQUE (id, asset_id),
    -- 자산 OS군 변경 시 함께 갱신되며, 활성 endpoint의 프로토콜이 맞지 않으면 변경이 거부된다
    CONSTRAINT fk_asset_endpoints_asset FOREIGN KEY (asset_id, os_family)
        REFERENCES assets (id, os_family) ON UPDATE CASCADE,
    CONSTRAINT ck_asset_endpoints_os_family CHECK (os_family IN ('LINUX', 'UNIX', 'WINDOWS')),
    CONSTRAINT ck_asset_endpoints_protocol CHECK (protocol IN ('SSH', 'WINRM_HTTPS')),
    -- OS군·프로토콜 호환(D-012). 비활성 endpoint는 OS군 변경 이력 보존을 위해 예외
    CONSTRAINT ck_asset_endpoints_protocol_compat CHECK (
        NOT enabled
        OR (os_family IN ('LINUX', 'UNIX') AND protocol = 'SSH')
        OR (os_family = 'WINDOWS' AND protocol = 'WINRM_HTTPS')),
    CONSTRAINT ck_asset_endpoints_port CHECK (port BETWEEN 1 AND 65535),
    CONSTRAINT ck_asset_endpoints_zone_format CHECK (network_zone IS NULL OR network_zone ~ '^[A-Z0-9][A-Z0-9_-]{0,31}$'),
    -- 수집기 로컬 프로필 참조 ID만 저장한다. 비밀번호·키 내용 저장 금지
    CONSTRAINT ck_asset_endpoints_credential_ref_format CHECK (credential_ref IS NULL OR credential_ref ~ '^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$'),
    -- 공개 지문/인증서 식별 정보(예: SHA256:...). 비밀 아님
    CONSTRAINT ck_asset_endpoints_fingerprint_len CHECK (identity_fingerprint IS NULL OR char_length(identity_fingerprint) BETWEEN 8 AND 256),
    CONSTRAINT ck_asset_endpoints_verified CHECK (
        (identity_verified_at IS NULL AND identity_verified_by IS NULL)
        OR (identity_verified_at IS NOT NULL AND identity_fingerprint IS NOT NULL)),
    CONSTRAINT ck_asset_endpoints_authorization_ref_len CHECK (authorization_ref IS NULL OR char_length(authorization_ref) BETWEEN 1 AND 200),
    CONSTRAINT ck_asset_endpoints_revision CHECK (revision >= 0)
);

COMMENT ON TABLE asset_endpoints IS '자산 접속 endpoint. 자격증명은 수집기 로컬 프로필 참조만 저장(BL-02)';
COMMENT ON COLUMN asset_endpoints.credential_ref IS '수집기 로컬에서 허용한 비밀 없는 프로필 참조 ID(UI-03-F10)';
COMMENT ON COLUMN asset_endpoints.identity_fingerprint IS '검증된 SSH 호스트 키 지문 또는 WinRM 인증서 식별 정보(UI-03-F11)';
COMMENT ON COLUMN asset_endpoints.authorization_ref IS '실제 수집 허가 기록 참조. 없으면 REAL 수집은 CONFIG_REQUIRED(UI-03-F13)';

-- 자산당 활성 endpoint는 하나
CREATE UNIQUE INDEX uq_asset_endpoints_enabled_per_asset ON asset_endpoints (asset_id) WHERE enabled;
CREATE INDEX ix_asset_endpoints_asset ON asset_endpoints (asset_id);

-- ---------------------------------------------------------------------
-- 3. 제품 사전·별칭
-- ---------------------------------------------------------------------
CREATE TABLE software_products (
    id             uuid PRIMARY KEY DEFAULT uuidv7(),
    vendor         text,
    canonical_name text NOT NULL,
    category       text NOT NULL,
    version_scheme text NOT NULL,
    support_level  text NOT NULL,
    description    text,
    revision       bigint NOT NULL DEFAULT 0,
    created_at     timestamptz NOT NULL DEFAULT now(),
    created_by     uuid REFERENCES users (id),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     uuid REFERENCES users (id),
    CONSTRAINT ck_software_products_vendor_len CHECK (vendor IS NULL OR char_length(vendor) BETWEEN 1 AND 100),
    CONSTRAINT ck_software_products_name_len CHECK (char_length(canonical_name) BETWEEN 1 AND 150 AND canonical_name = btrim(canonical_name)),
    CONSTRAINT ck_software_products_category CHECK (category IN (
        'OS_COMPONENT', 'SECURITY_TOOL', 'RUNTIME', 'WEB_SERVER', 'WAS', 'DATABASE', 'MIDDLEWARE', 'LIBRARY', 'OTHER')),
    CONSTRAINT ck_software_products_version_scheme CHECK (version_scheme IN (
        'RPM', 'DPKG', 'DOTTED_NUMERIC', 'JAVA', 'SEMVER', 'WINDOWS_BUILD', 'AIX_LPP', 'SOLARIS_PKG', 'HPUX_SW', 'OPAQUE')),
    CONSTRAINT ck_software_products_support_level CHECK (support_level IN ('SUPPORTED', 'LIMITED', 'NOT_SUPPORTED', 'CATALOG_ONLY')),
    CONSTRAINT ck_software_products_description_len CHECK (description IS NULL OR char_length(description) <= 1000),
    CONSTRAINT ck_software_products_revision CHECK (revision >= 0)
);

COMMENT ON TABLE software_products IS '제품 사전. 식별 ID 불변, 임의 병합 금지(UI-16)';
COMMENT ON COLUMN software_products.version_scheme IS '버전 비교 체계. OPAQUE는 비교 불가로 항상 확인 필요';

-- 공급사+정규명 중복 방지(대소문자 무시, 공급사 미지정 포함)
CREATE UNIQUE INDEX uq_software_products_vendor_name
    ON software_products (lower(coalesce(vendor, '')), lower(canonical_name));

CREATE TABLE product_aliases (
    id               uuid PRIMARY KEY DEFAULT uuidv7(),
    product_id       uuid NOT NULL REFERENCES software_products (id),
    alias            text NOT NULL,
    scheme           text NOT NULL,
    mapping_revision integer NOT NULL DEFAULT 1,
    approved_flag    boolean NOT NULL DEFAULT false,
    approved_at      timestamptz,
    approved_by      uuid REFERENCES users (id),
    created_at       timestamptz NOT NULL DEFAULT now(),
    created_by       uuid REFERENCES users (id),
    CONSTRAINT ck_product_aliases_alias_len CHECK (char_length(alias) BETWEEN 1 AND 200),
    CONSTRAINT ck_product_aliases_scheme CHECK (scheme IN (
        'RPM', 'DPKG', 'AIX_LPP', 'SOLARIS_PKG', 'HPUX_SW', 'WINDOWS_UNINSTALL', 'PROCESS', 'FILE', 'MANUAL')),
    CONSTRAINT ck_product_aliases_mapping_revision CHECK (mapping_revision >= 1),
    CONSTRAINT ck_product_aliases_approval CHECK (
        (NOT approved_flag AND approved_at IS NULL AND approved_by IS NULL)
        OR (approved_flag AND approved_at IS NOT NULL))
);

COMMENT ON TABLE product_aliases IS '제품 별칭. 같은 출처의 같은 별칭은 한 제품에만 연결(충돌 방지)';
COMMENT ON COLUMN product_aliases.scheme IS '별칭 출처(패키지 관리자, Windows Uninstall 표시명, 프로세스 등)';

CREATE UNIQUE INDEX uq_product_aliases_scheme_alias ON product_aliases (scheme, lower(alias));
CREATE INDEX ix_product_aliases_product ON product_aliases (product_id);

-- ---------------------------------------------------------------------
-- 4. 설치 인스턴스
-- ---------------------------------------------------------------------
CREATE TABLE installations (
    id                     uuid PRIMARY KEY DEFAULT uuidv7(),
    asset_id               uuid NOT NULL REFERENCES assets (id),
    product_id             uuid NOT NULL REFERENCES software_products (id),
    origin                 text NOT NULL,
    locator_key            text NOT NULL,
    package_id             text,
    install_path           text,
    lifecycle              text NOT NULL DEFAULT 'ACTIVE',
    linked_installation_id uuid REFERENCES installations (id),
    first_seen_at          timestamptz,
    revision               bigint NOT NULL DEFAULT 0,
    created_at             timestamptz NOT NULL DEFAULT now(),
    created_by             uuid REFERENCES users (id),
    updated_at             timestamptz NOT NULL DEFAULT now(),
    updated_by             uuid REFERENCES users (id),
    -- 버전은 locator에 포함하지 않는다. 같은 제품의 서로 다른 설치 위치는 별도 인스턴스(T-01, §5.3)
    CONSTRAINT uq_installations_locator UNIQUE (asset_id, product_id, locator_key),
    -- 하위 테이블이 (설치, 자산) 쌍을 함께 참조하여 다른 자산의 설치를 가리키지 못하게 한다
    CONSTRAINT uq_installations_id_asset UNIQUE (id, asset_id),
    CONSTRAINT ck_installations_origin CHECK (origin IN ('AUTO', 'MANUAL')),
    CONSTRAINT ck_installations_locator_len CHECK (char_length(locator_key) BETWEEN 1 AND 512),
    CONSTRAINT ck_installations_package_id_len CHECK (package_id IS NULL OR char_length(package_id) <= 256),
    CONSTRAINT ck_installations_install_path_len CHECK (install_path IS NULL OR char_length(install_path) <= 1024),
    CONSTRAINT ck_installations_lifecycle CHECK (lifecycle IN ('ACTIVE', 'REMOVAL_CANDIDATE', 'REMOVED', 'RETIRED')),
    -- 수동 등록 인스턴스만 자동 수집 인스턴스에 연결할 수 있다. 자동 병합 금지(T-24)
    CONSTRAINT ck_installations_link CHECK (
        linked_installation_id IS NULL OR (origin = 'MANUAL' AND linked_installation_id <> id)),
    CONSTRAINT ck_installations_revision CHECK (revision >= 0)
);

COMMENT ON TABLE installations IS '설치 인스턴스. (자산, 제품, locator) 단위로 구분하며 버전은 관측값(FR-007/019)';
COMMENT ON COLUMN installations.origin IS 'AUTO=수집 발견, MANUAL=작업자 수동 등록(D-012 신규 컬럼)';
COMMENT ON COLUMN installations.locator_key IS '안정적 위치 식별자(패키지 ID, 설치 경로 등). MANUAL은 서비스가 생성';
COMMENT ON COLUMN installations.linked_installation_id IS '수동 등록 인스턴스를 검토 후 연결한 자동 수집 인스턴스';

CREATE INDEX ix_installations_asset_product ON installations (asset_id, product_id);
CREATE INDEX ix_installations_product ON installations (product_id);
CREATE INDEX ix_installations_linked ON installations (linked_installation_id) WHERE linked_installation_id IS NOT NULL;

-- ---------------------------------------------------------------------
-- 5. 노출 근거 (append-only)
-- ---------------------------------------------------------------------
-- 설치·실행·내부 접근·외부 노출은 별도로 관리한다. 리스닝 포트만으로 인터넷 노출을 확정하지 않는다(T-06).
CREATE TABLE exposure_evidence (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    asset_id        uuid NOT NULL REFERENCES assets (id),
    installation_id uuid,
    exposure_type   text NOT NULL,
    claim           text NOT NULL DEFAULT 'UNKNOWN',
    source          text NOT NULL,
    confidence      text NOT NULL,
    evidence_note   text,
    checked_at      timestamptz NOT NULL,
    recorded_by     uuid REFERENCES users (id),
    created_at      timestamptz NOT NULL DEFAULT now(),
    -- 설치를 지정하면 같은 자산의 설치여야 한다(MATCH SIMPLE: installation_id NULL이면 검사 생략)
    CONSTRAINT fk_exposure_evidence_installation FOREIGN KEY (installation_id, asset_id)
        REFERENCES installations (id, asset_id),
    CONSTRAINT ck_exposure_evidence_type CHECK (exposure_type IN ('INTERNAL_ACCESS', 'INTERNET_EXPOSURE')),
    CONSTRAINT ck_exposure_evidence_claim CHECK (claim IN ('UNKNOWN', 'NOT_EXPOSED', 'EXPOSED')),
    CONSTRAINT ck_exposure_evidence_source CHECK (source IN ('ADMIN_CLAIM', 'OBSERVED')),
    CONSTRAINT ck_exposure_evidence_confidence CHECK (confidence IN ('CONFIRMED', 'INFERRED')),
    CONSTRAINT ck_exposure_evidence_note_len CHECK (evidence_note IS NULL OR char_length(evidence_note) <= 2000),
    -- 관리자 주장은 기록자가 있어야 한다
    CONSTRAINT ck_exposure_evidence_admin_recorder CHECK (source <> 'ADMIN_CLAIM' OR recorded_by IS NOT NULL)
);

COMMENT ON TABLE exposure_evidence IS '내부 접근/외부 노출 근거 이력. append-only, 최신 근거가 현재 상태';

CREATE INDEX ix_exposure_evidence_asset ON exposure_evidence (asset_id, exposure_type, checked_at DESC);

CREATE TRIGGER tr_exposure_evidence_append_only
    BEFORE UPDATE OR DELETE ON exposure_evidence
    FOR EACH ROW EXECUTE FUNCTION tg_reject_modification();

CREATE TRIGGER tr_exposure_evidence_no_truncate
    BEFORE TRUNCATE ON exposure_evidence
    FOR EACH STATEMENT EXECUTE FUNCTION tg_reject_modification();
