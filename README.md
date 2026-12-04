# Project202701

에이전트리스 OS·소프트웨어 인벤토리 및 취약점 영향 조사 시스템 (프로토타입, 운영 승인 전).

등록된 서버에서 별도 수집기가 SSH 및 WinRM으로 OS·소프트웨어 정보를 읽기 전용으로 수집한다. 관리자는 웹에서 자동 관측값과 관리값을 기준으로 영향 후보를 검색하고, 취약 여부와 조치 결과를 근거와 함께 기록한다.

- 현재 단계: DEV-00 (프로젝트 골격) 완료. 업무 기능은 DEV-01 이후 구현한다.
- DEV-00: DONE (2026-11-27 개발자 확인). Java 25·Maven 3.9.16·PostgreSQL 18, Enforcer, 전체 빌드, WAR/JSP 기동, DB 초기 구성, db-migration 실행, dependency tree 대조. SBOM·취약점 점검은 DEV-00 범위 제외. 상세는 `Doc/docs/dependency-lock.md` 4·5절

## 구조

```text
project202701/                  루트 집계/부모 POM (com.security:project202701, packaging=pom)
  common/                       공용 enum, DTO, 버전 비교기, 검증 정책 (jar)
  persistence/                  MyBatis Mapper, SQL, DB 계약 (jar)
  db-migration/                 Flyway DDL 전용 실행 단위 (jar, Boot 실행)
    src/main/resources/db/migration/
  web/                          관리·조회·작업 등록 웹 (war, Boot 실행)
    src/main/webapp/WEB-INF/jsp/
  collector/                    원격 수집기 (jar, Boot 실행, 웹 의존성 없음)
  Doc/                          기획·설계 문서, Claude 결정 기록
```

| 모듈 | 의존 | 비고 |
|---|---|---|
| common | 없음 | 비밀·SSH/WinRM 코드 금지 |
| persistence | common, MyBatis, PostgreSQL JDBC | `#{...}` 바인딩만 사용 |
| db-migration | Flyway, PostgreSQL JDBC | migration 계정으로 실행 후 종료 |
| web | common, persistence, Spring MVC, JSP/JSTL | Flyway·원격 접속 라이브러리 없음 |
| collector | common, persistence | MINA SSHD/WinRM은 DEV-04/05 승인 후 추가 |

### 불변 경계

- 웹과 수집기는 직접 통신하지 않는다. DB 작업 테이블로만 연계한다.
- 원격 대상에 접속하는 것은 수집기뿐이다. SSH 개인키·WinRM 비밀은 수집기 로컬에만 둔다.
- 스키마 변경은 `db-migration`만 수행한다. web/collector는 자동 migration을 하지 않는다.
- 실제 원격 연결은 기본 OFF이며, 모의 데이터와 실제 데이터를 분리한다.

자세한 원칙은 `CLAUDE.md`, `AGENTS.md` 및 기획안 v0.3 §4를 따른다.

## 요구 환경

| 항목 | 기준 |
|---|---|
| JDK | Java 25 (Enforcer `[25,26)`) |
| Maven | Maven Wrapper, Maven 3.9.16 (Enforcer `[3.9,)`) |
| DB | PostgreSQL 13 이상 호환(D-054). 18 전용 기능은 쓰지 않는다 |
| IDE | Eclipse IDE for Enterprise Java (m2e 내장 Maven 3.9.16) |

의존성 버전과 라이선스는 [`Doc/docs/dependency-lock.md`](Doc/docs/dependency-lock.md)에 기록한다.

## 환경 설정

접속 정보와 비밀은 Git에 커밋하지 않는다. 실행 단위별로 계정을 분리한다(결정 기록 D-008). 개발 PC는 실행 모듈 폴더의 `config/application.properties`(Git 제외)에, 서버는 환경변수에 둔다(D-055). 파일이 있으면 파일 값을 쓰고 없으면 환경변수를 읽는다.

| 실행 단위 | 개발 PC 설정 파일 (`spring.datasource.*`) | 서버 환경변수 | DB 계정 | 용도 |
|---|---|---|---|---|
| db-migration | `db-migration/config/application.properties` | `MIGRATION_DB_URL`, `MIGRATION_DB_USERNAME`, `MIGRATION_DB_PASSWORD` | `p27_migration` | DDL 전용 |
| web | `web/config/application.properties` | `WEB_DB_URL`, `WEB_DB_USERNAME`, `WEB_DB_PASSWORD` | `p27_web` | 웹 런타임 최소 권한 |
| collector (보류 계획) | - | `COLLECTOR_DB_URL`, `COLLECTOR_DB_USERNAME`, `COLLECTOR_DB_PASSWORD` | `p27_collector` | 작업 claim·결과 저장 최소 권한 |

```properties
# web/config/application.properties 예 (db-migration은 계정만 p27_migration)
spring.datasource.url=jdbc:postgresql://localhost:5432/project202701
spring.datasource.username=p27_web
spring.datasource.password=<비밀번호>
```

- DB `project202701`, 업무 스키마 `app`. 데이터베이스·계정·스키마는 개발자가 `Doc/DB/sql/00_bootstrap.sql`로 1회 구성한다.
- 구성 절차, 확인 SQL, 실행 단위별 접속 방법과 문제 해결: [`Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`](Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md)
- 설정 파일과 환경변수가 모두 없으면 해당 실행 단위는 기동에 실패한다(기본값 없음).
- 설정 파일은 실행 디렉터리가 모듈 폴더일 때 읽힌다. Eclipse Run Configuration은 기본값 그대로 두고, `java -jar`는 모듈 폴더에서 실행한다.
- web 기본 포트: 8808
- web 화면 헤더 표시(선택): `WEB_DISPLAY_ENVIRONMENT`(DEV·TEST·PROD, 기본 DEV), `WEB_DATA_MODE`(MOCK·REAL). 데이터 모드는 연결한 DB의 데이터 종류에 맞게 지정하며, 지정하지 않으면 "모드 미설정"으로 표시된다.
- 세션 유휴 만료, 쿠키 Secure, 로그인 실패 잠금, 로그인 요청 제한은 `app_settings` 값으로 동작하며 값이 없으면 개발 기본값을 쓴다(D-022). 시스템 설정 화면(UI-20)에서 바꾼다.

## 빌드 및 실행 (개발자 수행)

아래 명령은 개발자 참고용이다. AI 도구는 지침(`CLAUDE.md` §0, §10)에 따라 빌드·기동·migration을 자동 실행하지 않는다.

```bash
# 도구 확인
java -version
./mvnw -v                     # Windows: mvnw.cmd -v

# 빌드 및 의존성 확인
./mvnw validate
./mvnw help:effective-pom
./mvnw dependency:tree
./mvnw package                # 테스트 포함

# 0) DB 초기 구성 1회 (Doc/DB 명세 4절, 관리자 계정)
psql -h <host> -p 5432 -U postgres -d postgres -f Doc/DB/sql/00_bootstrap.sql

# 1) DB migration (빈 DB에 순차 적용 후 종료, db-migration/config/application.properties 또는 MIGRATION_DB_* 필요)
cd db-migration && java -jar target/project202701-db-migration-0.0.1-SNAPSHOT.jar && cd ..

# 2) 기본 관리자 계정 1회 (Doc/DB 명세 4.4절)
#    Doc/DB/sql/01_admin_user.sql에 비밀번호를 적고 pgAdmin 등에서 실행(system, admin 두 계정, ADMIN)
#    비밀번호를 적은 파일은 저장·커밋하지 않는다

# 3) 웹 기동 후 http://localhost:8808/login 에서 로그인
#    web/config/application.properties 또는 WEB_DB_* 필요
cd web && java -jar target/project202701-web-0.0.1-SNAPSHOT.war

# 4) 수집기 (DEV-03 이전에는 실행 골격만 존재)
java -jar collector/target/project202701-collector-0.0.1-SNAPSHOT.jar
```

- JSP는 war 패키징에서만 동작한다. executable jar로 바꾸지 않는다.
- IDE에서 `WebApplication`을 실행할 때 작업 디렉터리는 `web` 모듈이어야 `src/main/webapp`의 JSP를 찾는다.

### Eclipse에서 빌드 없이 웹 실행 (개발 PC, D-057)

Maven `package` 없이 내장 Tomcat으로 바로 띄운다. Eclipse가 저장할 때마다 컴파일하고 DevTools가 다시 시작한다.

1. Run(또는 Debug) 메뉴에서 **`project202701-web (dev)`**를 고른다. 공유 실행 설정 `web/project202701-web (dev).launch`이며 작업 디렉터리(`web`)와 m2e 클래스패스가 지정되어 있다. 메뉴에 없으면 이 파일을 우클릭해 Run As로 실행한다. Eclipse 프로젝트 이름이 `project202701-web`이 아니면 Run Configuration의 Project 칸을 고친다.
2. `http://localhost:8808/login`에 접속한다. DB 설정은 `web/config/application.properties`를 그대로 읽는다.

| 수정한 파일 | 반영 |
|---|---|
| JSP, JS, CSS | 저장 후 브라우저 새로고침 (재시작 없음) |
| Java, Mapper XML, `application.properties` | 저장하면 DevTools가 자동으로 다시 시작(수 초). 로그인 세션은 유지된다 |
| POM | m2e 프로젝트 갱신(Alt+F5) 후 실행을 다시 시작 |

- DevTools는 `optional` 의존성이라 WAR에 들어가지 않고, `java -jar` 실행에서는 꺼진다.
- 처음 한 번은 Eclipse가 `spring-boot-devtools`를 내려받아야 한다(Maven 프로젝트 갱신).
- 재시작 중 오류가 나거나 클래스 로딩 오류(`ClassCastException` 등)가 나면 실행을 멈추고 다시 시작한다.
- 적용된 Flyway migration 파일은 수정·삭제하지 않는다. `clean`은 비활성화되어 있다.

### 로그인 화면 건너뛰기 (개발 PC 전용, D-058)

빠른 화면 확인용으로 지정한 계정에 자동 로그인한다.

1. `web/config/application.properties`(Git 제외)에 한 줄을 추가한다. 값은 DB에 있는 활성 계정의 로그인 ID다.
   ```properties
   app.dev.auto-login.login-id=<로그인 ID>
   ```
2. Run 메뉴에서 **`project202701-web (dev, auto-login)`**을 실행한다(`dev` 프로필을 켠 실행 설정).
3. `http://localhost:8808/`에 접속하면 로그인 화면 없이 첫 화면이 열린다. `/login`도 첫 화면으로 이동한다.

- 세 조건(`dev` 프로필, 위 설정값, 실행 환경 `DEV`)이 모두 있어야 켜진다. 기존 `project202701-web (dev)` 실행은 로그인 화면을 그대로 보여 준다.
- 이 PC에서 접속한 요청만 자동 로그인한다. 권한은 그 계정의 역할 그대로이고, 로그인 성공 감사 기록이 남는다.
- 로그아웃하면 `/login?logout` 화면이 보이고, 첫 화면 주소로 다시 가면 자동 로그인된다.
- 실행 환경을 `TEST`·`PROD`로 둔 채 이 기능을 켜면 기동이 멈춘다. 서버에는 `dev` 프로필과 이 설정을 쓰지 않는다.

## Eclipse 가져오기

1. File > Import > Maven > Existing Maven Projects에서 저장소 루트를 선택하고 루트와 하위 모듈 5개를 모두 가져온다.
2. 전체 선택 후 Maven > Update Project (Alt+F5).
3. `web` 모듈은 Dynamic Web 프로젝트로 구성된다. 루트는 pom 프로젝트다.

## 문서

| 문서 | 경로 |
|---|---|
| AI 공통 지침 | `AGENTS.md`, `CLAUDE.md` |
| 기획안 v0.3 | `Doc/기획/Project202701_기획안_v0.3_프로토타입_개발기준.md` |
| 통합 화면설계·AI 개발지시서 v1.1 | `Doc/설계/Project202701_통합화면설계_및_AI개발지시서_v1.1.md` |
| 화면설계·AI 개발작업지시서 v1.3 (WP 분해) | `Doc/설계/Project202701_화면설계_및_AI개발작업지시서_통합_v1.3.pptx` |
| 최종 화면설계서 v1.1 | `Doc/설계/Project202701_최종화면설계서_v1.1.pptx` |
| DB 환경 및 계정 명세 | `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md` |
| Claude 결정 기록 | `Doc/docs/decisions-claude.md` |
| 의존성 기록 | `Doc/docs/dependency-lock.md` |

## 개발 단계

DEV-00 골격 → DEV-01 DB·권한·감사 → DEV-02 공통 UI·인증·자산/제품·엑셀 → DEV-03 DB 큐·모의 수집 → DEV-04 Linux 수집 → DEV-05 Unix·Windows 수집 → DEV-06 정합성 → DEV-07 검색·이슈·판단 → DEV-08 규칙·운영 → DEV-09 통합 수용.

상태는 `IMPLEMENTED`(AI 구현·소스 검토) / `VERIFIED`(개발자 기술 검증) / `DONE`(개발자 인수)로 구분한다.
