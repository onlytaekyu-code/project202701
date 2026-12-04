# Project202701 DB 환경 및 계정 명세 (sub01 기준 새 구성)

- 작성일: 2026-12-02
- 관련: sub01 DEV-00, 결정 D-008·D-036·D-038(`Doc/docs/decisions-claude.md`), sub01 §6
- 범위: 침해예방 취약점 관리(sub01) 개발 DB를 빈 서버에 처음 구성하는 절차. 데이터베이스·스키마·계정 초기 구성, migration 실행, 각 실행 단위의 접속 방법. 이전 계획의 명세는 `Doc/261202/DB/Project202701_DB_환경_및_계정_명세.md`.
- 상태: VERIFIED (2026-12-02 개발자 확인: 초기 구성, migration V001~V002, 관리자 계정, 웹 기동·로그인. `Doc/CheckList/Project202701_sub01_DEV-00_개발자검증목록.md`)

## 1. 구성 요약

이전 계획 DB가 없는 상태에서 처음 만드는 것을 기준으로 한다(D-038). 같은 서버에 이전 계획의 `project202701` DB와 `p27_*` 계정이 남아 있으면 먼저 백업하고 8절로 정리한다.

| 항목 | 값 | 근거 |
|---|---|---|
| DB 서버 | 개발자별 로컬 PostgreSQL(13 이상), `localhost:<포트>` (공용 개발 DB 없음) | D-053, D-054 |
| 데이터베이스 | `project202701` | D-008, D-038 |
| 인코딩 | UTF-8 (`TEMPLATE template0`) | - |
| 업무 스키마 | `app` (소유자 `p27_migration`) | D-008 |
| `public` 스키마 | 사용하지 않음 (PUBLIC 권한 회수) | D-008 |
| DB 기본 시간대 | `UTC` (저장 UTC, 화면 Asia/Seoul) | sub01 §2.1 |
| Flyway 이력 테이블 | `app.flyway_schema_history` | D-008 |
| migration | `db-migration/src/main/resources/db/migration`, V001부터 | D-038 |
| 테이블 이름 | sub01 §6.1 그대로 | D-035, D-038 |

PostgreSQL 13 이상에서 동작한다(D-054). 특정 상위 버전에만 있는 기능(예: 18의 `uuidv7()`)은 쓰지 않는다. 기본 키는 V001에서 정의한 `gen_uuid_v7()`(UUIDv7 형식)이 만든다. 하한 13은 `gen_random_uuid()` 내장 버전이며, Flyway 11.14 Community는 PostgreSQL 10 이상을 지원한다.

### 1.1 개발자별 로컬 DB (D-053)

- 공용 개발 DB는 없다. 개발자마다 자기 PC의 PostgreSQL(13 이상)에 이 문서의 구성을 따로 만든다. 데이터는 PC마다 다르고 스키마는 같은 migration으로 맞춘다.
- 이미 설치된 PostgreSQL(13 이상)을 그대로 쓸 수 있다. 이 문서의 `<포트>`는 그 서버의 포트다(기본 5432).
- 다른 PC에서 접속하지 않도록 `listen_addresses`는 기본값(`localhost`)으로 둔다.
- psql은 접속할 서버와 같은 버전을 쓴다(예: `C:\Program Files\PostgreSQL\13\bin\psql.exe`). PATH에 없으면 전체 경로로 실행한다.
- 버전 확인: `SELECT version();`이 13 이상이고 `SELECT gen_random_uuid();`이 값을 돌려준다.

### 1.2 이전 migration으로 만든 DB의 재구성 (D-054)

2026-12-03에 V001~V005를 고쳤다(`uuidv7()` → `gen_uuid_v7()`, V002에 함수 권한 추가). 그 전 파일로 만든 DB에 db-migration을 실행하면 Flyway 검증(`validate-on-migrate`)이 V001 checksum 불일치로 중단한다. 이 경우:

1. 남길 데이터가 있으면 먼저 백업한다(개발 데이터는 공지 XLSX를 다시 올리면 복원된다).
2. 8절 정리 절차로 DB와 계정을 지운다.
3. 4절 초기 구성 → 5절 migration → 6절 관리자 계정 순으로 다시 만든다.

`flyway repair`로 checksum만 맞추지 않는다. 이미 만든 테이블의 기본값이 `uuidv7()`으로 남아 PostgreSQL 13 등에서 다른 구조가 된다.

## 2. 계정 명세

| 계정 | 용도 | 사용 실행 단위 | 환경변수 | 권한 |
|---|---|---|---|---|
| `p27_migration` | DDL 전용 | db-migration | `MIGRATION_DB_*` | DB 소유자, `app` 스키마 소유자. web에서 사용 금지 |
| `p27_web` | 웹 런타임 | web | `WEB_DB_*` | `CONNECT`, `app` `USAGE`, 테이블·컬럼 권한(migration V002, 데이터 사전 4절) |

- 두 계정 모두 `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS`다.
- 두 계정 모두 `project202701`에서 `search_path = app`이다.
- 런타임 계정은 `app` 스키마에 객체를 만들 수 없다(`CREATE` 권한 없음).
- 수집기 계정은 만들지 않는다. sub01의 오프라인 수집기는 DB에 접속하지 않고 JSON 파일을 만들며, 업로드는 웹이 받는다.

## 3. 접속 설정 (D-055)

접속 정보와 비밀번호는 Git에 커밋하지 않는다. 저장소 안 `src/main/resources/application.properties`에는 기본값이 없으므로, 아래 둘 중 어느 것도 없으면 기동에 실패한다.

| 순서 | 방식 | 쓰는 곳 |
|---|---|---|
| 1 | 실행 모듈 폴더의 `config/application.properties` (Git 제외) | 개발 PC (기본) |
| 2 | 환경변수 `MIGRATION_DB_*`, `WEB_DB_*` | 서버·운영, 파일을 두지 않은 PC |

### 3.1 개발 PC: config/application.properties

Spring Boot는 실행 디렉터리의 `config/application.properties`를 자동으로 읽고, 이 값이 jar 안 설정보다 앞선다. 모듈마다 파일을 하나씩 둔다.

`db-migration/config/application.properties`

```properties
spring.datasource.url=jdbc:postgresql://localhost:<포트>/project202701
spring.datasource.username=p27_migration
spring.datasource.password=<p27_migration 비밀번호>
```

`web/config/application.properties`

```properties
spring.datasource.url=jdbc:postgresql://localhost:<포트>/project202701
spring.datasource.username=p27_web
spring.datasource.password=<p27_web 비밀번호>
```

- 두 폴더는 `.gitignore`(`/web/config/`, `/db-migration/config/`)에 등록되어 있다. 저장 후 `git status`에 나타나지 않는지 확인한다.
- **실행 디렉터리가 모듈 폴더여야 읽힌다.** Eclipse Run Configuration은 기본 작업 디렉터리가 모듈 폴더(`${workspace_loc:project202701-web}` 등)라 그대로 된다. Arguments 탭 Working directory를 바꾸지 않는다. `java -jar`는 모듈 폴더로 이동해 실행한다(5·7절).
- 웹 계정 파일에 `p27_migration`을 넣지 않는다(계정 분리, D-008).
- 개발 PC 전용이다. 파일을 메일·메신저·공유 폴더로 주고받지 않는다.
- 파일이 있을 때 일시적으로 다른 값을 쓰려면 환경변수 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`로 덮는다(`WEB_DB_*`는 파일보다 뒤라 무시된다).

### 3.2 서버·운영: 환경변수

| 실행 단위 | URL | 사용자 | 비밀번호 |
|---|---|---|---|
| db-migration | `MIGRATION_DB_URL` | `MIGRATION_DB_USERNAME` | `MIGRATION_DB_PASSWORD` |
| web | `WEB_DB_URL` | `WEB_DB_USERNAME` | `WEB_DB_PASSWORD` |

URL은 `jdbc:postgresql://localhost:<포트>/project202701`이다(1.1절). 서버에는 `config/application.properties`를 두지 않는다.

- 환경변수는 사용자 범위로 등록한다. 시스템 범위·스크립트·Run Configuration 공유 파일에 넣지 않는다.
- 환경변수를 바꾼 뒤에는 Eclipse·PowerShell 창을 다시 시작해야 반영된다.

## 4. 초기 구성 절차 (개발자 수행, 1회)

### 4.1 사전 확인

1. PostgreSQL 서버에 관리자 계정(예: `postgres`)으로 접속할 수 있어야 한다.
2. 이 PC에 `psql`이 있어야 한다(예: `C:\Program Files\PostgreSQL\<버전>\bin`). 스크립트는 `\password`, `\c`를 쓰므로 pgAdmin Query Tool에서는 실행할 수 없다.
3. 같은 서버에 `project202701` DB나 `p27_migration`, `p27_web` 계정이 이미 있으면 스크립트가 첫 오류에서 중단된다. 이전 계획 DB가 남아 있으면 필요한 백업 후 8절로 정리한다.

### 4.2 스크립트 실행

저장소 루트에서 PowerShell로 실행한다.

```powershell
psql -h localhost -p <포트> -U postgres -d postgres -f Doc/DB/sql/00_bootstrap.sql
```

- 처음에 `postgres` 비밀번호를 묻고, 이어서 두 계정의 비밀번호를 각각 두 번씩 묻는다.
- 계정 비밀번호는 서버 버전과 관계없이 scram-sha-256으로 저장된다(스크립트가 `password_encryption`을 지정, D-054).
- 비밀번호는 화면과 명령 이력에 남지 않는다. 입력한 비밀번호는 개인 보안 저장소에 따로 보관한다.
- 오류가 나면 그 자리에서 중단된다(`ON_ERROR_STOP`). 이미 일부가 만들어졌으면 8절의 정리 절차 후 다시 실행한다.

### 4.3 구성 확인 (조회만 수행)

```powershell
psql -h localhost -p <포트> -U postgres -d project202701
```

```sql
-- 계정 속성
SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolcanlogin
FROM pg_roles WHERE rolname IN ('p27_migration', 'p27_web');

-- DB 소유자, 인코딩, 접근 권한 (p27_web만 c 권한)
\l project202701

-- 스키마 소유자와 권한 (app: 소유자 p27_migration, p27_web=U)
\dn+

-- 계정별 search_path, DB 기본 시간대
SELECT COALESCE(r.rolname, '(DB 전체)') AS role_name, s.setconfig
FROM pg_db_role_setting s
LEFT JOIN pg_roles r ON r.oid = s.setrole
WHERE s.setdatabase = (SELECT oid FROM pg_database WHERE datname = 'project202701');
```

기대 결과:
- 두 계정 모두 `rolsuper`, `rolcreatedb`, `rolcreaterole`이 `f`이고 `rolcanlogin`이 `t`다.
- `project202701`의 소유자는 `p27_migration`, 인코딩 `UTF8`, 접근 권한에 `p27_web=c`가 있다.
- `app` 스키마의 소유자는 `p27_migration`이고 `p27_web`에 `U`(USAGE) 권한이 있다.
- 두 계정의 `search_path=app`과 DB 전체 `TimeZone=UTC`가 보인다.

## 5. migration 실행 (db-migration)

`db-migration/config/application.properties`(3.1절)를 둔 뒤 모듈 폴더에서 실행한다.

```powershell
cd <저장소 루트>\db-migration
java -jar target\project202701-db-migration-0.0.1-SNAPSHOT.jar
```

- Eclipse: Run Configurations > `MigrationApplication`를 그대로 실행한다(작업 디렉터리 기본값 = 모듈 폴더).
- 파일 대신 환경변수(3.2절)로 실행할 때는 같은 창에서 `$env:MIGRATION_DB_URL`, `$env:MIGRATION_DB_USERNAME`, `$env:MIGRATION_DB_PASSWORD = Read-Host 'p27_migration 비밀번호'`를 먼저 지정한다(`Read-Host`는 명령 이력에 남지 않는다).
- 기대 결과: `V001`(공통 테이블), `V002`(웹 권한), `V003`(업로드 기록, DEV-01-01), `V004`(매핑·수신 행, DEV-01-02), `V005`(공지·추출 후보, DEV-02-01)가 순서대로 적용되고 정상 종료. 다시 실행하면 추가 적용 없이 정상 종료.
- 실행 전 빌드 출력 확인: `db-migration/target/classes/db/migration`의 파일이 원본(V001~V005)과 같아야 한다. 2026-12-03 이전 빌드 출력에는 `uuidv7()`을 쓰는 V001~V004만 있어 PostgreSQL 13에서 `function uuidv7() does not exist`로 실패한다. 다시 빌드(Eclipse Project > Clean 또는 개발자 Maven 빌드) 후 실행한다.
- 확인: `SELECT installed_rank, version, description, success FROM app.flyway_schema_history ORDER BY installed_rank;`
- 이전 계획 migration(`db/migration-legacy`, V001~V011)은 Flyway 위치에 없어 적용되지 않는다.
- Eclipse에서 실행할 때는 Project > Clean 후 `db-migration/target/classes/db/migration`에 V001~V005만 있는지 확인한다. 이전 빌드 출력이 남아 있으면 이전 계획 파일이 함께 적용된다.
- 이전 계획 DB가 정리되지 않은 채 실행하면 Flyway 검증(`validate-on-migrate`)이 V001 checksum 불일치로 중단한다. 이 경우 4.1-3을 먼저 수행한다.
- 현행 migration은 V001~V014이다. 위 V005까지 적용된 뒤 `V006`~`V010`(표준 제품·편집·승인·정정·양식 이름·등록 요청 정보, DEV-02), `V011`~`V013`(조직·시스템, 자산·설치 제품, 공통코드 관리, DEV-03), `V014`(업로드 실패 기록, DEV-01 보완)가 이어서 적용된다. 빌드 출력 확인도 V001~V014 기준으로 한다.
- `app` 스키마가 없으면 실패한다(`spring.flyway.create-schemas=false`). 4절을 먼저 수행한다.
- Eclipse Run Configuration을 "Shared file"로 저장하지 않는다(환경변수를 넣었으면 비밀번호가 저장소에 들어감).

## 6. 기본 관리자 계정 (migration 적용 후 1회, D-021)

| 로그인 ID | 표시 이름 | 역할 |
|---|---|---|
| `system` | system | ADMIN |
| `admin` | admin | ADMIN |

1. 5절 migration이 끝난 뒤(현행 V001~V014 모두 적용. 스크립트는 V001의 테이블만 쓰므로 V003 이후 migration과 순서 관계 없음), pgAdmin 등에서 `project202701` DB에 관리자 계정 또는 `p27_migration`으로 접속한다.
2. `Doc/DB/sql/01_admin_user.sql`의 비밀번호 자리에 각 계정의 비밀번호를 적고 실행한다(각 72바이트 이하).
3. 파일 끝 확인 조회에서 2건, `enabled = true`, `role_code = ADMIN`, `hash_prefix = $2a$12$`인지 확인한다.

- 비밀번호는 DB 안에서 BCrypt cost 12로 해시해 저장한다(D-020). pgcrypto는 같은 트랜잭션에서 설치·제거되어 DB에 남지 않는다.
- pgcrypto가 이미 설치되어 있거나 같은 로그인 ID가 있으면 오류가 나고 전체가 취소된다.
- 계정마다 감사 로그 2건(`USER_CREATE`, `USER_ROLE_GRANT`, 행위자 `SYSTEM`)이 같은 트랜잭션으로 남는다.
- 비밀번호를 적은 상태로 파일을 저장·커밋하지 않는다. pgAdmin으로 실행했으면 Query History의 실행 기록을 지운다.

## 7. 웹 실행

`web/config/application.properties`(3.1절)를 둔 뒤 모듈 폴더에서 실행한다.

```powershell
cd <저장소 루트>\web
java -jar target\project202701-web-0.0.1-SNAPSHOT.war
```

- 브라우저에서 `http://localhost:8808/`을 연다.
- Eclipse: Run Configurations > `WebApplication`를 그대로 실행한다(작업 디렉터리 기본값 = 모듈 폴더).
- 파일 대신 환경변수(3.2절)로 실행할 때는 `$env:WEB_DB_URL`, `$env:WEB_DB_USERNAME`, `$env:WEB_DB_PASSWORD = Read-Host 'p27_web 비밀번호'`를 먼저 지정한다.
- 이전 계획의 자산 화면(`legacy-assets` 프로필)은 이 DB에 해당 테이블이 없어 쓸 수 없다(D-038).

## 8. 정리 절차 (개발자 수행, 승인 후)

DB를 다시 구성하거나 폐기할 때, 또는 이전 계획 DB를 지우고 새로 구성할 때만 사용한다. 데이터가 모두 삭제되며 되돌릴 수 없다. 운영 DB에서는 실행하지 않는다(CLAUDE.md §8.2).

```sql
-- postgres DB에 관리자로 접속하여 실행
DROP DATABASE IF EXISTS project202701;
DROP ROLE IF EXISTS p27_web;
DROP ROLE IF EXISTS p27_migration;
-- 이전 계획 구성에만 있던 수집기 계정
DROP ROLE IF EXISTS p27_collector;
```

- 다른 DB에 같은 계정이 소유하거나 권한을 받은 객체가 있으면 `DROP ROLE`이 실패한다. 이 경우 해당 객체를 먼저 확인한다.
- 이전 계획 DB의 데이터가 필요하면 지우기 전에 `pg_dump`로 백업한다.

## 9. 문제 해결

| 증상 | 확인할 것 |
|---|---|
| `role "p27_..." already exists`, `database "project202701" already exists` (00_bootstrap) | 이전 구성이나 이전 실행이 남아 있다. 필요한 백업 후 8절 정리, 다시 실행 |
| `Validate failed: Migration checksum mismatch for migration version 1` (db-migration) | 이전 계획 DB 또는 2026-12-03 이전 migration으로 만든 DB에 실행했다. 1.2절(8절 정리 후 새로 구성) |
| `schema "app" does not exist` (db-migration) | 4절 초기 구성 수행 여부(Flyway는 스키마를 만들지 않음) |
| `permission denied for database project202701` | 접속 계정이 `p27_web`/`p27_migration`인지 |
| `permission denied for table ...` / `... for column ...` (web) | V002 적용 여부(`flyway_schema_history`에 2). 적용 후라면 허용되지 않은 작업이다(데이터 사전 4절). 직접 GRANT하지 말고 새 migration으로 바꾼다 |
| `Could not resolve placeholder 'WEB_DB_URL'`(또는 `MIGRATION_DB_URL`) | `config/application.properties`를 못 읽었다. 파일이 실행 모듈 폴더의 `config/` 아래에 있는지, 실행 디렉터리(Eclipse Working directory, `java -jar` 위치)가 모듈 폴더인지, 키가 `spring.datasource.url`인지(3.1절) |
| 파일을 고쳤는데 예전 값으로 접속 | 환경변수 `SPRING_DATASOURCE_*`가 남아 있으면 파일보다 앞선다(3.1절) |
| `Connection refused`, 시간 초과 | 로컬 PostgreSQL 서비스 실행 여부(`Get-Service postgresql*`), URL의 포트가 그 서버 포트인지(1.1절) |
| `function uuidv7() does not exist` (db-migration) | 2026-12-03 이전 migration 파일로 실행했다. 최신 소스로 다시 빌드한다(D-054) |
| `no pg_hba.conf entry for host ...` | 서버 `pg_hba.conf`에 접속 PC 주소 대역과 `scram-sha-256` 항목. 수정 후 설정 재적재 |
| `password authentication failed` | 계정 이름, `\password`로 입력한 비밀번호, 환경변수 값. PostgreSQL 13에서 `password_encryption` 지정 없이 만든 계정은 md5로 저장되어 `scram-sha-256` 인증에 실패한다. 관리자로 `SET password_encryption = 'scram-sha-256';` 후 `\password <계정>`으로 다시 설정(D-054) |
| psql 한글 메시지가 깨짐 | 콘솔 출력만 깨지는 경우 `chcp 65001` 후 실행 |

## 10. 보안 주의

- 비밀번호와 접속 정보를 저장소 안 `application.properties`(`src/main/resources`), 스크립트, 문서, Git, 로그에 넣지 않는다. 개발 PC의 `config/application.properties`(Git 제외)만 예외다(D-055).
- 공지 원본·운영 정보는 DB와 업로드 저장소에만 두고 Git·외부 AI 도구로 보내지 않는다(D-035-1, CLAUDE.md §4-7).
- 런타임 계정에 DDL 권한, `SUPERUSER`, `BYPASSRLS`를 주지 않는다.

## 11. 파일

| 파일 | 내용 |
|---|---|
| `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md` | 이 문서 |
| `Doc/DB/Project202701_sub01_DB_데이터사전.md` | 테이블·컬럼·권한 |
| `Doc/DB/sql/00_bootstrap.sql` | 계정(`p27_migration`, `p27_web`)·DB·스키마 초기 구성 (psql 전용) |
| `Doc/DB/sql/01_admin_user.sql` | 기본 관리자 계정 2개 생성, migration 적용 후 1회. 비밀번호는 실행 전에 직접 기입 |
| `Doc/DB/sql/V001__*.sql` ~ `V005__*.sql` | migration 문서용 사본(원본 + 머리말 4줄). **직접 실행 금지** |
| `db-migration/src/main/resources/db/migration/` | Flyway migration. 현재 V001~V005 |
| `db-migration/src/main/resources/db/migration-legacy/` | 이전 계획 migration V001~V011 보관(적용하지 않음) |
| `Doc/DB/sql/V006__*.sql` ~ `V014__*.sql`, `db/migration`의 V006~V014 | V006~V010은 DEV-02(D-060·D-062), V011~V013은 DEV-03(D-063·D-064), V014는 DEV-01 보완(업로드 실패 기록, D-065). 사본은 원본과 같다. **직접 실행 금지** |
| `Doc/CheckList/Project202701_sub01_DEV-00_개발자검증목록.md` | DEV-00 개발자 검증 목록 |

## 12. 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-12-02 | 최초 작성 (sub01 DEV-00, D-035·D-036. 별도 DB project202702) |
| 2026-12-02 | 계정을 새로 만드는 방식으로 변경(D-037) |
| 2026-12-03 | 공용 개발 DB 대신 개발자별 로컬 PostgreSQL 18 사용(D-053). 1.1절 추가, 접속 주소를 `localhost:<포트>`로 변경, db-dev용 `P27_DB_DEV_URL` 추가 |
| 2026-12-03 | PostgreSQL 13 이상 호환으로 변경(D-054): 기본 키 함수 `gen_uuid_v7()`, 1.1절 PG 18 설치 안내 삭제, 1.2절 재구성 절차 추가 |
| 2026-12-03 | 11절 파일 목록을 V001~V009로 갱신(DEV-02 migration V006~V009 추가, D-060) |
| 2026-12-03 | 5절 기대 결과·Eclipse 확인 파일을 V001~V009로 갱신 |
| 2026-12-03 | 6절·`01_admin_user.sql` 실행 시점 문구를 "migration 적용 후(최신까지)"로 명확히 함 |
| 2026-12-03 | V010(등록 요청 표준 제품 정보, D-062) 추가에 맞춰 5절 기대 결과·Eclipse 확인 파일, 6절 실행 시점, 11절 파일 목록을 V001~V010으로 갱신 |
| 2026-12-04 | V011~V013(DEV-03 조직·시스템, 자산·설치 제품, 공통코드 관리, D-063·D-064) 추가에 맞춰 5절 기대 결과·Eclipse 확인 파일, 6절 실행 시점, 11절 파일 목록을 V001~V013으로 갱신 |
| 2026-12-04 | V014(업로드 실패 기록, D-065) 추가에 맞춰 5절 기대 결과, 6절 실행 시점, 11절 파일 목록을 V001~V014로 갱신 |
| 2026-12-02 | 사용자 지시로 이전 계획 DB 없이 새로 구성하는 기준으로 변경(D-038): DB `project202701`, 계정 `p27_migration`·`p27_web`, migration은 기본 위치 `db/migration`. 프로필 `vuln`과 대상 DB 확인 장치 제거 |
| 2026-12-02 | 개발자 검증 통과(VERIFIED) |
| 2026-12-02 | V003 업로드 기록(`upload_batch`) 추가(sub01 DEV-01-01). 공지 업로드 전 시스템 설정에서 파일 저장 위치 지정 필요 |
| 2026-12-02 | V004 공지 매핑·수신 행(`import_mapping`, `advisory_receipt`, `upload_batch` 매핑 컬럼) 추가(sub01 DEV-01-02) |
| 2026-12-03 | db-dev MCP 삭제(D-056): 3.3절과 `P27_DB_DEV_URL` 안내 삭제 |
| 2026-12-03 | 접속 설정을 개발 PC는 모듈별 `config/application.properties`(Git 제외), 서버는 환경변수로 변경(D-055). 3·5·7·9·10절 |
| 2026-12-03 | 5절 기대 결과·11절 파일 목록에 V005 반영, 이전 빌드 출력(`uuidv7()`) 확인 안내 추가. `sql/V005` 사본에 문서용 머리말 추가 |
