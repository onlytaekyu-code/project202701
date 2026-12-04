# Claude 결정 기록

`CLAUDE.md`의 "결정 기록 파일" 규칙에 따라 Claude가 작성한다. `docs/decisions.md`(AGENTS.md 기준, 다른 개발자용)와는 별개다.

- 기획안 v0.3: `Doc/기획/Project202701_기획안_v0.3_프로토타입_개발기준.md`
- 설계서 v1.1: `Doc/설계/Project202701_통합화면설계_및_AI개발지시서_v1.1.md`
- 2026-12-02부터 현행 기준은 sub01(`Doc/설계/sub01/침해예방_취약점_관리_화면설계서_작업지시서_통합_v1.0.md`)이다(D-033, D-034). D-001~D-032는 이전 계획(v1.4/v0.4) 기준 기록이며 sub01에 이어 쓰는 범위는 D-034의 표를 따른다. 이 파일의 2026-12-02 이전 사본은 `Doc/261202/docs/decisions-claude_20261202.md`.
- 2026-12-02 개발자가 이전 계획 산출물(검증 목록, DB 명세·데이터 사전·ERD·SQL 사본, 결정 기록 사본)을 `Doc/261202/`로 옮겼다. D-035 이전 기록에 나오는 `Doc/DB/...`, `Doc/CheckList/...` 경로는 `Doc/261202/DB/...`, `Doc/261202/CheckList/...`로 읽는다. 지금의 `Doc/DB`, `Doc/CheckList`는 sub01 문서용이다.

---

## D-001 Spring Boot 버전

- 날짜: 2026-11-26
- 상태: 결정
- 충돌 내용: 기획안 v0.3 §3과 설계서 v1.1 §6은 Spring Boot 4.0.x를 기준으로 한다. 기존 `pom.xml`은 4.2.0이었다.
- 대안:
  1. 4.2.0 유지 (문서 기준과 다름, MyBatis Starter 4.0.x 호환 미확인)
  2. 4.0.x 최신 패치로 변경
- 결정: 4.0.10으로 변경 (2026-11-26 기준 4.0.x 최신 GA)
- 영향 범위: `pom.xml` parent. BOM 관리 버전이 Spring Framework 7.0.11, Tomcat 11.0.27, Flyway 11.14.1, PostgreSQL JDBC 42.7.14로 정해진다.
- 결정자: 박소명

## D-002 DB 접근 방식

- 날짜: 2026-11-26
- 상태: 결정
- 충돌 내용: 기획안 v0.3 §3은 MyBatis Starter 4.0.x를 기준으로 한다. 이전 `CLAUDE.md`에는 JdbcTemplate 사용 규칙이 있었으나 커밋 0984167에서 삭제되었다.
- 대안:
  1. `spring-boot-starter-jdbc`(JdbcTemplate) 유지
  2. 문서 기준 MyBatis 사용
- 결정: MyBatis 사용. `mybatis-spring-boot-starter` 4.0.1 추가(Spring Boot 4.0.1 기준 빌드), `spring-boot-starter-jdbc` 직접 의존성 삭제(MyBatis starter에 포함).
- 영향 범위: `pom.xml`. 기존 `testController`(DB 접속 테스트용)가 JdbcTemplate을 사용하며, MyBatis starter에 포함된 `spring-boot-starter-jdbc`로 계속 동작한다. HikariCP는 그대로 사용된다.
- 결정자: 박소명

## D-003 웹 starter 교체

- 날짜: 2026-11-26
- 상태: 결정
- 충돌 내용: 문서 충돌은 아니다. Spring Boot 4.0에서 `spring-boot-starter-web`은 `spring-boot-starter-webmvc`로 대체되어 deprecated 처리되었다.
- 대안:
  1. `spring-boot-starter-web` 유지 (deprecated)
  2. `spring-boot-starter-webmvc`로 교체
- 결정: `spring-boot-starter-webmvc`로 교체
- 영향 범위: `pom.xml`. 포함 기능(Spring MVC, 내장 Tomcat, Jackson)은 동일하다.
- 결정자: 박소명 (pom 문서 기준 정리 지시에 따름)

## D-004 DEV-00 필수 라이브러리 추가 범위

- 날짜: 2026-11-26
- 상태: 결정
- 충돌 내용: `CLAUDE.md` 규칙 1, 2는 pom에 없는 라이브러리 사용 전 확인을 요구한다. 설계서 v1.1 §6의 DEV-00 완료 게이트는 JSP WAR 기동과 PostgreSQL Flyway migration을 요구한다.
- 대안:
  1. 기획안 v0.3 §3의 전체 스택을 한 번에 추가
  2. DEV-00에 꼭 필요한 것만 추가
- 결정: 2안. 추가한 항목은 다음과 같다.
  - `tomcat-embed-jasper`, `jakarta.servlet.jsp.jstl-api`, `org.glassfish.web:jakarta.servlet.jsp.jstl` (JSP/JSTL)
  - `spring-boot-starter-flyway`, `flyway-database-postgresql` (Flyway)
  - `maven-enforcer-plugin` (Java 25, Maven 3.9 이상, 동적 버전 금지)
- 보류한 항목: Spring Security(DEV-02, 추가 시 모든 화면에 인증 적용), Apache POI(DEV-02), Jakarta Validation(DEV-02), Apache MINA SSHD(DEV-04), MetricsHub WinRM Java(DEV-05)
- 영향 범위: `pom.xml`. `mvn -DskipTests package` 통과 확인(JDK 25.0.4, Maven 3.10.1). 테스트는 DB 접속이 필요해 미실행.
- 결정자: 박소명

## D-005 Flyway 실행 위치

- 날짜: 2026-11-26 (결정 2026-11-27)
- 상태: 결정
- 관련: DEV-00 WP-00-01/02, 기획안 v0.3 §3·§7·§12.2, T-32
- 충돌 내용: 기획안 v0.3 §12.2는 독립 실행 단위(`db-migration`)가 migration을 적용하고 web/collector의 자동 migration을 금지한다. 기존 단일 모듈에서는 Flyway starter가 web 기동 시 자동 실행되었다.
- 대안:
  1. 멀티모듈 전환 시 `db-migration` 모듈로 분리
  2. 단일 모듈 유지 시 web에서 `spring.flyway.enabled=false`로 두고 별도 실행 방법 마련
- 결정: 1안. Flyway 의존성(`spring-boot-starter-flyway`, `flyway-database-postgresql`)은 `db-migration` 모듈에만 둔다. web/collector/persistence에는 Flyway 의존성을 두지 않아 자동 migration이 발생하지 않는다. `db-migration`은 웹 서버 없는 Boot 애플리케이션으로 migration 적용 후 종료하며 `clean-disabled=true`, `validate-on-migrate=true`를 명시한다.
- 영향 범위: 루트/모듈 POM, `db-migration/src/main/resources/application.properties`, `db/migration` 경로
- 검증: 2026-11-27 개발자 보고로 확인. 빈 DB에서 `db-migration` 실행 성공(`app.flyway_schema_history` 생성), web 기동 성공. web·collector·persistence 의존성 트리에 Flyway 없음(`dependency-lock.md` 4·5절). migration 파일 순차 적용·재실행(T-32)은 DEV-01 이후
- 롤백: 이 커밋 이전 단일 모듈 POM으로 복원
- 결정자: 박소명

## D-006 모듈 구조

- 날짜: 2026-11-26 (결정 2026-11-27)
- 상태: 결정
- 관련: DEV-00 WP-00-01, 기획안 v0.3 §12.2, 설계서 v1.1 §6, FR-029, FR-036
- 충돌 내용: 기획안 v0.3 §12.2는 Maven 멀티모듈(common, persistence, db-migration, web, collector, integration-tests)을 요구한다. 기존은 단일 모듈 `demo`였다. 한 차례 다른 브랜치에서 전환 후 원복했으며, 원복 사유는 지침(AGENTS.md/CLAUDE.md)과 설계 문서(v1.3) 개정이다.
- 대안:
  1. DEV-00에서 멀티모듈로 전환
  2. 단일 모듈로 시작 후 수집기 개발 전에 분리
- 결정: 1안. 루트 `com.security:demo`는 `packaging=pom` 집계/부모 POM이며 Boot parent 4.0.10, `java.version=25`, Enforcer 규칙, MyBatis 버전 관리를 상속한다. 하위 모듈:
  - `project202701-common` (jar): 공용 enum/DTO. 외부 의존성 없음
  - `project202701-persistence` (jar): common, MyBatis starter, PostgreSQL(runtime)
  - `project202701-db-migration` (jar, Boot 실행): Flyway, PostgreSQL(runtime)
  - `project202701-web` (war, Boot 실행): common, persistence, webmvc, jasper, JSTL, starter-test(test). 기존 `DemoApplication`/`ServletInitializer`를 `com.security.web.WebApplication`/`WebServletInitializer`로 이동
  - `project202701-collector` (jar, Boot 실행): common, persistence. 웹 의존성 없음. SSH/WinRM 라이브러리는 DEV-04/05 승인 후
- 제외: `integration-tests` 모듈은 테스트 전용 모듈이므로 `CLAUDE.md` §0에 따라 AI가 생성하지 않는다. 개발자가 생성하거나 별도 지시 시 진행한다.
- 함께 처리: 사용자 지시에 따라 테스트 목적의 기존 소스 `testController`(구 테스트 DB `app.sample` 조회)와 `DemoApplicationTests`를 삭제했다. web의 DB 접속 설정(`web/src/main/resources/application.properties`)은 DB 교체 예정이라 내용 변경 없이 이동만 했다.
- 신규 의존성: 없음. 기존 POM 직접 의존성을 모듈별로 재배치만 했다. 버전·scope 변경 없음.
- 영향 범위: 전체 프로젝트 구조, Eclipse 프로젝트 구성(하위 모듈별 프로젝트), D-005
- 검증: 2026-11-27 개발자 보고로 확인. Eclipse m2e에서 루트 `clean package` 통과(WAR/JAR 생성), `help:effective-pom` 및 전 모듈 `dependency:tree` 확인(`dependency-lock.md` 5절)
- 롤백: 이 커밋 이전 단일 모듈 구조로 복원
- 결정자: 박소명

## D-009 루트 프로젝트 이름

- 날짜: 2026-11-27
- 상태: 결정
- 관련: DEV-00 WP-00-01, D-006
- 충돌 내용: 루트 Maven 좌표가 초기 생성 시의 `com.security:demo`였고, 저장소 폴더명·하위 모듈 이름(`project202701-*`)과 맞지 않았다. `CLAUDE.md`/`AGENTS.md` §3.1 스냅샷은 `com.security:demo:0.0.1-SNAPSHOT`으로 기록되어 있다.
- 결정: 루트 artifactId를 `project202701`로 변경(`com.security:project202701:0.0.1-SNAPSHOT`). 하위 모듈의 parent 참조를 같이 변경했다. web `spring.application.name`도 `project202701-web`으로 변경했다.
- 영향 범위: 루트 및 모든 모듈 POM, web `application.properties`(DB 설정 제외), Eclipse 루트 프로젝트 이름. `CLAUDE.md`/`AGENTS.md` §3.1 스냅샷과 달라지며, 지침상 실제 POM이 우선한다. 지침 문서 갱신 여부는 별도 확인.
- 검증: 2026-11-27 개발자 보고로 확인. 루트 `validate`/`clean package` 통과로 모듈 parent 해석 확인. `CLAUDE.md`/`AGENTS.md` §3.1 스냅샷은 `com.security:project202701`로 갱신됨
- 롤백: artifactId를 `demo`로 복원
- 결정자: 박소명

## D-007 Maven 버전

- 날짜: 2026-11-26 (결정 2026-11-27)
- 상태: 결정
- 관련: DEV-00 WP-00-01, 기획안 v0.3 §3
- 충돌 내용: 기획안 v0.3 §3은 Maven Wrapper 3.9.x를 기준으로 한다. 기존 `.mvn/wrapper/maven-wrapper.properties`는 Maven 3.10.1이었다.
- 대안:
  1. 3.10.1 유지
  2. 3.9.x 최신 패치로 변경
- 결정: 2안. Wrapper 배포판을 Maven 3.9.16으로 변경. 2026-11-27 기준 Maven Central `apache-maven` 메타데이터의 3.9 계열 최고 GA이며(`apache-maven-3.9.16-bin.zip` 존재 확인), Eclipse 2026-09 m2e 내장 런타임(`org.eclipse.m2e.maven.runtime_3.9.1601`)과 같은 계열이다. Enforcer `requireMavenVersion [3.9,)`는 변경하지 않았다.
- 영향 범위: `.mvn/wrapper/maven-wrapper.properties`. 로컬에 받아 둔 3.10.1 배포판은 더 이상 쓰이지 않는다.
- 제한: Wrapper `distributionSha256Sum` 검증값은 설정하지 않았다(필요 시 공식 checksum 확인 후 추가). 기존 TLS 오류(SEC_E_UNTRUSTED_ROOT)로 Wrapper 다운로드가 실패할 수 있다.
- 검증: 2026-11-27 개발자 보고로 확인. Maven 3.9.16, Java 25로 설계 기준과 일치
- 롤백: distributionUrl을 3.10.1로 복원
- 결정자: 박소명

## D-010 banDynamicVersions 내부 모듈 제외

- 날짜: 2026-11-27
- 상태: 결정
- 관련: DEV-00 WP-00-01, D-006, CLAUDE.md §3.3
- 충돌 내용: 멀티모듈 전환 후 web·collector·persistence가 내부 모듈(`project202701-common`, `project202701-persistence`)을 `${project.version}`(`0.0.1-SNAPSHOT`)으로 참조한다. `banDynamicVersions`는 기본값(`allowSnapshots=false`)에서 `-SNAPSHOT` 의존성을 금지하므로 빌드가 실패했다(개발자 보고). 단일 모듈일 때는 SNAPSHOT 의존성이 없어 통과했다.
- 대안:
  1. `ignores`로 내부 모듈 좌표만 제외
  2. `allowSnapshots=true`로 SNAPSHOT 전체 허용
  3. 규칙 제거
- 결정: 1안. 루트 `pom.xml`의 `banDynamicVersions`에 `<ignore>com.security:project202701-*</ignore>`를 추가했다. 외부 의존성의 SNAPSHOT·범위·`LATEST`·`RELEASE` 금지는 유지된다. 2·3안은 외부 SNAPSHOT까지 허용하므로 채택하지 않았다.
- 근거: Maven Enforcer 공식 문서(banDynamicVersions, 3.7.0 문서) `ignores` 형식 `groupId[:artifactId[:version...]]`, 와일드카드 지원. 현재 Boot 부모 관리 enforcer 버전은 3.6.3이며 해당 버전의 `ignores` 지원은 개발자 빌드로 확인한다.
- 영향 범위: 루트 `pom.xml`(전 모듈 상속), `Doc/docs/dependency-lock.md`
- 검증: 2026-11-27 개발자 보고로 확인. Eclipse m2e(Enforcer 3.6.3)에서 `validate`와 `clean package` 통과. `ignores`가 3.6.3에서 동작함을 확인
- 롤백: `banDynamicVersions`의 `ignores` 제거
- 결정자: 박소명

## D-008 DB 계정 분리 및 접속 설정

- 날짜: 2026-11-27 (결정 2026-11-27)
- 상태: 결정. 일부 대체: 접속 정보 "환경변수 전용"은 D-055(개발 PC는 모듈별 `config/application.properties` 허용)
- 관련: DEV-00 WP-00-02, 기획안 v0.3 §7(데이터 원칙, DB 역할)·§12.2, CLAUDE.md §4·§8.2, T-28, T-32
- 충돌 내용: 기획안은 migration(DDL) 계정과 web/collector 런타임 계정을 분리하도록 요구한다. web `application.properties`에는 구 테스트 DB(192.168.56.101, `testuser`) 주소와 기본 비밀번호가 남아 있었고, 주석("환경변수 권장")과 실제 설정(기본 비밀번호 사용)이 맞지 않았다.
- 대안:
  1. web도 환경변수 전용(`WEB_DB_*`)으로 전환, 비밀 없는 설정만 커밋
  2. Git 제외 로컬 프로필 파일 사용
- 결정: 1안. 새 개발 DB `192.168.56.1:5432`를 기준으로 다음과 같이 정한다.
  - 데이터베이스 `project202701`(UTF-8, 소유자 `p27_migration`, DB 기본 timezone UTC), 업무 스키마 `app`(소유자 `p27_migration`). `public` 스키마는 PUBLIC 권한 회수.
  - 계정: `p27_migration`(DDL 전용, db-migration만 사용), `p27_web`(웹 런타임), `p27_collector`(수집기 런타임). 런타임 계정은 현 단계에서 CONNECT와 `app` USAGE만 가진다. 테이블·컬럼·함수 권한은 DEV-01 migration에서 최소 권한으로 부여한다(관측 원본·작업 완료 상태에 대한 web UPDATE/DELETE 금지, T-28).
  - 세 계정 모두 `project202701`에서 `search_path=app`.
  - 접속 정보: web `WEB_DB_URL/USERNAME/PASSWORD`, collector `COLLECTOR_DB_*`, db-migration `MIGRATION_DB_*`. 모두 환경변수 전용이며 기본값이 없어 미설정 시 기동 실패한다.
  - db-migration은 `spring.flyway.schemas=app`, `spring.flyway.create-schemas=false`로 이력 테이블을 `app`에 두고, 스키마는 초기 구성 스크립트로만 만든다(누락 시 migration 실패).
- 초기 구성: DB·계정·스키마 생성은 개발자가 관리자 계정으로 1회 수행한다. 스크립트와 명세: `Doc/DB/sql/00_bootstrap.sql`, `Doc/DB/Project202701_DB_환경_및_계정_명세.md`. 비밀번호는 스크립트에 쓰지 않고 psql `\password`로 입력한다.
- 제한: 구 테스트 DB 비밀번호가 이전 커밋(`6e99a67`, `5e441d4` 등)의 `application.properties`에 남아 있다. 이력 재작성은 하지 않았다. 해당 계정이 다른 곳에서 쓰이면 비밀번호를 바꾸거나 폐기한다.
- 영향 범위: web/db-migration `application.properties`, README 환경 설정, `Doc/DB/`. DEV-01 DB 역할·권한 migration의 전제.
- 검증: 2026-11-27 개발자 보고로 확인. 초기 구성 스크립트 실행, `p27_migration`으로 db-migration 실행(`app.flyway_schema_history` 생성), `WEB_DB_*` 설정 후 web 기동·JSP 렌더링 성공. 런타임 계정 최소 권한(T-28)은 DEV-01 이후 확인
- 롤백: web `application.properties`를 이전 버전으로 복원, db-migration의 `spring.flyway.schemas`/`create-schemas` 제거. DB 객체는 명세서의 정리 절차(관리자 수행)로 제거
- 결정자: 박소명

## D-011 DEV-01 DB 물리설계 기본 방침

- 날짜: 2026-11-30
- 상태: 결정
- 관련: DEV-01 WP-01-01/02, 기획안 v0.4 §7·§12.2·§13, 설계서 v1.4 §5·§6, T-01, T-19, T-28, T-32, T-34
- 충돌 내용: 기획안 v0.4 §7은 논리 테이블과 원칙(UUID, `timestamptz`, 체크 제약/참조 코드, 원본 불변, 역할별 권한)만 정하고 물리 구현 방식은 정하지 않는다. DB 명세(D-008) 9절의 migration 예시 `V1__...`와 기획안 §7의 `V001~` 표기가 다르다. 기획안 §12.2의 `docs/data-dictionary.md`는 저장소에 `docs/` 폴더가 없어 위치가 정해지지 않았다.
- 결정:
  1. 기본 키 UUID는 DB 기본값 `uuidv7()`(PostgreSQL 18 내장)로 생성한다. (대체: D-054, `gen_uuid_v7()`·PostgreSQL 13 이상)
  2. 업무 상태·코드 값은 `text` 컬럼 + CHECK 제약으로 저장한다(기획안 §7). PostgreSQL enum 타입은 사용하지 않는다. 허용 값은 D-012에서 정한다.
  3. migration 파일 이름은 `V001__설명.sql` 형식(기획안 §7)으로 하고 테이블 그룹별로 나눈다. 적용된 파일은 수정하지 않는다.
  4. 원본·완료 작업·감사 로그 보호와 수집기의 보정 변경 금지는 역할별 테이블·컬럼 단위 GRANT와 보호 트리거로 구현한다.
  5. 초기 데이터는 역할 4개(VIEWER, OPERATOR, ADMIN, AUDITOR)만 넣는다. 개발 계정은 비밀번호 해시 방식이 정해지는 DEV-02에서, 제품 초기 데이터는 승인된 목록을 받은 뒤 넣는다.
  6. 데이터 사전·ERD는 `Doc/DB/` 아래에 둔다.
  7. 정합성 projection은 DEV-01에서 테이블·제약만 만들고 계산 로직은 DEV-06에서 Java 서비스로 구현한다.
  8. 작업 브랜치는 `sm`을 사용한다. 커밋은 개발자가 수행한다.
- 영향 범위: `db-migration/src/main/resources/db/migration/`, `common`, `persistence`, `web` 공통 오류 처리, `Doc/DB/`
- 검증: 개발자 수행 예정(NOT_RUN). 빈 DB 순차 적용·재실행(T-32), 역할별 권한 거부(T-28), 제약(T-01, T-19). `uuidv7()` 사용 가능 여부는 대상 서버에서 `SELECT uuidv7();`로 확인
- 롤백: 적용 전이면 migration 파일 삭제. 적용 후에는 개발 DB를 DB 명세 6절 정리 절차로 재구성(개발 DB 한정, 관리자 수행)
- 결정자: 박소명

## D-012 DEV-01 업무 코드(enum) 허용 값

- 날짜: 2026-11-30
- 상태: 결정
- 관련: DEV-01 WP-01-01/02, D-011(`text` + CHECK), 기획안 v0.4 §5~§9·§11, 설계서 v1.4 §3~§5, v0.2 FR-027
- 충돌 내용: 설계 문서에 값이 정해진 코드와 정해지지 않은 코드가 섞여 있다. 정해지지 않은 값은 Claude 초안을 사용자가 검토·승인했다.
- 결정: 아래 값을 CHECK 제약과 `common` enum에 동일하게 사용한다. 표기는 대문자 snake_case. [문서]는 설계 문서 확정값이다.
  - 자산: `os_family` LINUX/UNIX/WINDOWS [문서], `env` DEV/TEST/PROD, `criticality` HIGH/MEDIUM/LOW(NULL 허용)
  - endpoint: `protocol` SSH/WINRM_HTTPS. OS군 호환(LINUX·UNIX→SSH, WINDOWS→WINRM_HTTPS)을 CHECK로 강제
  - 노출: `type` INTERNAL_ACCESS/INTERNET_EXPOSURE, 상태 UNKNOWN/NOT_EXPOSED/EXPOSED(기본 UNKNOWN), `source` ADMIN_CLAIM/OBSERVED
  - 제품: `category` OS_COMPONENT/SECURITY_TOOL/RUNTIME/WEB_SERVER/WAS/DATABASE/MIDDLEWARE/LIBRARY/OTHER, `version_scheme` RPM/DPKG/DOTTED_NUMERIC/JAVA/SEMVER/WINDOWS_BUILD/AIX_LPP/SOLARIS_PKG/HPUX_SW/OPAQUE, `support_level` SUPPORTED/LIMITED/NOT_SUPPORTED/CATALOG_ONLY, 별칭 출처 RPM/DPKG/AIX_LPP/SOLARIS_PKG/HPUX_SW/WINDOWS_UNINSTALL/PROCESS/FILE/MANUAL
  - 설치: `origin` AUTO/MANUAL(설계 문서에 없는 신규 컬럼, T-24 자동 병합 방지), `lifecycle` ACTIVE/REMOVAL_CANDIDATE/REMOVED/RETIRED
  - 큐: `job_type` BASIC/CONNECTION_TEST/RULE_TEST/DEEP(DEEP은 생성 거부, 후속), `priority` NORMAL/HIGH/URGENT, `mode` MOCK/REAL [문서], `status` PENDING/RUNNING/RETRY_PENDING/SUCCESS/FAILED/TIMEOUT/CANCELLED [문서], `scan_runs.outcome` SUCCESS/PARTIAL_SUCCESS/FAILED/TIMEOUT/CANCELLED/ABANDONED
  - 오류 코드 15종 [문서 v0.4 §8.2]: CONFIG_REQUIRED, POLICY_DENIED, HOST_KEY_MISMATCH, TLS_ERROR, AUTH_FAILED, PERMISSION_DENIED, CONNECTION_TIMEOUT, NETWORK_ERROR, PROBE_TIMEOUT, LIMIT_EXCEEDED, PARSE_ERROR, UNSUPPORTED, DB_ERROR, LEASE_LOST, CANCELLED
  - 수집 범위: `scope` OS_INFO/PACKAGES/PROCESSES/LISTENING_PORTS/REGISTRY_UNINSTALL/HOTFIX/FILE_SCAN, `coverage.outcome` COMPLETE/PARTIAL/FAILED/SKIPPED/NOT_SUPPORTED, `workers.health` ACTIVE/DRAINING/STOPPED, 일정 `cadence` DAILY/WEEKLY·`target_type` ASSET/GROUP(기본 비활성)
  - 관측: `detection_state` CONFIRMED/INFERRED/NOT_FOUND/UNVERIFIABLE/FAILED(FR-008), `freshness` FRESH/STALE/NEVER_COLLECTED [문서], `confidence` CONFIRMED/INFERRED, `running_state` RUNNING/NOT_RUNNING/UNKNOWN, OS 관측 `source` OS_RELEASE/UNAME/PACKAGE_MANAGER/WMI/REGISTRY/MOCK
  - 보정·정합성: `field_code` OS(OS_NAME/OS_VERSION/KERNEL/ARCH)·설치(VERSION/INSTALL_PATH/RUNNING_STATE), `override.source` WEB/XLSX [문서], 보정 이벤트 CREATED/REEDITED/DEACTIVATED/LINKED/UNLINKED, `comparison_state` AUTO_ONLY/MATCH/MISMATCH/MANUAL_ONLY/UNVERIFIABLE [문서], `review_state` NONE/PENDING/ACKNOWLEDGED [문서], 정합성 이벤트 STATE_CHANGED/KEEP_MANUAL/ACCEPT_AUTO/REEDIT/REOPENED, 변경 이벤트 NEW_INSTALLATION/VERSION_CHANGED/REMOVAL_CANDIDATE/REAPPEARED/OS_CHANGED/RUNNING_STATE_CHANGED
  - 규칙·이슈: 규칙 버전 DRAFT/VALIDATED/TESTED/ACTIVE/DISABLED/RETIRED [문서 v0.4 §9], 규칙 묶음 DRAFT/ACTIVE/RETIRED, 이슈 NEW/INVESTIGATING/COMPLETED/CLOSED, `source_mode` BOTH/AUTO/EFFECTIVE(기본 BOTH) [문서], 후보 CANDIDATE/NEEDS_REVIEW, 후보 사유 AUTO_MATCH/EFFECTIVE_MATCH/SOURCE_CONFLICT/NOT_COMPARABLE/BACKPORT_CHECK/STALE/UNVERIFIABLE
  - 판단: `impact_state` NEEDS_REVIEW/POTENTIALLY_AFFECTED/AFFECTED/NOT_AFFECTED(기본 NEEDS_REVIEW, AFFECTED는 관리자 근거 필수), `action_state` NOT_STARTED/IN_PROGRESS/COMPLETED/RISK_ACCEPTED(COMPLETED는 재검증 증거 필수, 위험 수용 승인 절차는 DEC-16 운영 후속)
  - 엑셀: `template_type` ASSET/OS_OVERRIDE/SOFTWARE/RULE/PRODUCT/ISSUE/ASSESSMENT, batch `status` UPLOADED/VALIDATED/VALIDATION_FAILED/COMMITTED/EXPIRED/CANCELLED/FAILED, 행 `operation` CREATE/UPDATE/DEACTIVATE/OVERRIDE/CREATE_MANUAL, 행 `status` VALID/WARNING/ERROR/CONFLICT
  - 사용자·감사: 역할 VIEWER/OPERATOR/ADMIN/AUDITOR [문서], `audit_logs.outcome` SUCCESS/FAILURE/DENIED, `action`·`object_type`은 형식 CHECK(`^[A-Z][A-Z0-9_]{2,63}$`)만 두고 목록은 Java enum으로 관리
- PROD 환경 처리: `env=PROD` 자산도 수집 대상에서 제외하지 않는다(환경 코드 기반 차단 없음). 실제 수집은 환경과 무관하게 기존 게이트(수집기 로컬 허용목록, 허가 기록, 호스트 신원 검증, REAL 기본 OFF, 미구성 시 CONFIG_REQUIRED)를 모두 통과해야 한다. 프로토타입 단계에서 운영 서버를 실제 수집 시험 대상으로 쓰는 것은 CLAUDE.md §4-1·§4-9 및 기획안 v0.4 §4 실제 연결 게이트에 따라 해당 서버 담당자 허가가 별도로 필요하다.
- 영향 범위: DEV-01 migration CHECK 제약, `common` enum, 이후 DEV-02~08 DTO 검증
- 검증: 개발자 수행 예정(NOT_RUN). 허용 외 값 INSERT 거부(CHECK), OS군·프로토콜 비호환 조합 거부
- 롤백: 값 추가·변경은 신규 migration으로 CHECK 재정의(적용된 migration 수정 금지)
- 결정자: 박소명

## D-013 Jakarta Validation 추가

- 날짜: 2026-11-30
- 상태: 결정
- 관련: DEV-01 WP-01-02, DEV-02, 기획안 v0.4 §3(검증: Jakarta Validation)·§12.1(400 `fieldErrors`), CLAUDE.md §3.3
- 충돌 내용: 기획안 §3은 DTO 검증에 Jakarta Validation을 선정했으나 POM에 없어 CLAUDE.md §3.3 승인이 필요했다.
- 대안:
  1. 지금 추가하여 WP-01-02 공통 예외 처리에서 `fieldErrors`까지 연결
  2. DEV-02까지 보류하고 자체 예외로 `fieldErrors` 형식만 구현
  3. 도입하지 않고 API별 수동 검증
- 결정: 1안. web 모듈에만 `org.springframework.boot:spring-boot-starter-validation`(버전 Boot 부모 관리)을 추가한다.
  - Boot 4.0.10 BOM 관리 버전: Hibernate Validator 9.0.3.Final, `jakarta.validation-api` 3.1.1, `jboss-logging` 3.6.3.Final, `classmate` 1.7.3. EL은 기존 `tomcat-embed-el` 사용
  - 요청 DTO(검증 애너테이션 포함)는 web 모듈에 둔다. common에는 애너테이션 없는 enum·오류 DTO만 두어 collector에 전파되지 않게 한다.
  - 안전한 사용: 제약 메시지에 사용자 입력값(`${validatedValue}`)과 EL 식을 넣지 않고 고정 메시지 코드만 사용한다. 커스텀 검증기에서 사용자 입력으로 메시지 템플릿을 만들지 않는다.
  - 업무 규칙 검증(revision, 권한, 상태 전이, OS군·프로토콜 호환)과 SQL 바인딩은 Service/Mapper에서 별도로 유지한다. Validation은 이를 대체하지 않는다.
- 영향 범위: `web/pom.xml`, `Doc/docs/dependency-lock.md` 3·6·7절. `CLAUDE.md`/`AGENTS.md` §3.2 직접 의존성 표에는 아직 반영되지 않았다(공통 지침 수정은 별도 승인).
- 라이선스: Apache-2.0. 2026-12-01 로컬 저장소 POM 원문으로 확인(`spring-boot-validation`, `hibernate-validator`, `jakarta.validation-api`, `jboss-logging`, `classmate` 모두 Apache License 2.0).
- 검증: web `dependency:tree` 해석 버전 확인 완료(2026-12-01 개발자 제공 출력, Maven 3.9.16). 위 BOM 관리 버전과 일치, web에만 있고 common·persistence·collector에는 없음(`dependency-lock.md` 4.6절). 400 `fieldErrors` 반환은 DEV-02 API 구현 후 개발자 확인 예정(NOT_RUN)
- 롤백: `web/pom.xml`에서 의존성 제거, 검증 애너테이션을 Service 수동 검증으로 대체
- 결정자: 박소명

## D-014 security-guidance 플러그인 도입

- 날짜: 2026-11-30
- 상태: 결정
- 관련: CLAUDE.md §0(취약점 검사 도구/플러그인 신규 도입은 기본 범위 밖, 사용자 별도 승인 시만), §9.1
- 충돌 내용: `security-guidance@claude-plugins-official`(2.0.21)은 편집 시 패턴 경고, 턴 종료(Stop) 시 git diff LLM 검토, commit/push 시 에이전트 검토로 25종 이상 취약점 유형을 찾는다. CLAUDE.md §0의 "취약점 검사 도구/플러그인 신규 도입"에 해당한다.
- 결정: 사용자 명시 승인으로 Claude Code 사용자 범위(user scope)에 설치한다. 기본 동작(패턴 경고, Stop 검토, commit/push 검토)을 그대로 쓴다.
- 운영 기준:
  - 플러그인이 알린 문제는 구현 중 확인한 오류로 보고 구현 범위에서 수정하거나 승인 요청한다(CLAUDE.md §0). 별도 점검 보고서는 만들지 않는다.
  - 플러그인 경고가 없다는 것을 "취약점 없음"으로 표현하지 않는다. 별도 취약점 점검(SAST/DAST/SCA, 모의침투)은 계속 DEFERRED다.
  - 저장소 파일(POM, CI)은 바꾸지 않는다. 개발 PC의 Claude Code 설정만 해당한다.
  - LLM 검토는 diff 일부를 Claude Code 인증으로 Anthropic API에 보낸다(Claude Code 사용과 같은 경로). 끄려면 `ENABLE_CODE_SECURITY_REVIEW=0`, 전체 중지는 `SECURITY_GUIDANCE_DISABLE=1`.
- 영향 범위: Claude Code 세션 동작(턴 종료 시 추가 검토로 시간·토큰 증가). 첫 세션 시작 시 `~/.claude/security/agent-sdk-venv`에 Agent SDK를 pip로 설치한다.
- 검증: 해당 없음(개발 도구)
- 롤백: `claude plugin uninstall security-guidance@claude-plugins-official -s user`
- 결정자: 박소명

## D-015 자산 담당자 표현

- 날짜: 2026-11-30
- 상태: 결정
- 관련: DEV-01 WP-01-01, 기획안 v0.4 §5.1·§7(`assets.owner_id`), 설계서 v1.4 UI-03-F09
- 충돌 내용: 기획안 §7은 `owner_id`만 적고 참조 대상을 정하지 않았다. 초안은 `users` FK(`owner_user_id`)였으나 담당자가 시스템 사용자가 아닐 수 있다.
- 결정: 담당자 컬럼은 모두 `owner_name text`(NULL 허용, 1~100자, 앞뒤 공백·제어문자 금지)로 두고 `users` FK를 두지 않는다.
  - 대상: `assets.owner_name`(자산 담당), `security_issues.owner_name`(이슈 담당), `assessments.owner_name`(판단·조치 담당)
  - 작업 행위자(`created_by`, `updated_by`, `author`, `actor` 등)는 로그인 사용자이므로 `users` FK를 유지한다.
- 영향 범위: `V002__assets_products_installations.sql`, `V007__issues_assessments_imports.sql`(미적용 상태에서 수정), `Doc/DB` 데이터 사전·ERD·sql 사본, DEV-02/07 DTO·엑셀(XLS-01/06/07)
- 검증: 개발자 수행 예정(NOT_RUN)
- 롤백: 적용 전이면 V002 수정 되돌림. 적용 후에는 새 migration으로 컬럼 변경
- 결정자: 박소명

## D-016 WP-01-01 물리설계 세부 확정

- 날짜: 2026-11-30
- 상태: 결정
- 관련: DEV-01 WP-01-01, 기획안 v0.4 §7·§8.3, 설계서 v1.4 §5·UI-03-F13·UI-07-F11, T-16, T-24
- 충돌 내용: 기획안 §7 논리 설계와 다르게 구체화한 부분이 있어 확인이 필요했다.
- 결정:
  1. 신선도(`freshness`)는 저장하지 않는다. `latest_*.last_success_at`과 설정 기준 시간으로 조회 시 FRESH/STALE/NEVER_COLLECTED를 계산한다(시간 경과로 값이 바뀌므로 저장 시 오래된 값이 남음).
  2. §7에 없던 컬럼을 추가한다: `asset_endpoints.authorization_ref`(실제 수집 허가 기록), `installations.linked_installation_id`(수동 등록 설치 연결, T-24), `assessments.verification_evidence`(조치 완료 재검증 증거, T-16), `scan_jobs.max_attempts`(기본 3 = 재시도 2회), `audit_logs.actor_label`(비사용자 주체 표시).
  3. 엑셀 업로드 개발 기본 한도(10 MiB, 5000행)를 `import_batches` CHECK 제약으로 고정한다. 한도 변경 시 설정과 새 migration을 함께 변경한다.
- 영향 범위: V002, V004, V005, V007, `Doc/DB` 데이터 사전
- 검증: 개발자 수행 예정(NOT_RUN). `Doc/CheckList/Project202701_DB_WP-01-01_개발자검증목록.md`
- 롤백: 적용 전이면 migration 수정. 적용 후에는 새 migration
- 결정자: 박소명

## D-017 WP-01-02 런타임 권한·공통 API 오류 세부 방침

- 날짜: 2026-11-30
- 상태: 결정 (2026-11-30 사용자 승인, 제안 1~10 원안대로)
- 관련: DEV-01 WP-01-02, 기획안 v0.4 §7(역할별 권한)·§8.2(작업 취소)·§12.1(오류 계약), 설계서 v1.4 §4.3, D-008, D-011-4, D-013, T-14, T-28, T-33, T-34
- 충돌 내용: 기획안 §7은 "웹은 원본·완료 작업 변경 불가, 수집기는 제한 조회·claim·결과 저장" 원칙만 정한다. 컬럼 단위 범위, 웹의 작업 취소 방법, 정기 작업 생성 주체, 오류 코드 세분화, 쿼리 timeout 값은 문서에 없다.
- 결정:
  1. 권한은 테이블·컬럼 단위로 준다(V008). 컬럼 목록에 없는 값(id, created_at, occurred_at, scan_runs.started_at, 새 규칙 버전의 state 등)은 DB 기본값만 쓰고 애플리케이션이 지정할 수 없다. DELETE는 `user_roles`(역할 회수), `rule_set_members`(DRAFT 묶음 편집), `saved_filters`(본인 필터)에만 준다.
  2. 웹은 `scan_jobs`에 INSERT만 한다(상태·lease 컬럼 제외 → 항상 PENDING 생성). 취소는 SECURITY DEFINER 함수 `request_scan_job_cancel(uuid)`로만 한다. 대기 작업(PENDING, RETRY_PENDING)은 즉시 CANCELLED, 실행 중 작업은 `cancel_requested`만 설정하고 수집기가 종료한다.
  3. 수집기는 작업을 만들 수 없다. 정기 수집 작업의 생성 주체(웹 또는 수집기 스케줄러)는 WP-08-02에서 정하고 필요하면 새 migration으로 권한을 추가한다.
  4. 수집기는 보정(`os_overrides`, `installation_overrides`, `override_events`)을 조회만 한다(T-28). 정합성 이벤트는 행위자·사유 컬럼 없이 쓸 수 있어 사용자 검토 이벤트(KEEP_MANUAL 등)를 만들 수 없다. 자산은 수집에 필요한 컬럼만 조회한다(담당자·설명 제외). 감사 로그는 INSERT만(조회 불가, 사용자 ID·IP·요청 키 컬럼 제외).
  5. 엑셀 batch·행의 만료 후 정리(DELETE) 권한은 주지 않는다. WP-02-04에서 보존 정책과 함께 정한다.
  6. API 오류 코드: 문서의 400/401/403/404/409/429/500에 405/406/413/415를 추가한다. 409는 `REVISION_CONFLICT`(최신 재조회), `STATE_CONFLICT`(상태 확인), `DUPLICATE_REQUEST`(요청 키 재사용)로 나눈다. DB 보호 트리거 거부(SQLSTATE 55000)와 잠금·교착은 409 `STATE_CONFLICT`, 서버 검증을 통과한 무결성 위반은 400으로 응답한다.
  7. traceId는 서버가 요청마다 만든다(32자리 16진수). 클라이언트가 보낸 값은 쓰지 않는다. 응답 헤더 `X-Trace-Id`, 오류 본문, 로그(MDC), 감사 `correlation_id`에 같은 값을 쓴다.
  8. 감사 기록: 성공한 업무 변경은 같은 트랜잭션(`AuditService.record`, 트랜잭션 필수), 실패·거부 결과는 별도 트랜잭션(`recordIndependently`)으로 남긴다.
  9. MyBatis 쿼리 timeout 30초를 개발 기본값으로 둔다(웹 `application.properties`).
  10. JSON 요청의 계약 외 필드는 400으로 거부한다(`spring.jackson.deserialization.fail-on-unknown-properties=true`).
- 남는 미결정: 429 요청 제한의 기준(대상, 횟수, 시간)과 구현 방식. 오류 코드만 정의했고 제한 장치는 구현하지 않았다. 명세에 수치가 없어 DEV-02 인증 구현 때 결정이 필요하다.
- 참고(결정 아님): Spring Boot 4에서 오류 설정 키가 `server.error.*`에서 `spring.web.error.*`로 바뀌어 기존 설정이 적용되지 않고 있었다. 기본값이 같아 노출은 없었으며 새 키로 고쳤다.
- 영향 범위: `V008__runtime_role_grants.sql`, `common`(enum, 오류 DTO), `persistence`(TypeHandler, 감사), `web`(traceId 필터, 오류 처리, 설정), `Doc/DB` 데이터 사전 6절·환경 명세
- 검증: 개발자 수행 예정(NOT_RUN). `Doc/CheckList/Project202701_DB_WP-01-02_개발자검증목록.md`
- 롤백: 적용 전이면 V008 수정 또는 삭제. 적용 후에는 새 migration으로 GRANT/REVOKE 조정
- 결정자: 박소명

## D-018 업무 Mapper 작성 시점 (WP-01-01 산출물 범위)

- 날짜: 2026-12-01
- 상태: 결정
- 관련: DEV-01 WP-01-01(작업지시서 v1.6 "02 변경 경로·산출물"의 Mapper), WP-01-02, CLAUDE.md §7·§8.1, D-011-5, D-017
- 충돌 내용: 작업지시서 WP-01-01 산출물에 Mapper가 있으나 DEV-01에서는 Mapper 공통 기반과 감사 로그 Mapper(`AuditLogMapper`, WP-01-02)만 만들었다. 업무 테이블(40개) Mapper를 언제 만드는지 기록이 없었다.
- 대안:
  1. DEV-01에서 전 테이블 Mapper를 일괄 작성
  2. 해당 테이블을 쓰는 기능 WP에서 Service·DTO와 함께 작성
- 결정: 2안.
  - WP-01-01의 Mapper 산출물은 DB 계약에 맞춘 공통 기반으로 본다: `PersistenceConfiguration`(Mapper 스캔·설정), `UuidTypeHandler`, `JsonbTypeHandler`, `LikePatterns`, 그리고 WP-01-02의 `AuditLogMapper`.
  - 근거: 조회 조건, 정렬 allowlist, 페이지 상한, `expectedRevision` 조건, 역할별 사용 가능 컬럼(V008 컬럼 단위 GRANT)은 화면·API 계약이 정해져야 확정된다. 미리 만들면 쓰지 않는 SQL이나 GRANT 밖 컬럼을 쓰는 SQL이 남는다.
  - 테이블 그룹별 작성 WP (작업지시서 v1.6 WP 범위 기준, 해당 WP 착수 시 조정 가능):

    | 테이블 | 작성 WP |
    |---|---|
    | `users`, `roles`, `user_roles` | WP-02-01 (인증) |
    | `assets`, `asset_endpoints` | WP-02-02 |
    | `software_products`, `product_aliases` | WP-02-03 |
    | `import_batches`, `import_rows` | WP-02-04 (공통 엑셀 엔진) |
    | `saved_filters` | 처음 사용하는 화면 WP (`screen_code` 기준) |
    | `workers`, `scan_jobs`, `scan_runs`, `scan_coverage` | WP-03-01 (claim·lease·fencing). 웹 조회·취소는 WP-03-03 |
    | `evidence`, `os_observations`, `observations`, `latest_os`, `latest_installation`, `change_events`, `installations`, `exposure_evidence` | WP-03-02 (관측 저장). 조회는 WP-06-02/06-03, 수동 설치 등록은 WP-06-03/06-05 |
    | `os_overrides`, `installation_overrides`, `override_events`, `reconciliation`, `reconciliation_events` | WP-06-01 |
    | `security_issues`, `issue_conditions`, `issue_search_runs`, `issue_candidates` | WP-07-02/07-03 |
    | `assessments`, `assessment_events` | WP-07-04 |
    | `detection_rules`, `detection_rule_versions`, `rule_sets`, `rule_set_members` | WP-08-01 |
    | `collection_schedules` | WP-08-02 |
    | `audit_logs` 조회, `app_settings` | WP-08-04 (감사 기록은 WP-01-02에서 구현 완료. `app_settings` 보안 설정 읽기와 로그인용 `users` 조회·갱신은 WP-02-01에서 구현, D-024) |

  - 업무 Mapper는 CLAUDE.md §8.1(`#{...}` 바인딩만, `${...}` 금지, 정렬은 enum과 `<choose>`, 목록 길이 상한, LIKE는 `LikePatterns`로 이스케이프)과 V008 GRANT 컬럼 범위를 따른다.
  - 제품 초기 데이터는 이 결정과 무관하게 D-011-5대로 승인된 제품 목록을 받은 뒤 새 migration으로 넣는다.
- 영향 범위: 문서만(코드 변경 없음). `Doc/CheckList/Project202701_DB_WP-01-01_개발자검증목록.md` E절
- 검증: 해당 없음(작성 시점 결정). 각 기능 WP의 개발자 검증에서 Mapper 로딩(기동)과 기능을 확인한다
- 롤백: 새 결정으로 대체 기록
- 결정자: 박소명 (2026-12-01 사용자 승인)

## D-019 Spring Security 도입

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인)
- 관련: DEV-02 WP-02-01, 기획안 v0.4 §3(인증: Spring Security, 세션 + CSRF), 설계서 v1.4 UI-00(`POST /login`, `POST /logout`), CLAUDE.md §3.3·§9.1, T-33
- 충돌 내용: 기획안 §3에서 선정했으나 POM에 없어 CLAUDE.md §3.3 승인이 필요했다.
- 대안:
  1. Spring Security 도입
  2. 서블릿 필터·인터셉터로 인증·CSRF·세션 재발급을 직접 구현
- 결정: 1안. web 모듈에만 `org.springframework.boot:spring-boot-starter-security`(버전 Boot 부모 관리, Spring Security 7.0.9)를 추가한다.
  - common·persistence·collector에는 두지 않는다. 수집기는 웹 인증과 무관하다.
  - JSP의 CSRF 토큰은 요청 속성(`_csrf`)으로 출력한다. `spring-security-taglibs`는 추가하지 않는다.
- 영향 범위: `web/pom.xml`, `Doc/docs/dependency-lock.md` 3·6·7절, WP-02-01 보안 설정·로그인 화면. `CLAUDE.md`/`AGENTS.md` §3.2 표에는 아직 반영하지 않았다(공통 지침 수정은 별도 승인).
- 라이선스: Apache-2.0. 2026-12-01 로컬 저장소 POM 원문으로 확인(starter, `spring-boot-security`, Spring Security 4종 모두 Apache License 2.0).
- 검증: web `dependency:tree` 해석 버전 확인 완료(2026-12-01 개발자 제공 출력, Spring Security 7.0.9, web에만 있음, `dependency-lock.md` 4.7절). T-33 로그인·권한·CSRF 정상 흐름 개발자 확인 완료(2026-12-01, WP-02-01 검증 목록 C·E·F절). 역할별 거부(E5~E7)는 UI-20 이후
- 롤백: `web/pom.xml`에서 의존성과 보안 설정 제거(인증 기능 전체가 빠지므로 DEV-02 화면 접근 제어도 함께 되돌려야 한다)
- 결정자: 박소명

## D-020 비밀번호 해시 방식

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인)
- 관련: DEV-02 WP-02-01, 기획안 v0.4 §3("BCrypt/Argon2 계열 검증 후 선택"), V001 `users.password_hash`, CLAUDE.md §9.1
- 대안:
  1. BCrypt (Spring Security `BCryptPasswordEncoder`, 추가 라이브러리 없음)
  2. Argon2 (`Argon2PasswordEncoder`, Bouncy Castle 추가 필요)
- 결정: 1안. BCrypt, cost 12. 저장 형식은 `$2a$12$...`(60자, `ck_users_password_hash_len` 20~512 충족).
  - BCrypt 입력 한도 72바이트를 넘는 비밀번호는 서버에서 거부한다(잘라서 해시하지 않는다).
  - 비밀번호 정책(최소 길이·복잡도·변경 주기)은 UI-20 시스템 관리 화면에서 정한다.
- 영향 범위: WP-02-01 인증 설정, 이후 UI-20 계정 관리
- 검증: 개발자 확인 완료(2026-12-01, WP-02-01 검증 목록 C2·C4). BCrypt 해시로 등록한 계정의 웹 로그인 성공, 틀린 비밀번호 거부
- 롤백: 해시 방식 변경 시 `DelegatingPasswordEncoder` 등으로 기존 해시를 읽으면서 새 방식으로 재설정(별도 결정)
- 결정자: 박소명

## D-021 기본 관리자 계정 생성

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 지시)
- 관련: DEV-02 WP-02-01, D-011-5(개발 계정은 DEV-02에서), D-020, D-023, UI-00
- 충돌 내용: 계정 관리 화면은 DEV-08(UI-20)에야 생기므로 첫 로그인 계정을 만들 방법이 필요했다. migration에는 비밀번호(해시 포함)를 넣지 않는다.
- 결정: `Doc/DB/sql/01_admin_user.sql`로 기본 관리자 계정 2개를 만든다. 개발자가 파일의 비밀번호 자리에 직접 적고 1회 실행한다.
  - 계정: 로그인 ID `system`(표시 이름 system), `admin`(표시 이름 admin). 둘 다 ADMIN 역할(D-023에 따라 작업자·조회자 권한 포함).
  - 해시: DB 안에서 pgcrypto `crypt(비밀번호, gen_salt('bf', 12))`로 BCrypt cost 12 해시를 만든다(D-020 형식과 같음). pgcrypto는 같은 트랜잭션에서 설치·제거한다.
  - 계정마다 감사 로그 2건(`USER_CREATE`, `USER_ROLE_GRANT`, 행위자 `SYSTEM`)을 같은 트랜잭션으로 남긴다.
  - 비밀번호를 적은 파일은 저장·커밋하지 않고, pgAdmin Query History의 실행 기록을 지운다.
- 영향 범위: `Doc/DB/sql/01_admin_user.sql`, `Doc/DB/Project202701_DB_환경_및_계정_명세.md` 4.4·9·10절, README, WP-02-01 체크리스트 A4
- 검증: 개발자 확인 완료(2026-12-01, WP-02-01 검증 목록 A4·C2). 확인 조회 2건·`hash_prefix = $2a$12$`, pgcrypto 미잔존, 두 계정 웹 로그인
- 롤백: 계정은 UI-20에서 비활성화한다. 감사 로그는 append-only이므로 삭제하지 않는다. 개발 DB를 다시 만들 때는 명세 6절 정리 절차
- 결정자: 박소명

## D-022 세션·쿠키·로그인 잠금·요청 제한 설정

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 지시)
- 관련: DEV-02 WP-02-01, DEV-08 WP-08-04(UI-20 시스템 설정), D-017 남는 미결정(429), CLAUDE.md §9.1(세션·쿠키, 자원 고갈), UX-04
- 충돌 내용: 명세에 세션 만료 시간, 로그인 실패 잠금, 429 기준이 없다. 개발 서버는 HTTP라 Secure 쿠키를 고정으로 켜면 로그인이 되지 않는다.
- 결정:
  1. 아래 값은 시스템 관리 화면(UI-20, WP-08-04)에서 바꾸는 설정 항목으로 한다. 저장 위치는 `app_settings`(민감정보 아님), 변경은 revision 확인과 감사(`SETTING_UPDATE`)를 거친다.
  2. 동작 장치는 DEV-02(WP-02-01)에서 구현하고 값은 `app_settings`에서 읽는다. 값이 없으면 아래 개발 기본값을 쓴다. UI-20은 값만 바꾸면 된다.

     | 설정 키(안) | 개발 기본값 | 적용 시점 |
     |---|---|---|
     | `security.session.idle-timeout-minutes` | 30 | 로그인 시 세션마다 적용(재기동 불필요) |
     | `security.session.cookie-secure` | false (개발 HTTP) | 웹 기동 시 적용, 변경 후 재기동 필요 |
     | `security.login.max-failures` | 5회 연속 실패 | 즉시 |
     | `security.login.lock-minutes` | 15분 잠금 | 즉시 |
     | `security.login.rate-limit-per-minute` | 같은 접속 IP에서 로그인 요청 분당 10회, 초과 시 429 | 즉시 |

  3. 쿠키 HttpOnly와 SameSite=Lax는 설정 항목으로 두지 않고 항상 켠다. Secure는 사용자 지시에 따라 UI-20 설정 항목으로 둔다.
  4. 429는 DEV-02에서 로그인 요청에만 적용한다. 다른 API의 요청 제한 대상·기준은 UI-20 구현 때 정한다(D-017 남는 미결정을 이 범위로 좁힘).
  5. 로그인 실패 횟수와 잠금 해제 시각은 `users`에 저장해야 하므로 새 migration(V010)으로 컬럼을 추가하고 `p27_web`에 해당 컬럼 UPDATE 권한을 준다(적용된 V001·V008은 수정하지 않음). 상세는 WP-02-01 구현 시 기록한다.
- 위험: Secure를 관리 화면에서 끌 수 있으면 HTTPS 운영 환경에서도 세션 쿠키가 평문 HTTP로 전송될 수 있다. UI-20 구현 시 관리자 권한·감사 기록과 함께 HTTPS 환경에서 끌 때 경고를 표시한다. 운영 전 설정 점검 항목으로 남긴다.
- 개발 기본값은 성능·보안 기준 수치가 아니라 개발용 초기값이다. 운영 값은 운영 전 확정한다(기획안 v0.4 §15).
- 영향 범위: WP-02-01 보안 설정·로그인 처리, V010(예정), WP-08-04 UI-20
- 검증: 기본값 기준 개발자 확인 완료(2026-12-01, WP-02-01 검증 목록 D·F절): 5회 실패 후 잠금·같은 실패 문구, 분당 한도 초과 429, 유휴 만료 후 재로그인. 설정값 변경 반영은 UI-20 구현 후(NOT_RUN)
- 롤백: 설정 행 삭제 시 기본값으로 동작. 장치 제거는 코드·V010 되돌림(V010 적용 후에는 새 migration)
- 결정자: 박소명

## D-023 역할 상하 관계

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인)
- 관련: DEV-02 WP-02-01, 설계서 v1.4 화면별 권한(UI-02 "조회/작업자", UI-16 "조회/관리자" 등), V001 `roles`, T-33
- 결정: ADMIN ⊃ OPERATOR ⊃ VIEWER. AUDITOR는 별도로 감사 로그 조회만 가능하고 업무 화면에는 접근할 수 없다. 한 계정에 여러 역할을 주면 권한을 합친다.
  - 서버는 화면·API마다 필요한 최소 역할을 검사한다(기본 거부). 화면 버튼 숨김은 서버 검사를 대신하지 않는다.
- 영향 범위: WP-02-01 보안 설정(역할 계층), 이후 모든 Controller 권한 검사
- 검증: ADMIN의 하위 역할 포함(홈 접근)은 개발자 확인 완료(2026-12-01, WP-02-01 검증 목록 C2). 조회자·감사자·역할 없는 계정의 허용·거부(E5~E7)는 UI-20 이후(NOT_RUN)
- 롤백: 역할 계층 설정 제거 후 역할별 개별 부여로 전환(별도 결정)
- 결정자: 박소명

## D-024 WP-02-01 인증·공통 화면 구현 방침

- 날짜: 2026-12-01
- 상태: 결정 (D-019~D-023 범위 안의 세부 구현. 확인 요청 2건 2026-12-01 사용자 확인 완료)
- 관련: DEV-02 WP-02-01, UI-00, 설계서 v1.4 §1, CLAUDE.md §9.1, T-33, T-34, UX-01~04
- 내용:
  1. 경로별 최소 역할: `/login`·정적 리소스 공개, `/`는 VIEWER 또는 AUDITOR, `/admin/audit/**`는 ADMIN·AUDITOR, 그 밖의 `/admin/**`는 ADMIN, 나머지 화면·API는 VIEWER 이상. 변경 기능의 OPERATOR·ADMIN 요구는 각 기능 WP의 컨트롤러·서비스에서 추가한다.
  2. 메서드 보안(`@PreAuthorize`)은 이번에 켜지 않았다. Spring Security 7.0에서 기존 `MethodSecurityExpressionHandler.setRoleHierarchy`가 deprecated여서, 처음 필요한 WP-02-02에서 7.0 방식(`AuthorizationManagerFactory`)으로 역할 포함 관계와 함께 적용한다.
     - 2026-12-01 WP-02-02 적용: `@EnableMethodSecurity`만 켰다. Spring Security 7.0.9의 `PrePostMethodSecurityConfiguration`이 `RoleHierarchy` 빈을 자동으로 받아(`@Autowired(required=false)`) `hasRole`에 포함 관계를 적용하므로 직접 expression handler나 factory를 만들지 않았다(jar 확인). 상세는 D-032-1.
  3. 로그인 화면 문구는 없는 계정, 비밀번호 불일치, 잠금, 비활성에 관계없이 같다. 실패 후에는 형식 검사를 통과한 로그인 ID만 다시 채우고 비밀번호는 비운다.
  4. 감사: 로그인 성공 기록에 실패하면 세션을 폐기하고 로그인을 성립시키지 않는다. 로그인 실패·로그아웃·권한 거부의 감사 실패는 오류 로그만 남긴다(이미 거부되었거나 세션이 폐기된 뒤라 되돌릴 대상이 없음). 형식이 맞지 않는 로그인 ID는 감사에 `ANONYMOUS`로만 남긴다(ID 칸에 비밀번호를 잘못 넣은 경우의 노출 축소).
  5. 로그인 요청 제한(429)은 웹 인스턴스 메모리에서 1분 단위로 센다. 접속 IP는 소켓 주소만 쓰고 `X-Forwarded-For`는 신뢰하지 않는다. 추적 IP 수 상한 10,000.
  6. app_settings 보안 설정 값은 60초 캐시한다. 허용 범위를 벗어나면 기본값을 쓰고 경고 로그를 남긴다(안전 한계, 2026-12-01 사용자 확인): 유휴 만료 5~540분(최대 9시간), 잠금 기준 3~15회, 잠금 시간 1~1440분, 분당 로그인 요청 1~1000회. UI-20 설정 화면도 같은 범위로 입력을 검증한다.
  7. Secure 쿠키: 설정 값이 false여도 Tomcat은 HTTPS로 받은 요청의 세션 쿠키에 Secure를 붙인다. 설정 값은 TLS를 앞단 프록시에서 끝내는 배치에서 Secure를 강제하는 용도다.
  8. 보안 헤더: CSP `default-src 'self'`(인라인 스크립트·스타일·외부 리소스 금지, `frame-ancestors 'none'`), Referrer-Policy `same-origin`, 그 밖은 Spring Security 기본(nosniff, X-Frame-Options DENY, 캐시 금지, HTTPS에서 HSTS). JSP에 script·style 블록과 style 속성을 쓰지 않는다. 헤더는 요청 처리 전에 먼저 쓴다(HeaderWriterFilter eager). 기본 방식(응답 확정 시점에 쓰기)에서는 한글이 많은 JSP의 UTF-8 바이트 수가 문자 수보다 먼저 응답 버퍼를 넘어 홈 화면에서 보안 헤더가 빠졌다(2026-12-01 개발자 확인).
  9. 로그인 후에는 원래 요청한 주소가 아니라 항상 첫 화면(`/`)으로 이동한다(저장된 요청 미사용). 대시보드(WP-02-05) 구현 후 첫 화면을 대시보드로 바꾼다.
  10. 헤더의 데이터 모드(MOCK/REAL)는 배포 설정(`WEB_DATA_MODE`)으로 표시한다. 지정하지 않으면 "모드 미설정"으로 표시하고 임의로 표시하지 않는다.
  11. (2026-12-02 D-033으로 대체: 이전 계획 메뉴는 숨기고 sub01은 구현된 화면만 노출) 메뉴는 설계서의 12개 메뉴(15개 항목)를 모두 보이되, 구현되지 않은 화면은 링크 없이 "준비 중"으로 표시한다. 역할로 볼 수 없는 메뉴는 숨긴다(접근 제어는 서버가 별도로 한다).
  12. 서체: 하나서체 파일이 없어 로컬 설치 서체(Noto Sans KR, 맑은 고딕 순)만 쓴다. 외부 웹폰트는 쓰지 않는다.
  13. 잠금·비활성 검사는 비밀번호 확인 뒤에 한다(DaoAuthenticationProvider post-check). 기본 순서로는 잠금·비활성 계정이 BCrypt 계산 없이 바로 거부되어 응답 시간으로 계정 상태가 드러난다. 잠금·비활성 계정에 틀린 비밀번호를 넣으면 비밀번호 불일치(BAD_CREDENTIALS)로 기록되고 실패 횟수는 늘지 않는다.
  14. 경로 판별(로그인 요청 제한 대상, API 여부)은 컨테이너가 디코딩한 서블릿 경로로 한다. 원문 URI로 비교하면 `/%6cogin`처럼 인코딩한 경로로 요청 제한을 우회할 수 있다(독립 검토 지적).
  15. 세션 만료 안내("세션이 만료되었습니다.")는 앱 화면 안에서 이동하다(Sec-Fetch-Site: same-origin) 서버에 없는 세션으로 접근한 경우에만 보인다. 주소창·즐겨찾기 접속(none)과 다른 사이트 링크(cross-site 등)는 브라우저에 남은 이전 세션 쿠키(서버 재기동 등)가 있어도 안내 없이 로그인 화면만 보인다(2026-12-01 사용자 요청). 헤더를 보내지 않는 브라우저는 안내를 보인다. 안내 표시에만 쓰며 인증 판단에는 쓰지 않는다.
- 알려진 제한:
  - 로그인 요청 제한은 재기동 시 초기화되고 여러 웹 인스턴스 사이에 공유되지 않는다(프로토타입 단일 웹 서버 기준).
- 확인 요청:
  - 6번 허용 범위 값: 확인 완료(2026-12-01, 세션 최대 9시간·잠금 기준 최대 15회로 조정, 나머지 유지)
  - 5번: 확인 완료(2026-12-01). 운영에서 웹 앞에 프록시를 두지 않는다. 접속 IP는 소켓 주소(getRemoteAddr)로 판단하고 `X-Forwarded-For`는 계속 신뢰하지 않는다. 이후 프록시·부하 분산 장비를 두게 되면 신뢰 프록시 설정(Tomcat RemoteIpValve)을 별도 결정으로 추가한다.
- 영향 범위: `web` 보안·레이아웃·JSP·정적 리소스, `persistence` user·setting Mapper, V010
- 검증: VERIFIED (2026-12-01 개발자 확인, `Doc/CheckList/Project202701_WP-02-01_개발자검증목록.md` A~G절 통과). E5~E7은 UI-20 이후
- 롤백: 코드 되돌림. V010 적용 후에는 새 migration으로 컬럼 제거
- 결정자: 박소명

## D-025 비밀번호 변경 주기와 변경 화면

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 지시). 구현은 시스템 관리(UI-20, WP-08-04)의 로그인·세션 기능과 함께 한다.
- 관련: D-020(비밀번호 정책은 UI-20에서 정함), D-021, D-022, UI-00, UI-20, V001 `users.password_changed_at`
- 결정: 로그인에 성공했을 때 `password_changed_at`이 없거나(NULL) 3개월 이상 지났으면 비밀번호 변경 화면을 띄운다.
  - 기준 컬럼은 이미 있다(V001 `users.password_changed_at`, `p27_web` UPDATE 권한 V008). 새 migration은 필요 없다.
  - 비밀번호를 바꾸면 `password_hash`와 `password_changed_at`을 갱신하고 감사(`USER_UPDATE`)를 남긴다.
- 구현 때 정할 세부: 변경하기 전에 다른 화면을 쓸 수 없게 막을지, 3개월 기준을 고정할지 `app_settings` 설정 항목으로 둘지, 새 비밀번호 규칙(최소 길이·이전 비밀번호 재사용 금지 등).
- 참고: 기본 관리자 SQL(D-021)은 `password_changed_at = now()`로 넣으므로, 이 규칙만으로는 첫 로그인에서 변경 화면이 뜨지 않는다.
- 영향 범위: 웹 로그인 성공 처리, UI-20 계정·비밀번호 기능
- 검증: UI-20 구현 후 개발자 수행(NOT_RUN)
- 롤백: 로그인 성공 후 분기 제거
- 결정자: 박소명

## D-027 신규 등록 중복 요청 방지(요청 키 저장)

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인)
- 관련: DEV-02 WP-02-02(자산), WP-02-03(제품), T-34, 설계서 v1.4 "모든 수정: expectedRevision ... requestKey", 기획안 v0.4 §5.1, V002 `assets`·`software_products`, V001 `audit_logs.request_key`
- 충돌 내용: 신규 등록은 대상 ID가 없어 같은 요청의 재전송을 알아볼 수 없다. 자산은 중복 기준(환경+구역+주소+포트)이 `assets`·`asset_endpoints`에 나뉘어 DB 유일 제약이 없다.
- 대안:
  1. 새 migration으로 등록 요청 키 컬럼(유일)을 추가하고 같은 키면 처음 결과를 돌려준다
  2. migration 없이 중복 규칙(자산: DB 잠금으로 직렬화한 중복 검사, 제품: 기존 유일 제약)으로만 막고 두 번째 요청은 409
- 결정: 1안.
  - V011에서 `assets`, `software_products`에 `create_request_key text`(NULL 허용, 유일, 8~128자)를 추가하고 `p27_web`에 해당 컬럼 INSERT 권한을 준다. 기존 행은 NULL.
  - 2026-12-01 구현 보완: 같은 원칙으로 자산 노출 근거(`exposure_evidence`, UI-03-F14, append-only) 기록에도 `request_key`(유일)를 V011에 함께 추가했다(D-032-6).
  - 화면은 등록 폼을 열 때 요청 키를 만들고(브라우저 `crypto.randomUUID`) 재전송 때 같은 키를 보낸다.
  - 같은 키가 다시 오면 새로 만들지 않고 처음 만든 대상을 돌려준다. 다른 사용자가 같은 키를 쓰면 409.
  - 수정·비활성화는 `expectedRevision`으로 막고 요청 키는 감사 로그(`audit_logs.request_key`)에 남긴다.
  - 기획안 §5.1 자산 중복 기준 검사(409)는 이와 별도로 구현한다.
- 영향 범위: V011 migration, 자산·제품 등록 API·Mapper, 데이터 사전·DB 명세
- 검증: 자산은 개발자 확인 완료(2026-12-01, WP-02-02 검증 목록 A1~A3·D8·D9·D9-1·G6). 제품은 WP-02-03 구현 후 개발자 수행(NOT_RUN)
- 롤백: 코드 되돌림. V011 적용 후에는 새 migration으로 컬럼 제거
- 결정자: 박소명

## D-028 자산 수집 연결 정보(UI-03 F10~F13) 구현 시점

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 지시)
- 관련: UI-03-F10 프로필 참조, F11 호스트 공개 지문, F12 검증일, F13 허가 기록, V002 `asset_endpoints`(`credential_ref`, `identity_fingerprint`, `identity_verified_at/by`, `authorization_ref`), DEV-04, T-07, T-08
- 대안:
  1. DEV-02에서 입력·저장(형식 검사)만 하고 실제 대조는 DEV-04
  2. DEV-04로 미룸
- 결정: 2안. WP-02-02의 UI-03에는 F10~F13을 두지 않는다. DEV-04(수집기 SSH 어댑터)에서 입력·검증과 함께 구현한다.
  - WP-02-02는 자산과 접속 정보(수집 방식, 포트, 구역)만 저장한다. 위 컬럼은 NULL로 둔다.
  - 그동안 실제(REAL) 수집은 허가 기록·검증된 신원이 없어 `CONFIG_REQUIRED`다(설계 계약 그대로).
  - 엑셀 자산 양식(WP-02-04)에도 F10~F13 열을 넣지 않고 DEV-04에서 추가한다.
- 영향 범위: WP-02-02 UI-03 화면·API, WP-02-04 자산 양식, DEV-04
- 검증: DEV-04 구현 후 개발자 수행(NOT_RUN)
- 롤백: 해당 없음(구현 시점 결정)
- 결정자: 박소명

## D-029 WP-02-02 수집·엑셀 버튼 범위

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인)
- 관련: UI-02-A02 엑셀 양식, A03 업로드, A04 내보내기, A05 선택 수집, UI-03-A03 연결 시험, A04 즉시 수집, DEV-03, WP-02-04, D-024-11
- 대안:
  1. WP-02-02에서는 비활성 "준비 중"으로 표시하고 해당 WP에서 연결
  2. 수집 버튼은 지금 작업 접수(`scan_jobs` INSERT)까지 구현
- 결정: 1안. 위 버튼은 화면에 두되 비활성 "준비 중"으로 표시한다(메뉴의 "준비 중"과 같은 방식). 수집 버튼은 DEV-03 작업 큐 구현 때, 엑셀 버튼은 WP-02-04에서 연결한다.
- 영향 범위: WP-02-02 UI-02·UI-03 화면
- 검증: WP-02-02 개발자 검증 목록에 비활성 표시 확인 포함
- 롤백: 해당 WP에서 버튼 연결
- 결정자: 박소명

## D-030 제품 초기 데이터

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인). 목록은 WP-02-03 착수 때 초안을 만들어 별도 승인을 받는다.
- 관련: D-011-5, 작업지시서 v1.6 WP-02-03 산출물 "승인된 제품 초기 데이터", 기획안 v0.4 §5.2, UI-16, V002 `software_products`·`product_aliases`
- 대안:
  1. 기획안 v0.4 §5.2 첫 대상(OS 기본 보안 도구, Java/JDK, Tomcat, Node.js, Python, Apache httpd, nginx)으로 목록 초안을 만들고 승인 후 새 migration으로 넣는다
  2. 초기 데이터 없이 UI-16·엑셀로 직접 등록
- 결정: 1안. 초안(정규명·공급사·분류·비교 체계·지원 상태·별칭)은 WP-02-03에서 만들고, 사용자 승인 후 새 migration으로 넣는다. 승인 전에는 넣지 않는다.
  - 목록에 보이는 것과 실제 탐지 지원은 구분한다(기획안 §5.2). 지원 상태로 표시한다.
- 영향 범위: WP-02-03, 새 migration, 데이터 사전
- 검증: 개발자 migration 적용 후 확인(NOT_RUN)
- 롤백: 적용 전 초안 수정. 적용 후에는 새 migration(참조가 없을 때만)
- 결정자: 박소명

## D-031 제품 별칭 처리

- 날짜: 2026-12-01
- 상태: 결정 (2026-12-01 사용자 승인). 구현은 WP-02-03.
- 관련: UI-16-A01·A02, V002 `product_aliases`(`approved_flag`, `mapping_revision`, 유일 `(scheme, lower(alias))`), V008(웹 INSERT·UPDATE만, DELETE 없음), D-023
- 대안:
  1. 관리자가 등록하면 바로 승인, 삭제 대신 사용 중지·이동
  2. 등록과 승인을 두 단계로 분리
- 결정: 1안. UI-16 등록·수정은 ADMIN만 하므로 등록 시 `approved_flag=true`, `approved_at/by`를 함께 기록한다.
  - 별칭 제거는 사용 중지(`approved_flag=false`, 행 보존)로 한다. 같은 출처·별칭은 유일하므로 사용 중지한 별칭을 다시 쓰려면 재승인하거나 다른 제품으로 이동한다.
  - 다른 제품으로 이동은 `product_id` 변경과 `mapping_revision` 증가로 하고 감사에 이전·이후 제품을 남긴다. 임의 제품 병합은 하지 않는다.
- 영향 범위: WP-02-03 제품·별칭 API·화면
- 검증: WP-02-03 구현 후 개발자 수행(NOT_RUN)
- 롤백: 코드 되돌림(DB 변경 없음)
- 결정자: 박소명

## D-032 WP-02-02 자산 화면 구현 방침

- 날짜: 2026-12-01
- 상태: 구현 기록. 2026-12-01 사용자 검토: 2번(중복 기준) 승인, 4번(등록 시 활성 여부)·5번(접속 정보 변경) 사용자 지시로 변경. 나머지는 AI 설계 선택
- 관련: DEV-02 WP-02-02, UI-02, UI-03, FR-001, FR-017, T-34, D-023, D-024, D-027~D-029, V002, V008, V011
- 내용:
  1. 권한: 조회(목록·상세)는 VIEWER 이상, 등록·수정·비활성화·노출 근거 기록은 OPERATOR 이상. 서비스 메서드의 `@PreAuthorize("hasRole(...)")`로 검사한다(`@EnableMethodSecurity`, 역할 포함 관계 자동 적용, D-024-2). 등록 화면(`/assets/new`)도 OPERATOR. 조회자는 상세를 읽기 전용으로 본다(UI-03 권한 "작업자"는 변경 권한으로 해석). 메서드 보안 거부는 API 예외 처리기가 다시 던져 Spring Security가 403과 권한 거부 감사를 남긴다.
  2. 자산 중복(기획안 §5.1): 활성 자산 중 환경·구역·정규화 주소·포트가 같으면 409 `DUPLICATE_RESOURCE`(새 오류 코드, D-013-6의 409 구분에 추가). 구역이 없으면 구역 없는 자산끼리 비교한다. 두 테이블에 걸친 기준이라 DB 유일 제약 대신 같은 기준 키를 트랜잭션 advisory lock(`pg_advisory_xact_lock`)으로 직렬화한 뒤 확인한다. 비활성 자산은 비교하지 않으며, 다시 활성화할 때 확인한다.
  3. 주소 정규화: 앞뒤 공백 제거·소문자, IPv4는 앞자리 0 금지(8진수 해석 차이 방지), IPv6는 JDK `InetAddress.ofLiteral`로 해석한 뒤 RFC 5952 압축 표기(예: `2001:db8::10`)로 저장(DNS 조회 없음, zone·포트 거부), 그 밖은 호스트 이름 형식(라벨 1~63자). 숫자와 점만 있는 값은 IPv4 오류로 본다. 구역 코드는 대문자로 바꾼다.
  4. 활성 여부(F06)는 등록 때 정한다(2026-12-01 사용자 지시). 비활성으로 등록하면 사유가 필요하고 등록 시각이 비활성 시각이 되며, 중복 확인은 하지 않는다(다시 활성화할 때 확인). 이를 위해 V011에서 `p27_web`에 `assets.active`, `deactivated_at`, `deactivated_reason` INSERT 권한을 추가했다(V008은 새 자산이 항상 활성으로 시작하도록 뺐던 권한). 상세에서도 바꿀 수 있다.
  5. endpoint: 자산마다 활성 endpoint 1개. 접속 정보(수집 방식·포트·구역)가 바뀌면 같은 행을 고치고(revision 증가), 변경 전후 값을 감사 로그 `ENDPOINT_UPDATE`에 남긴다(2026-12-01 사용자 지시: 관리자가 바꾼 것이므로 비활성 행을 남기지 않고 수정, 이력은 관리자 로그). OS군이 바뀌면 프로토콜 호환 제약 때문에 같은 트랜잭션 안에서 endpoint를 잠시 비활성으로 둔 뒤 자산 OS군을 바꾸고 endpoint를 고쳐 다시 활성으로 둔다(밖에서는 보이지 않음). 포트를 비우면 SSH 22, WinRM HTTPS 5986.
  6. 노출 근거(F14): `exposure_evidence`에 관리자 기록(`ADMIN_CLAIM`)으로 추가만 한다. 확인일은 날짜(Asia/Seoul 0시)로 받으며 2000-01-01~오늘. 현재 상태는 유형별 최신 1건을 따로 조회해 보이고(이력 상한과 무관), 이력은 최근 20건을 보이며 더 있으면 잘렸다고 표시한다. 중복 기록 방지를 위해 V011에 `request_key`를 함께 추가했다(D-027 원칙).
  7. 진행 중 수집 작업: 웹은 `scan_jobs` UPDATE 권한이 없어(V008) 취소 요청을 할 수 없다. 진행 중 작업이 있으면 비활성화와 주소·수집 방식·포트·OS군 변경을 409 `STATE_CONFLICT`로 거부한다(구역만 바꾸는 것은 허용). 주소는 독립 검토 지적으로 추가(실행 중 주소가 바뀌면 이전 호스트 결과가 새 주소 자산에 기록될 수 있음). 취소 요청과 "비활성 후 신규 작업 거부"는 DEV-03 작업 큐 구현 때 추가한다(D-029로 지금은 작업이 생기지 않음).
  8. 목록: 수집 상태(F07)는 `latest_os.last_run_id`의 실행 결과(`scan_runs.outcome`), 없으면 미수집(NEVER). 마지막 성공 기간(F08)은 48시간 이내(설계서 §5 신선도 후보)·7일 이내·7일 넘음·성공 이력 없음. 정렬은 고정 키 8개와 id tie-break, 페이지 크기 20/50/100(기본 50). 활성 필터 기본은 전체.
  9. 감사: 등록·수정·비활성화·endpoint 생성/변경·노출 기록을 업무와 같은 트랜잭션에 남긴다. 주소가 바뀌면 이전·이후 주소를 남긴다(FR-001 IP 변경 이력). 409 거부(revision 충돌, 중복, 요청 키 재사용, 상태 충돌)는 별도 트랜잭션으로 FAILURE를 남긴다. 400 입력 오류는 남기지 않는다. 거부 감사가 커넥션을 하나 더 쓰므로 웹 커넥션 풀을 5에서 10으로 늘렸다(2026-12-01 사용자 지시, 개발 기본값).
  10. 화면: 데이터는 스크립트가 API로 읽는다. 코드 표시 이름은 서버 한 곳(`AssetLabels`)에서 JSP 숨은 목록으로 내보내 스크립트가 읽는다(인라인 스크립트 금지). 상세로 갈 때 목록 검색 조건을 `back` 쿼리로 넘겨 돌아올 때 복원한다(같은 `/assets` 경로 뒤의 쿼리만 허용).
  11. 알려진 제한(독립 검토, 2026-12-01 유지 결정):
     - 같은 사용자가 같은 요청 키로 다른 내용을 보내도 처음 만든 자산을 돌려준다(D-027 범위). 화면은 내용이 바뀌면 키를 새로 만든다.
     - 수집 상태는 `latest_os.last_run_id`의 실행이 끝나지 않았으면 미수집(NEVER)으로 보인다. DEV-03에서 `last_run_id` 갱신 시점과 함께 다시 확인한다.
- 영향 범위: persistence `asset` 패키지(AssetMapper), web `asset`·`api.asset`·`AssetPageController`, JSP `assets/*`, JS `pages/asset-*.js`·`core/format.js`·`core/code-labels.js`, `app.css`, `ErrorCode`, `SecurityConfiguration`, `ApiExceptionHandler`, V011, 공통 `core/dom.js`(문서 안 링크 허용)·`core/api.js`(요청 키 대체 생성), `application.properties`(커넥션 풀)
- 검증: VERIFIED (2026-12-01 개발자 확인, `Doc/CheckList/Project202701_WP-02-02_개발자검증목록.md` A~G·I절 통과). 역할별 권한 시험은 메뉴 구현 완료 후 전체 화면 일괄 시험(사용자 결정)
- 롤백: 코드 되돌림. V011 적용 후에는 새 migration으로 컬럼 제거
- 결정자: Claude Code(구현 선택), 사용자 검토 대기

## D-033 침해예방 취약점 관리(sub01) 병행 진행과 기존 계획 충돌 정리

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 지시: 기존 프로젝트를 두고 메뉴를 숨긴 채 sub01 진행, 코드·DB 충돌은 sub01 기준으로 정리. 1·2번 방식은 사용자 선택)
- 관련: `Doc/설계/sub01/침해예방_취약점_관리_화면설계서_작업지시서_통합_v1.0.md` §1.2·§2.3·§2.4·§6.1·§6.3, D-024-11, D-032
- 충돌 내용: 기존 계획(v1.4/v0.4)의 자산·제품 사전·설치 제품·엑셀 가져오기 테이블과 자산 API(`/api/v1/assets`)가 sub01의 같은 개념과 구조·코드 값·경로가 다르다. 기존 메뉴는 미구현 화면을 "준비 중"으로 모두 보이지만(D-024-11) sub01은 구현된 단계의 메뉴만 노출한다(빈 메뉴 금지).
- 대안(DB):
  1. sub01 테이블을 새로 만들고 겹치는 기존 테이블은 그대로 두되 사용하지 않음
  2. 기존 테이블을 sub01 구조로 변경해 재사용
  3. 기존 도메인 테이블(V002~V007) 삭제 후 sub01 테이블 생성
- 결정:
  1. DB: 1안. 기존 V001~V011과 기존 DB는 바꾸지 않는다. 겹치는 기존 테이블(`assets`, `software_products`, `product_aliases`, `installations`, `import_batches`, `import_rows` 및 이에 연결된 V003~V007 테이블)은 sub01 기능에서 읽거나 쓰지 않는다. 지금 적용할 DB 변경은 없다.
     - (2026-12-02 D-038로 대체: 이전 계획 DB 없이 `project202701`을 새로 구성하고 이전 계획 migration은 `db/migration-legacy`에 보관) 2026-12-02 보완(사용자 지시): sub01은 기존과 다른 DB를 쓰므로 테이블 이름은 sub01 §6.1 그대로 쓴다(`asset`, `product_master`, `product_alias` 등). sub01 migration은 기존 V001~V011과 분리해 관리하고, sub01 DB에 필요한 공통 테이블(사용자·역할·감사·설정)도 그 안에 둔다. 위치·Flyway 설정·DB 이름과 계정은 sub01 DEV-00에서 정한다.
  2. 기존 자산 화면·API(WP-02-02): 코드는 남기고 경로만 막는다. `AssetPageController`, `AssetApiController`에 `@Profile("legacy-assets")`를 붙여 기본 실행에서는 등록되지 않는다(`/assets`, `/api/v1/assets`는 404). `/api/v1/assets`는 sub01이 쓴다. 서비스·Mapper·JSP·JS는 그대로 둔다.
  3. 메뉴: `NavItem`에 메뉴 묶음(`VULN`/`ON_HOLD`)을 두고 기존 계획 항목은 모두 `ON_HOLD`로 표시하지 않는다. sub01 메뉴는 구현된 화면만 `VULN`으로 추가한다(DEV-01에서 공지 메뉴부터). 메뉴가 없으면 "사용할 수 있는 메뉴가 아직 없습니다"를 보인다.
  4. 첫 화면: `/`(홈)를 계속 쓰고 안내 문구만 바꾼다. 점검 현황(SCR-01, DEV-06)이 구현되면 그 화면으로 이동하도록 바꾼다.
  5. 헤더의 데이터 모드(MOCK/REAL) 표시는 sub01에 없는 개념이라 숨긴다. 설정(`app.display.data-mode`)과 값은 남긴다. 실행 환경 표시는 유지한다.
  6. 그대로 같이 쓰는 것: 인증·세션·잠금·CSRF·보안 헤더, 역할(ADMIN/OPERATOR/VIEWER, 상하 관계 D-023. sub01 §2.2 "기존 인증/인가 체계 사용"에 따라 AUDITOR도 유지), 감사 로그, 설정, 공통 오류·목록 응답 형식, 요청 키·revision 방식, 공통 JS·레이아웃·CSS. sub01 §6.3은 "기존 프로젝트 URL·응답 규칙 우선"이므로 응답 형식(`{data, requestId}` 대신 기존 형식)과 입력 오류 상태 코드(422 대신 기존 400 `VALIDATION_ERROR`)는 기존 규칙을 따른다. 화면 색상도 sub01 §2.1 "기존 디자인 시스템 우선"에 따라 기존 CSS를 쓴다.
- 영향 범위: web `layout/NavItem`·`LayoutModelAdvice`·`AppDisplayProperties`(주석), `controller/AssetPageController`, `api/asset/AssetApiController`, `controller/HomeController`(주석), JSP `layout/app-top.jspf`·`index.jsp`, `app.css`(빈 메뉴 안내)
- 검증: VERIFIED (2026-12-02 개발자 확인, sub01 DEV-00 검증 목록 E4~E7: 빈 메뉴 안내, 데이터 모드 배지 없음, `/assets`·`GET /api/v1/assets` 404)
- 롤백: 코드 되돌림(DB 변경 없음). 기존 자산 화면만 다시 쓰려면 `legacy-assets` 프로필을 켠다(sub01 자산 API를 만든 뒤에는 경로가 겹치므로 기존 경로를 먼저 바꾼다)
- 결정자: 박소명(방향·1·2번), Claude Code(3~6번 세부)

## D-034 지침(CLAUDE.md·AGENTS.md v1.7) sub01 반영

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 지시: 겹치는 부분은 sub01에 맞춤. 테스트 범위는 사용자 선택 "단위 테스트 작성만 AI")
- 관련: sub01 §1.2·§1.3·§2·§4~§8, CLAUDE.md §0~§13, D-033
- 백업: `CLAUDE_20261202.md`, `AGENTS_20261202.md`(v1.6 원문), `Doc/261202/docs/decisions-claude_20261202.md`(이 파일의 변경 전 사본, 개발자가 옮김)
- 결정:
  1. 현행 개발 대상·기준 문서를 sub01로 바꾼다(§1, §2.1). 이전 계획 문서와 v1.6 지침은 보류 참고로 둔다.
  2. 충돌 처리(§2.2): sub01과 겹치면 sub01을 따른다. sub01이 기존 우선으로 정한 항목(기술 스택, URL·응답 규칙, 디자인 시스템, 패키지·폴더 구조, 인증·인가 체계)은 기존을 따른다.
  3. (2026-12-02 D-043으로 변경: AI가 단위 테스트를 실행해 결과를 보고) 테스트(§0, §6.2, §10, §11): AI는 기능별 JUnit 단위 테스트(`src/test`)를 작성한다. 모든 테스트 실행과 결과 확인은 개발자가 한다. 통합 테스트 모듈·DB/앱 기동 테스트·E2E 스크립트·CI 설정은 AI가 만들지 않는다. hookify `block-test-sources`는 `integration-tests`만 막도록 바꿨고 `block-test-build-run`(test·package 등 Maven 실행, 앱 기동, psql·flyway)은 그대로 둔다.
  4. (대체: D-056, db-dev 삭제) db-dev(§8, §13.2): sub01 §8.3에 맞춰 승인된 개발 DB의 스키마·메타데이터 읽기 조회와 migration 검토를 허용한다. 업무 데이터 조회·DML·DDL·migration 실행·운영 DB 접근은 금지한다.
  5. 불변 제약(§4): sub01 기준으로 바꿨다(웹·서버의 대상 접속 금지, 읽기 전용 오프라인 수집기, 공통 입력 서비스, 스냅샷 기반 판별·자동값 불변, 추정 금지·UNKNOWN, DB 원본, 공지 원본·운영 정보 외부 반출 금지). 이전 계획의 원격 수집·A/M/E·작업 큐 제약은 백업 지침에 남긴다.
  6. 단계(§5)·도구(§13.5): sub01 DEV-00~09 표로 바꿨다. 메뉴는 구현된 단계 화면만 노출한다.
  7. ID 규칙(§6.1): 작업 DEV-xx(세분 DEV-xx-yy), 화면 SCR-xx, 시험 TC-xx. 이전 계획 ID는 "구"를 붙인다(예: 구 WP-02-02). 결정 번호는 D-035부터 이어 쓴다. 검증 목록은 `Doc/CheckList/Project202701_sub01_DEV-xx_개발자검증목록.md`.
  8. 구조(§7): sub01 영역은 기존 모듈의 영역별 패키지(`com.security.web.advisory` 등), JSP `WEB-INF/jsp/vuln/<영역>/`, 스크립트 `static/js/pages/vuln/`, 오프라인 수집기는 루트 `collectors/`. sub01 §7.1의 `docs/`는 `Doc/` 아래 기존 위치로 대응한다.
  9. 승인 게이트(§3.3): POI는 sub01 DEV-01 전, JSON Schema 검증 방법은 DEV-07 전. MINA SSHD·WinRM과 Java `collector` 모듈은 이전 계획 전용(sub01 V2.1 전 사용 안 함).
  10. 이전 결정의 sub01 적용 범위:

| 구분 | 결정 | sub01 적용 |
|---|---|---|
| 빌드·모듈·의존성 | D-001~D-010, D-013, D-014 | 그대로 적용 |
| DB 계정·물리 설계 기본 | D-008, D-011, D-016 | 원칙(역할 분리, UUID, timestamptz, 제약 방식)만 참고. sub01 DB 세부는 DEV-00에서 다시 정함 |
| 공통 오류·권한·감사 | D-017, D-019~D-024, D-027 | 그대로 적용(D-024-11 메뉴는 D-033으로 대체) |
| 이전 계획 업무 | D-012, D-015, D-018, D-028~D-032 | 보류. sub01에 적용하지 않음 |
| 비밀번호 변경 | D-025 | 공통 인증 기능으로 유지. 구현 시점은 sub01 계정 관리 범위를 정할 때 다시 정함 |

- 영향 범위: `CLAUDE.md`, `AGENTS.md`(동일 내용), `.claude/hookify.block-test-sources.local.md`, 이 파일
- 검증: 문서 변경(실행 검증 없음). `CLAUDE.md`와 `AGENTS.md` 동일 확인
- 롤백: 백업 파일로 되돌림. hookify 패턴을 `(src[/\\]test[/\\])|(integration-tests[/\\])`로 되돌림
- 결정자: 박소명(방향·테스트 범위·테이블 이름), Claude Code(세부 문구)

## D-035 sub01 DB 구성과 공지 원본 Git 제외

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 지시: 공지는 Git에 올리지 않는다, DB 이름은 기존 이름의 202701을 202702로, 기존과 충돌하지 않는 나머지는 기존과 동일)
- 관련: D-008, D-016-3, D-033, D-034, sub01 §6.1·§6.2·§7.1·§7.3, SCR-02
- 결정:
  1. (2026-12-02 D-041로 대체: 공지 원본을 다시 Git이 추적한다) 공지 원본: `.gitignore`에 `/Doc/취약점 양식/`을 추가했다. 이미 추적 중인 5개 파일은 개발자가 인덱스에서 빼고(`git rm -r --cached "Doc/취약점 양식"`) 커밋한다. 이 파일들은 커밋 `a9c9d9d`로 원격(`origin/main`, `origin/sm`)에 이미 올라가 있으므로 원격 이력 처리(이력 재작성·강제 푸시 여부)는 개발자가 판단한다. 로컬 파일은 내부 승인 경로의 자료로만 쓴다.
  2. (D-038로 대체: DB 이름 `project202701`) DB 이름: `project202702`. 서버, 업무 스키마 `app`, DB 시간대 UTC, PUBLIC 권한 회수, 역할별 `search_path`는 기존(D-008, `Doc/261202/DB/sql/00_bootstrap.sql`)과 같게 한다.
  3. 계정: (2026-12-02 D-037로 변경: sub01 전용 계정 `p2702_migration`·`p2702_web`을 새로 만든다) 처음 결정은 기존 `p27_migration`·`p27_web`을 재사용하고 `p27_collector`에는 권한을 주지 않는 것이었다.
  4. (D-038로 대체: `db/migration`에 V001부터, 이전 계획 migration은 `db/migration-legacy`) migration: 기존 db-migration 모듈과 Flyway 설정(이력 테이블 스키마 `app`, clean 금지, 적용 시 검증)을 그대로 쓰고 파일 위치만 `classpath:db/migration-vuln`으로 분리한다. 번호는 V001부터 새로 시작한다. 공통 테이블(사용자·역할·사용자 역할·설정·감사·로그인 잠금)과 함수·권한은 기존 V001·V008·V009·V010과 같은 구조로 만든다. sub01 DB에서 실행할 때 위치를 고르는 방법은 DEV-00에서 정한다.
  5. 업로드 한도: 공지 XLSX 파일 크기는 sub01 제안값 20MB(SCR-02. 기존 10 MiB와 겹치므로 D-034-2에 따라 sub01), 행 수 한도는 sub01에 없으므로 기존 5000행(D-016-3).
  6. sub01 코드 값 enum: `com.security.common.code.vuln` 패키지에 둔다. 기존 `AssetEnvironment`·`Criticality` 등과 이름이 같아도 패키지로 구분된다(D-034-8 영역별 패키지).
  7. 계정·설정 화면: sub01에 없으므로 기존 계획(구 UI-20 범위)과 같게 둔다. 구현 시점은 sub01 단계와 별도로 정한다.
- 영향 범위: `.gitignore`, `CLAUDE.md`·`AGENTS.md` §8.2, 이 파일. DEV-00 산출물: `project202702` 초기 구성 SQL(기존 `00_bootstrap.sql`에서 역할 생성 제외), DB 환경 명세 추가, db-migration 위치 설정, 공통 테이블 migration
- 검증: VERIFIED (2026-12-02, DEV-00 검증 목록. 2~4번은 D-038 기준으로 대체되어 확인)
- 롤백: `.gitignore` 줄 삭제. DB 구성은 생성 전이므로 문서만 수정
- 결정자: 박소명(1~4, 7), Claude Code(5·6은 D-034 규칙 적용)

## D-036 sub01 DEV-00: DB 구성과 migration 묶음 분리 구현

- 날짜: 2026-12-02
- 상태: 일부 대체 (D-038: 1·2·5번 대체, 프로필 `vuln`과 대상 DB 확인 장치 제거, 7번 패턴은 `migration-legacy`로 변경). 3·4·6·8번은 유지(파일 위치·계정 이름만 D-038 기준)
- 관련: sub01 DEV-00, D-005, D-008, D-017, D-035
- 내용:
  1. migration 묶음: `db-migration/src/main/resources/db/migration-vuln`, 프로필 `vuln`(`application-vuln.properties`)에서 `spring.flyway.locations`만 바꾼다. 접속 환경변수와 나머지 Flyway 설정(스키마 `app`, clean 금지, 적용 시 검증, 스키마 자동 생성 안 함)은 공통이다.
  2. 대상 DB 확인(AI 선택): `app.migration.expected-database`(기본 `project202701`, 프로필 `vuln`은 `project202702`)와 접속 DB의 `current_database()`가 다르면 아무것도 적용하지 않고 실패한다(`MigrationTargetGuard`, Boot `FlywayMigrationStrategy`). 프로필을 빠뜨리거나 URL을 잘못 주면 기존 V001~V011과 sub01 테이블이 한 DB에 섞이고 Flyway 이력이 어긋나 되돌리기 어렵기 때문이다. 기존 DB 실행에도 적용된다(기존 동작 변화: 접속 DB가 `project202701`이 아니면 실패).
  3. V001: 기존 V001+V009+V010 적용 결과와 같은 구조를 한 파일로 만든다(함수는 정의할 때 `search_path` 고정, `users`에 로그인 잠금 컬럼 포함). `roles` 설명만 sub01 §2.2 문구로 바꿨다.
  4. V002: 기존 V008 2.1절(사용자·설정·감사)과 V010에서 웹 계정에 준 권한과 같고 대상 계정은 `p2702_web`이다(D-037). 수집기 계정은 없다(D-035-3).
  5. 초기 구성 SQL(`Doc/DB/sql/00_bootstrap.sql`)은 기존 초기 구성처럼 계정(`p2702_migration`, `p2702_web`)을 만들고 비밀번호를 입력받은 뒤 DB·스키마를 만든다(D-037). 관리자 계정 SQL(`01_admin_user.sql`)은 기존과 같고 대상 DB만 다르다.
  6. 문서: `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`, `Doc/DB/Project202701_sub01_DB_데이터사전.md`, migration 문서용 사본(`Doc/DB/sql/V001`, `V002`), `Doc/CheckList/Project202701_sub01_DEV-00_개발자검증목록.md`.
  7. hookify `warn-edit-migration`이 `db/migration-vuln`도 대상으로 하도록 패턴을 넓혔다.
  8. 단위 테스트: 작성하지 않았다. 대상 DB 확인은 DB 접속에 묶인 설정 코드이고 db-migration 모듈에 테스트 의존성이 없다(추가하려면 의존성 승인 필요). 개발자 검증 목록 C1·C5로 확인한다.
- 영향 범위: db-migration(`MigrationApplication` 주석, `MigrationTargetGuard`, `MigrationTargetProperties`, `application.properties`, `application-vuln.properties`, `db/migration-vuln/V001~V002`), web `application.properties`(주석), `Doc/DB`, `Doc/CheckList`, `.claude/hookify.warn-edit-migration.local.md`
- 검증: VERIFIED (2026-12-02 개발자 확인, `Doc/CheckList/Project202701_sub01_DEV-00_개발자검증목록.md` A~E절 통과. 3·4·6·8번 기준. 1·2·5번은 D-038로 대체)
- 롤백: 적용 전에는 파일 삭제. 적용 후에는 `DROP DATABASE project202702`(환경 명세 8절) 후 다시 구성. 대상 DB 확인을 빼려면 `MigrationTargetGuard` 삭제
- 결정자: 박소명(D-035 방향), Claude Code(세부 구현)

## D-037 sub01 DB 전용 계정 새로 만들기

- 날짜: 2026-12-02
- 상태: 대체 (D-038. 사용자가 선택을 정정함: DB 이름도 기존 이름으로 두고 처음부터 새로 만드는 것이 원래 의도)
- 관련: D-008, D-035-3(대체), D-036-4·5
- 충돌 내용: PostgreSQL 계정 이름은 서버 전체에서 하나뿐이라 같은 서버에 `p27_*`를 새로 만들 수 없다.
- 대안:
  1. DB `project202702` 유지, 계정 `p2702_migration`·`p2702_web` 새로 생성
  2. DB·계정 이름을 기존(`project202701`, `p27_*`)으로 쓰고 기존 DB·계정을 삭제한 뒤 새로 생성
  3. 계정 이름 `p27_*`로 다른 DB 서버에 생성
- 결정: 1안. 초기 구성 스크립트가 두 계정을 만들고 비밀번호를 입력받는다(기존 초기 구성과 같은 속성: `NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS`). DB 소유자·`app` 스키마 소유자는 `p2702_migration`, 웹은 `p2702_web`. 수집기 계정은 만들지 않는다. 두 DB 계정은 서로 다른 DB에 접속할 수 없다(각 DB에서 PUBLIC CONNECT 회수).
- 영향 범위: `Doc/DB/sql/00_bootstrap.sql`·`01_admin_user.sql`, `db/migration-vuln/V002`(대상 계정), sub01 DB 환경 명세·데이터 사전·DEV-00 검증 목록, `CLAUDE.md`·`AGENTS.md` §8.2, web `application.properties`(주석)
- 검증: N/A (D-038로 대체되어 적용하지 않음)
- 롤백: 적용 전에는 문서 수정. 적용 후에는 환경 명세 8절 정리(DB와 `p2702_*` 계정 삭제) 후 다시 구성
- 결정자: 박소명

## D-038 이전 계획 DB 없이 개발 DB를 새로 구성

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 지시: 기존 DB가 없는 것처럼 아예 새로 만드는 SQL. DB 이름은 그대로 `project202701`)
- 관련: D-008, D-033-1, D-035-2~4(대체), D-036(일부 대체), D-037(대체), CLAUDE.md §8.2
- 충돌 내용: 같은 이름의 DB·계정을 새로 만들려면 이전 계획 DB(`project202701`)와 계정(`p27_*`)이 없어야 한다. 이전 계획 migration V001~V011은 이미 그 DB에 적용된 파일이다.
- 결정:
  1. DB `project202701`, 스키마 `app`, 계정 `p27_migration`(DB·스키마 소유자)·`p27_web`(웹)을 초기 구성 스크립트로 새로 만든다. 속성·시간대·PUBLIC 권한 회수는 D-008과 같다. 수집기 계정(`p27_collector`)은 sub01에 필요 없어 만들지 않는다.
  2. 같은 서버에 이전 계획 DB·계정이 남아 있으면 개발자가 필요한 백업 후 정리한 뒤 구성한다(환경 명세 4.1·8절). AI는 정리·삭제를 실행하지 않는다.
  3. migration: sub01 V001(공통 테이블)·V002(웹 권한)를 기본 위치 `db/migration`에 둔다. 이전 계획 V001~V011은 `db/migration-legacy`로 옮겨 보관만 한다(Flyway 위치 밖이라 적용되지 않음, 수정 금지). 적용된 migration 수정·삭제 금지(CLAUDE.md §8.2)는 그 파일이 적용된 DB를 계속 쓸 때의 규칙이며, 이번에는 DB를 새로 만들기 때문에 이동했다. 원본은 Git 이력과 `Doc/261202/DB/sql` 사본에도 있다.
  4. 프로필 `vuln`, `application-vuln.properties`, 대상 DB 확인 장치(`MigrationTargetGuard`, `MigrationTargetProperties`)는 DB가 하나가 되어 필요 없으므로 지웠다. 이전 계획 DB에 잘못 실행하면 Flyway 검증(checksum 불일치)이 중단한다.
  5. 이전 계획의 자산 화면(`legacy-assets` 프로필)은 새 DB에 해당 테이블이 없어 쓸 수 없다. 코드는 D-033대로 남긴다.
- 영향 범위: `Doc/DB/sql/00_bootstrap.sql`·`01_admin_user.sql`·`V001`·`V002` 사본, db-migration(`db/migration`, `db/migration-legacy`, `application.properties`, `MigrationApplication` 주석), sub01 DB 환경 명세·데이터 사전·DEV-00 검증 목록, `CLAUDE.md`·`AGENTS.md` §8.2, web `application.properties`(주석), `.claude/hookify.warn-edit-migration.local.md`(`migration-legacy` 포함)
- 검증: VERIFIED (2026-12-02 개발자 확인, `Doc/CheckList/Project202701_sub01_DEV-00_개발자검증목록.md` A~E절 통과)
- 롤백: 적용 전에는 파일 되돌림(Git). 적용 후에는 환경 명세 8절 정리 후 다시 구성
- 결정자: 박소명

## D-039 sub01 DEV-01 착수 결정 (POI, 원본 저장소, 중복 업로드, 권한, 작업 분할)

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 승인. 2·3번은 같은 날 사용자 지시로 보완)
- 관련: sub01 DEV-01, SCR-02·03·06, §4.1·§4.4·§6.2, TC-01~03, CLAUDE.md §3.3, D-027, D-035-5
- 결정:
  1. Apache POI: `org.apache.poi:poi-ooxml:6.0.0`(2026-10-22, Apache 2.0, Java 17 이상). 버전은 루트 pom `dependencyManagement`, 선언은 web 모듈. 6.0.0의 ZIP·XLSX 처리 보안 수정(압축 폭탄 검사, 중복 ZIP 항목 검증, 신뢰할 수 없는 항목 크기로 미리 큰 메모리를 잡지 않음 등)을 이유로 5.5.1보다 우선했다. 실제 전이 의존성 버전(Spring Boot 관리 버전과의 조정 포함)은 승인 후 개발자 `dependency:tree`로 확인해 `dependency-lock.md`에 기록한다.
  2. 원본 저장소: 서버 로컬 폴더. 웹 공개 경로 밖, 파일명은 서버가 만들고(UUID), DB에는 저장 키와 SHA-256만 둔다. 저장 위치는 **시스템 관리 화면에서 관리자가 바꿀 수 있어야 한다**(사용자 지시). 값은 `app_settings`(`storage.root-path`)에 두고 변경은 revision 확인과 감사를 거친다. sub01에도 시스템 관리 화면을 둔다(사용자 지시). DEV-01-01에서 관리자 전용 시스템 설정 화면(`/admin/settings`)을 저장 위치 항목부터 만든다.
     - 처음 값이 없으면 기동은 정상으로 하고 업로드만 막는다("저장 위치가 설정되지 않았습니다").
     - 업로드마다 그때의 저장 위치를 함께 기록한다. 경로를 바꿔도 예전 파일은 원래 위치에서 읽으며 파일을 옮기지 않는다.
     - 경로 검증: 절대 경로, 실제 있는 폴더, 쓰기 확인(시험 파일 쓰기·삭제) 통과. 드라이브·파일시스템 루트와 웹 애플리케이션 배포 폴더 안은 거부.
  3. 중복 업로드: 같은 SHA-256과 같은 기준월이면 파일명과 관계없이 다시 적재하지 않고 `DUPLICATE` 이력을 남겨 원래 업로드로 안내한다(TC-03). 같은 파일인데 기준월이 다르면 경고 후 사용자 확인으로 진행한다. 실패한 업로드는 다시 올릴 수 있다. (파일명이 다를 때 경고하는 안은 사용자가 철회)
  4. 권한: 업로드·매핑·미리보기·확정 적재·다시 처리는 OPERATOR 이상, 업로드 이력 목록·상세는 VIEWER 이상, 원본 다운로드는 OPERATOR 이상(다운로드마다 감사).
  5. 작업 분할: DEV-01-01 업로드·분석(SCR-02), DEV-01-02 매핑·미리보기·확정 적재(SCR-03), DEV-01-03 업로드 이력(SCR-06). 단계마다 검증 목록을 만들고 확인 후 다음 단계로 넘어간다. 메뉴는 단계 완료 때 "공지" 묶음에 추가한다.
- 영향 범위: 루트·web POM, `dependency-lock.md`, web(advisory 영역), persistence, 새 migration(V003~), 메뉴, 설정 화면
- 검증: DEV-01-01·DEV-01-02 VERIFIED(2026-12-02). DEV-01-03 VERIFIED(2026-12-02, D-044). DEV-01 전체 완료
- 롤백: 단계별 코드·migration 되돌림(적용 전), 적용 후에는 새 migration
- 결정자: 박소명

## D-040 sub01 DEV-01-01 공지 업로드·시스템 설정 구현 방침

- 날짜: 2026-12-02
- 상태: 구현 기록 (IMPLEMENTED). D-039 범위 안의 세부와 AI 설계 선택. 1항(FAILED 파일 없음)·4항(저장된 결과 없는 수식)·10항(형식 검사 거부 감사)은 D-065로 보완
- 관련: sub01 DEV-01-01, SCR-02, §4.1·§4.4·§6.1·§6.2·§8.1, TC-01·TC-03·TC-15, D-027, D-035-5, D-039
- 내용:
  1. migration V003 `upload_batch`: 업로드 시도 1건 = 1행. 상태는 sub01 §4.4(RECEIVED, MAPPED, PREVIEWED, COMMITTED, FAILED, DUPLICATE). `DUPLICATE`만 원래 업로드를 가리키고 파일이 없다(CHECK). 같은 종류·SHA-256·기준월의 적재 대상(DUPLICATE·FAILED 제외)은 부분 유일 색인으로 하나만 둔다. 저장 위치는 업로드 당시 값을 `storage_root`에 함께 남긴다. 웹 계정에 DELETE 권한은 없다.
  2. 처리 순서(§6.2): 입력 검사 → 요청 키 재요청 확인(같은 사용자면 이전 결과, 다른 사용자면 409 `DUPLICATE_REQUEST`) → 저장 위치 확인(없거나 쓸 수 없으면 503 `STORAGE_UNAVAILABLE`, 새 오류 코드) → `tmp/`에 받으며 크기·SHA-256 계산(20MB에서 멈춤) → 파일 해시 잠금 후 중복 판단 → 새 업로드면 형식 검사·분석 → `advisory/YYYY/MM/<UUID>.xlsx`로 이동 → DB 기록·감사. 트랜잭션이 롤백되면 옮긴 파일을 지운다. 임시 파일은 어떤 경우에도 지운다. 요청 키와 파일 해시는 트랜잭션 advisory lock으로 직렬화한다.
  3. 같은 파일이 다른 기준월로만 있으면 409 `CONFIRMATION_REQUIRED`(새 오류 코드)와 fieldErrors(reportMonth, `SAME_FILE_OTHER_MONTH`, 기존 기준월 포함 문구)로 알리고, 화면이 확인 대화상자 후 `confirmOtherMonth=true`로 다시 보낸다. 이 409는 사용자에게 묻는 단계라 실패 감사를 남기지 않는다.
  4. XLSX 검사(`AdvisoryWorkbookInspector`): 파일 서명으로 OOXML 확인(OLE2는 EncryptionInfo가 있으면 암호 파일, 아니면 옛 XLS로 거부), 매크로 통합 문서·VBA 파트·서식 파일 거부, POI `ZipSecureFile` 한도(압축 비율 0.01, 항목 64MB, 항목 500개, JVM 전역), 시트 20개·시트당 값 있는 행 5,000(D-035-5)·물리 행 20,000·열 100 상한, 수식은 계산하지 않고 저장된 결과만 읽음. 파일은 읽기 전용으로 열고 저장하지 않는다(revert).
  5. 분석 결과(`sheet_summary`): 시트별 이름·숨김·값 있는 행 수·마지막 열 번호와 헤더 후보(위쪽 30행 중 값 2칸 이상, 표준 필드 별칭 일치 수 → 값 칸 수 → 위쪽 순, 최대 3개, 셀 50개·40자). 헤더 셀 값만 담고 본문 행은 담지 않는다. JSON이 200,000자를 넘으면 후보를 줄인다.
  6. 표준 필드(`AdvisoryField`)와 별칭은 sub01 §4.1 표 그대로다. 비교는 NFKC·공백 제거·소문자(`HeaderText`). DEV-01-02 매핑 자동 제안에도 쓴다.
  7. 기준월은 `YYYY-MM`, 2000-01부터 다음 달까지. 파일명에서 월을 찾아 채우는 것은 화면 편의 기능이며 연도는 사용자가 확인한다. 표시용 파일명은 경로를 버리고 255자·`.xlsx`·제어문자 없음으로 제한한다. 비고 500자.
  8. 시스템 설정(`/admin/settings`, API `/api/v1/admin/settings/storage`): 관리자 전용(URL 인가 `/admin/**`, `/api/v1/admin/**` + 서비스 메서드 보안). 값은 `app_settings.storage.root-path`(JSON 문자열, 실제 경로로 저장). 경로 검증: 절대 경로, 있는 폴더, 링크 해석 후 드라이브·파일시스템 루트 거부, 웹 애플리케이션 배포 폴더(펼쳐진 WAR일 때) 안 거부, 시험 파일 쓰기·삭제. 처음 저장은 expectedRevision 없이, 이후는 revision 확인(불일치 409, 실패 감사). 같은 값이면 revision을 올리지 않는다. 감사 `SETTING_UPDATE`에 변경 전·후 경로.
  9. 메뉴: "공지 > 공지 업로드"(작업자 이상), "관리 > 시스템 설정"(관리자). 이전 계획의 `SETTINGS` 항목을 sub01 시스템 관리로 사용한다.
  10. 감사: 업로드·중복 기록은 `IMPORT_UPLOAD`/`UPLOAD_BATCH`(새 대상 유형) 같은 트랜잭션. detail은 종류·기준월·상태·크기·시트 수·원래 업로드 ID만(파일명·공지 내용·저장 경로 없음). 400 입력 오류는 남기지 않는다.
  11. 업로드 설정: `spring.servlet.multipart.max-file-size=20MB`, `max-request-size=21MB`, `server.tomcat.max-swallow-size=25MB`(한도 초과 시 연결을 끊지 않고 413 응답). 공통 `core/api.js`가 FormData 본문을 그대로 보내도록 했다.
  12. 단위 테스트(AI 작성, 실행은 개발자): 입력 규칙·중복 판단, 표준 필드 별칭·정규화, XLSX 검사(테스트 안에서 가상 파일 생성), 파일 저장(해시·상한·저장 키·경로 이탈), 저장 위치 검증.
- 영향 범위: 루트·web POM, common(`ErrorCode`, `AuditObjectType`), persistence(`setting`, `advisory`), web(`advisory`, `setting`, `api.advisory`, `api.admin`, `controller`, `layout/NavItem`, `SecurityConfiguration`), JSP `vuln/advisory/import.jsp`·`admin/settings.jsp`, JS `pages/vuln/advisory-import.js`·`pages/admin-settings.js`·`core/api.js`, `app.css`, web `application.properties`, V003, 문서(데이터 사전, DB 명세, dependency-lock, 검증 목록)
- 검증: VERIFIED (2026-12-02 개발자 확인, `Doc/CheckList/Project202701_sub01_DEV-01-01_개발자검증목록.md` A~D절 통과, 단위 테스트 통과)
- 롤백: 코드 되돌림. V003 적용 후에는 새 migration. 저장 위치 폴더의 파일은 DB 기록과 함께 관리(직접 삭제 금지)
- 결정자: 박소명(D-039), Claude Code(세부 구현)

## D-041 공지 원본 XLSX Git 추적 (D-035-1 변경)

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 지시: "추적 걸어줘, 이거는 있어야 된다". 선택지 확인 후 Git 추적 선택)
- 관련: D-035-1(대체), sub01 §7.1·§7.3, CLAUDE.md §2.1·§4-7
- 경위: D-035-1로 `Doc/취약점 양식`을 Git에서 뺐다(개발자가 인덱스 제거 후 커밋 `b389fdb`). 이후 그 커밋을 되돌렸다가(`59a7751`) 다시 적용(`407b997`)하는 과정에서 Git이 추적 중이던 원본 5개를 작업 폴더에서도 지웠다. AI가 `59a7751`의 내용으로 작업 폴더에만 되살렸다(인덱스·커밋 변경 없음, 파일 내용은 열지 않음).
- 충돌 내용: sub01 §7.1은 공지 원본을 GitHub에 올리지 않도록 하고, §7.3은 Git에는 비식별 샘플만 두도록 한다. Git이 추적하면 push 때 원격 저장소에 올라간다.
- 대안: 1) Git 밖(저장소 밖 사본)에 보존 2) Git 추적 3) 저장소 안 무시 대상 폴더로 이동
- 결정: 2안. `.gitignore`의 `/Doc/취약점 양식/` 줄을 지웠다. 파일 등록(`git add`)과 커밋은 개발자가 한다(CLAUDE.md §0).
  - 유지하는 것: AI는 공지 원본 내용을 열지 않고 외부 AI 도구·외부 서비스로 보내지 않는다. 테스트 코드에는 원본을 쓰지 않고 가상 데이터를 만든다. 운영 자산·IP·계정 정보는 Git에 올리지 않는다.
  - 원격 저장소 공개 범위는 개발자가 관리한다(사내 승인 비공개 저장소 전제, CLAUDE.md §13.2 GitHub 행).
- 영향 범위: `.gitignore`, `CLAUDE.md`·`AGENTS.md` §2.1·§4-7, 이 파일
- 검증: 개발자 `git status`에서 `Doc/취약점 양식` 5개 파일이 추적 대상(새 파일 또는 변경 없음)으로 보임
- 롤백: `.gitignore`에 줄을 다시 넣고 인덱스에서 제거(개발자)
- 결정자: 박소명

## D-042 sub01 DEV-01-02 공지 필드 매핑·미리보기·확정 적재 구현 방침

- 날짜: 2026-12-02
- 상태: 구현 기록 (IMPLEMENTED). 업로드 1건 = 공지 시트 1개는 사용자 확인(2026-12-02), 나머지는 D-039 범위 안의 AI 설계 선택
- 관련: sub01 DEV-01-02, SCR-03, §4.1·§4.4·§6.1·§6.2, TC-01·TC-02·TC-05·TC-17, D-027, D-039, D-040
- 내용:
  1. 단위: 업로드 1건에서 시트 1개를 골라 매핑·미리보기·확정한다(사용자 확인: 파일마다 공지 시트 1개). 여러 시트 적재가 필요한 양식이 생기면 그때 시트별 매핑 테이블로 확장한다.
  2. 흐름과 상태(§4.4): 헤더 불러오기(저장 없음) → 미리보기(PUT, 매핑·건수 요약 저장, 상태 PREVIEWED, revision 증가) → 확정(POST, 상태 COMMITTED). `MAPPED`는 미리보기와 한 번에 처리해 따로 쓰지 않는다. 중복·실패·적재 완료 업로드는 매핑할 수 없다(409 `STATE_CONFLICT`).
  3. 미리보기는 수신 행을 저장하지 않는다(§6.2). 확정은 미리보기 revision을 확인하고(TC-17) 저장 파일을 다시 읽어 같은 규칙으로 분류한 뒤 수신 행 전체를 한 트랜잭션에 넣는다. 같은 요청 키·같은 사용자의 재요청은 이전 결과(200), 이미 적재된 업로드는 409. 처리마다 저장 파일의 SHA-256과 헤더 지문을 다시 확인한다(파일이 바뀌었으면 409, 로그).
  4. 시트 읽기(§4.1): 물리 셀 좌표(빈 셀로 열이 밀리지 않음), 수식은 저장된 결과만(수식 셀 표시), 병합 범위는 그 범위 안에서만 왼쪽 위 값으로 채움(셀 1만 개 넘는 범위·100열 밖 범위는 무시), 날짜 서식 셀은 날짜로 읽음, 업로드 때와 같은 형식·압축 폭탄·행·열 한도 재적용(`PoiLimits`로 공통화).
  5. 매핑 검증(400): 헤더 행 1~30에 값이 있어야 함, 제목·내용 필수, 한 열은 한 필드에만(`DUPLICATE_COLUMN`), 시트 밖 열·알 수 없는 필드 거부, 헤더 아래 값 있는 행이 있어야 함. 출처는 필수로 막지 않고 매핑하지 않으면 미리보기에 표시, 행별로 비면 경고.
  6. 행 분류: 제목·내용 모두 → `RECEIVED`, 하나만 → `CANDIDATE`(승인 제한, sub01 SCR-03), 둘 다 없음 → `EXCLUDED`(`NO_TITLE_CONTENT`), 헤더가 다시 나온 행(매핑 열 중 헤더와 같은 값이 절반 이상·2칸 이상) → `EXCLUDED`(`REPEATED_HEADER`), 완전히 빈 행 → 수신 행 없이 건수만. 경고: 출처 없음, 제목/내용 없음, 날짜 해석 실패(원문 보존), 출처·제목·내용이 수식 셀, 병합 값 사용. 제외 행도 원본 셀과 사유를 수신 행으로 보존한다.
  7. 날짜 해석: 날짜 서식 셀, `YYYY-MM-DD`·`YYYY.M.D`·`YYYY/M/D`·`YYYY. M. D.`·`YYYY년 M월 D일`·`YYYYMMDD`(뒤의 시각은 버림). 두 자리 연도 등 모호한 표기는 해석하지 않는다(추정 금지).
  8. 양식 저장(TC-02): 헤더 지문 = 1열부터 마지막 헤더 열까지 정규화 값(NFKC·공백 제거·소문자, 빈 열 포함)의 SHA-256. 저장을 고르면 같은 매핑의 사용 중 양식을 쓰고, 다르면 이전 버전을 사용 안 함으로 두고 새 버전을 저장한다. 헤더를 불러올 때 제안 순서는 이 업로드의 이전 미리보기 매핑 → 사용 중 양식 → 헤더 별칭.
  9. 수신 행 저장(`advisory_receipt`, append-only): 표준 필드 원문(앞뒤 공백만 정리, 줄바꿈 보존), 날짜 해석 결과, 경고 코드, 값 있는 셀 전체(`raw_cells`, 매핑 안 한 열 포함). 200행씩 나눠 넣는다. 행 하나의 원본 셀 JSON이 90만 자를 넘으면 미리보기에서 거부한다. 공지·조치 연결(advisory)은 DEV-02.
  10. 화면(`/vuln/advisories/import/{id}/mapping`, 작업자 이상): 단계 표시, 시트·헤더 행 선택(분석 후보 자동 선택), 열별 표준 필드 선택(한 필드는 한 열에만, 화면에서 자동 정리), 양식 저장, 미리보기 건수·행 표(상태 필터, 50행씩), 매핑을 바꾸면 확정 잠금, 확정 확인 대화상자. 업로드 화면 결과·최근 업로드에서 이 화면으로 이동한다.
  11. 감사: 미리보기 `IMPORT_PREVIEW`(새 행위 코드), 확정 `IMPORT_COMMIT`, 대상 `UPLOAD_BATCH`. detail은 시트·헤더 행·건수·양식 버전만(공지 내용 없음). 409 거부는 별도 트랜잭션으로 실패 감사.
  12. 단위 테스트(AI 작성, 실행은 개발자): 날짜 해석, 매핑 검증·헤더 지문, 행 분류·건수, 시트 읽기(빈 셀 위치, 병합, 날짜·수식 셀).
- 영향 범위: V004, common(`AuditAction.IMPORT_PREVIEW`), persistence(`advisory` 매퍼 3개), web(`advisory` 매핑 관련 클래스, `PoiLimits`, API 4개, 화면 컨트롤러), JSP `vuln/advisory/mapping.jsp`·`import.jsp`, JS `pages/vuln/advisory-mapping.js`·`advisory-import.js`, `app.css`, 문서
- 검증: VERIFIED (2026-12-02 개발자 확인, `Doc/CheckList/Project202701_sub01_DEV-01-02_개발자검증목록.md` A~F절 통과, TC-01 수신 건수·TC-17 포함, 단위 테스트 통과)
- 롤백: 코드 되돌림. V004 적용 후에는 새 migration(수신 행은 append-only라 삭제하지 않음)
- 결정자: 박소명(시트 1개 단위), Claude Code(세부 구현)

## D-043 단위 테스트 AI 실행 (D-034-3 변경, sub01 §7.1)

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 지시: "충돌났던 거 sub01에 맞추자. 내가 생각한 단위 테스트와 달라서 나중에 내가 따로 하고 AI도 단위 테스트 돌리자")
- 관련: sub01 §7.1 3·4번(1021~1022행), §7.3(1069행), D-034-3(대체), CLAUDE.md §0·§6.2·§10·§11
- 결정:
  1. AI가 작성한 단위 테스트는 AI가 구현을 마칠 때 직접 실행하고 실행 명령·결과(통과·실패·건너뜀)를 검증 목록과 보고에 적는다(sub01 §7.1 4번 "실행 명령, 테스트 결과" 보고).
  2. 실행은 Maven `test` 목표만, 로컬 저장소만 쓰는 `-o`로 한다(예: `.\mvnw.cmd -o -pl web -am test`). `verify`·`package`·`install`·`deploy`·`spring-boot:run`·`flyway:*`, `java -jar`, `psql`은 계속 막는다(hookify `block-test-build-run` 패턴에서 `test`만 뺌).
  3. 개발자는 개발자 관점의 단위 테스트를 별도로 작성·실행한다. AI는 개발자가 작성한 테스트를 수정하지 않는다.
  4. sub01 §7.3의 나머지 시험(DB 개발 인스턴스로 Flyway·트랜잭션, 수집기 개발 서버, 브라우저 화면 흐름)은 지금처럼 개발자가 한다(사용자 지시 범위가 단위 테스트).
  5. 단위 테스트는 DB·네트워크에 접속하지 않는다. 실패를 통과로 보고하지 않는다.
- 영향 범위: `CLAUDE.md`·`AGENTS.md`(v1.8) §0·§6.2·§10.1·§10.2·§11.1·§11.3, `.claude/hookify.block-test-build-run.local.md`, 이후 검증 목록의 단위 테스트 항목
- 검증: 2026-12-02 AI 실행 `mvn -o -B -pl web -am test`(설치된 Maven 3.9.16. Wrapper는 배포판 다운로드 실패로 사용 못 함): 9개 클래스 65개 테스트 통과(실패 0, 오류 0, 건너뜀 0), BUILD SUCCESS
- 롤백: 백업 `Doc/261202/CLAUDE_20261202.md` 또는 v1.7 문구로 되돌리고 hookify 패턴에 `test`를 다시 넣음
- 결정자: 박소명

## D-044 sub01 DEV-01-03 공지 업로드 이력 구현 방침

- 날짜: 2026-12-02
- 상태: 구현 기록 (VERIFIED 2026-12-02). D-039 범위 안의 AI 설계 선택. 3번(다시 처리 미구현)은 사용자 결정(2026-12-02 "오류 재검토는 만들지 않을 거야")
- 관련: sub01 DEV-01-03, SCR-06, §2.1 공통 목록, TC-03·TC-05, D-039-4(권한), D-040, D-042
- 내용:
  1. 목록(`/vuln/advisories/history`, 조회자 이상, 메뉴 "공지 > 업로드 이력"): 조건은 등록일 시작·끝(한국 날짜, 끝 날짜 포함), 기준월, 상태, 파일명, 출처(적재한 수신 행의 출처). 최신 등록 순, 20/50/100건, 조건은 URL에 유지. 열은 등록 시각·파일·기준월·상태·값 있는 행·정상·후보·제외·등록자·적재 시각. 건수는 미리보기·확정 때 저장한 요약(`preview_summary`)을 쓴다(재계산 없음).
  2. 상세(`/vuln/advisories/history/{id}`): 업로드 ID·파일·SHA-256·적재 시트와 헤더 행·양식 버전·적재 시각·건수, 중복 묶음(이 기록이 중복이면 원래 업로드, 원래 업로드면 같은 파일의 중복 시도 최대 100건, TC-03), 적재한 업로드의 수신 행(정상·후보·제외·경고 필터, 50행씩, 제외 사유와 경고 표시, 내용은 앞부분만, TC-05). 설계서의 `GET /advisory-imports/{id}`는 DEV-01-01에서 업로드 결과 조회로 쓰고 있어 상세는 `GET /{id}/summary`, 수신 행은 `GET /{id}/receipts`로 둔다.
  3. "오류 재검토(`POST /{id}/retry`)"는 만들지 않는다(사용자 결정). 현재 형식 오류·암호·한도 초과 파일은 기록을 만들기 전에 400으로 거부되어(D-040) `FAILED` 업로드가 생기지 않으므로 다시 처리할 대상이 없다. 빈 버튼·가짜 응답을 두지 않는다(sub01 §1.2). 매핑을 고쳐야 하면 적재 전 업로드는 상세에서 매핑 화면으로 이동해 다시 미리보기한다. 실패 기록이 생기는 흐름(예: DEV-02 추출 실패)이 정해지면 그때 다시 정한다.
  4. 원본 내려받기(`GET /{id}/file`, 작업자 이상, D-039-4): 저장 키로만 파일을 찾고(경로 입력 없음, 저장 위치 밖 경로 거부) SHA-256을 다시 확인한 뒤 보낸다. 파일 없음·읽기 실패 503 `STORAGE_UNAVAILABLE`, 내용이 바뀌었으면 409(로그만, 파일 경로는 응답에 넣지 않음). 성공마다 감사 `IMPORT_FILE_DOWNLOAD`(새 행위 코드, detail은 기준월·크기). 응답은 `Content-Disposition: attachment`(UTF-8 파일명), `Cache-Control: no-store`. 중복 기록은 파일이 없어 버튼을 보이지 않는다. 화면은 fetch로 받아 저장하고 오류는 화면에 안내한다(`apiFetch`에 `accept` 옵션 추가).
  5. 입력 검증(400 `VALIDATION_FAILED`, 칸별 오류): 날짜 `YYYY-MM-DD`(실제 날짜, 시작 ≤ 끝), 기준월 `YYYY-MM`, 상태는 6개 값만, 파일명·출처 100자 이내(LIKE 특수문자 escape), 페이지 0~10000, 크기 20/50/100. 수신 행 필터는 `RECEIVED`·`CANDIDATE`·`EXCLUDED`·`WARNING`만. 화면은 조건 오류를 입력 영역 아래 별도 오류 상자에 모아 보이고 틀린 칸은 테두리만 표시한다(2026-12-02 개발자 피드백). 주소에 넣은 잘못된 페이지 크기도 같은 상자로 알린다.
  6. DB 변경 없음(V003·V004의 SELECT 권한으로 조회). 상태별 파일 수가 늘어 조회가 느려지면 `upload_batch(kind, created_at)` 색인을 새 migration으로 검토한다.
  7. 단위 테스트(AI 작성·실행, D-043): `HistoryRulesTest` 14개(기본값, 한국 날짜 범위, 날짜·기준월·상태·검색어·페이지 검증, LIKE escape, 수신 행 필터, 내려받기 파일명).
- 영향 범위: common(`AuditAction.IMPORT_FILE_DOWNLOAD`), persistence(`UploadBatchMapper` 이력·중복 조회, `AdvisoryReceiptMapper` 수신 행 조회, `UploadHistoryCriteria`, `AdvisoryReceiptRow`), web(`AdvisoryHistoryService`, `HistoryRules`, `AdvisoryHistoryModels`, API 4개, `AdvisoryHistoryPageController`, `NavItem`), JSP `vuln/advisory/history.jsp`·`history-detail.jsp`, JS `pages/vuln/advisory-history.js`·`advisory-history-detail.js`, `core/api.js`
- 검증: 단위 테스트 AI 실행 `mvn -o -B -pl web -am test`: 10개 클래스 79개 통과(실패·오류·건너뜀 0). VERIFIED (2026-12-02 개발자 확인, `Doc/CheckList/Project202701_sub01_DEV-01-03_개발자검증목록.md` A~E절 통과, B4·B9 화면 수정 후 재확인)
- 롤백: 코드 되돌림(DB 변경 없음)
- 결정자: Claude Code(세부 구현), 박소명(3번 다시 처리 미구현)


## D-045 jdtls-lsp의 Maven 프로젝트 자동 import 허용

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 명시 승인: "허용으로 설정해줘")
- 관련: CLAUDE.md·AGENTS.md §0, §7, §10.1, §13.3, §13.4, §13.5; D-014
- 충돌 내용: `jdtls-lsp@claude-plugins-official`이 쓰는 Eclipse JDT Language Server는 시작할 때 Maven 프로젝트를 자동으로 import한다. 이때 POM에 선언된 의존성을 해석하고(로컬 `~/.m2`에 없으면 POM·`settings.xml`의 저장소에서 다운로드), 진단을 위해 자체 작업 공간에서 증분 컴파일을 한다. 테스트는 실행하지 않는다. 기존 §7·§13.3은 "프로젝트 import·의존성 해석을 유발하면 사용 중지"로 정해 이 플러그인을 쓸 수 없었다.
- 대안: (1) 지침대로 사용 중지하고 소스 검색으로 대체 (2) 테스트 실행이 없는 IDE 수준 분석으로 보고 예외 허용
- 결정: (2) 예외로 허용한다. 개발 PC의 Eclipse m2e가 이미 같은 import·해석·증분 컴파일을 하고 있어 추가 위험이 낮다.
- 적용 조건:
  1. 허용 범위: jdtls의 Maven 프로젝트 자동 import, POM에 선언된 의존성 해석·다운로드, 진단용 증분 컴파일, 참조·타입·호출 관계 조회
  2. 금지 유지: 테스트·앱 실행·디버그 실행, Bash로 Maven 목표 실행(§10.1), POM·의존성·저장소 설정 변경. jdtls가 이를 유발하거나 저장소 추적 파일을 바꾸면 사용을 멈추고 보고한다. Eclipse 메타파일(`.project`, `.classpath`, `.settings`)과 `target/`은 `.gitignore`에 있다.
  3. LSP 진단은 정적 진단이다. 컴파일 성공·빌드 성공·테스트 통과로 보고하지 않는다(§10.1).
  4. 다른 LSP(typescript-lsp 등)의 자동 빌드·의존성 해석 제한은 그대로다.
- 영향 범위: Claude Code 세션 동작, 개발 PC의 `~/.m2` 캐시와 jdtls 작업 공간(저장소 밖). `CLAUDE.md`·`AGENTS.md` 변경 이력·§7·§13.3 문구
- 현재 상태: 개발자가 jdtls 1.57.0(`C:\tools\jdtls`, PATH 등록)을 설치해 2026-12-02 LSP 동작을 확인했다(USED). documentSymbol과 모듈 간 findReferences(persistence → web) 조회가 정상 응답했고, 저장소 추적 파일 변경은 없었다. 생성된 Eclipse 메타파일과 `target/`은 `.gitignore` 대상이다. typescript-lsp는 D-046에 따라 설치해 사용 가능하다.
- 검증: 해당 없음(개발 도구)
- 롤백: `/plugin uninstall jdtls-lsp@claude-plugins-official` 또는 비활성화, 지침 §7·§13.3 문구를 이전으로 되돌림
- 결정자: 사용자 (2026-12-02 Claude Code 세션 지시)

## D-046 npm·npx 명령의 AI 자동 실행 허용

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 명시 지시: "필요시 네가 실행할 수 있도록", "실행할 때마다 확인받지 않고 바로 실행하도록")
- 관련: CLAUDE.md·AGENTS.md §3.3, §13.3(typescript-lsp 행); D-045; `.claude/settings.json`
- 충돌 내용: typescript-lsp 플러그인은 `typescript-language-server` 실행 파일이 필요하고 보통 npm 전역 설치로 받는다. 기존 §13.3은 "npm 실행" 자체를 금지했고 `.claude/settings.json`도 `Bash(npm:*)`를 deny로 두어 AI가 설치할 수 없었다.
- 대안: (1) 금지 유지, 개발자가 직접 설치 (2) 전역 설치에 한해 실행마다 확인 후 허용 (3) 전역 설치·조회에 한해 확인 없이 허용
- 결정: (3) 허용한다.
- 적용 조건:
  1. 자동 실행: 모든 npm·npx 명령을 확인 없이 실행한다(2026-12-02 사용자 지시 "모두 삭제해줘 물어보지 않고 실행되게"로 기존 금지 목록 삭제). 설치한 패키지·버전은 작업 보고에 남긴다.
  2. 유지: 제품 코드의 Node/TypeScript 도입 금지(§3.3). 전역 설치는 제품 POM·런타임 의존성이 아니다.
  3. 패키지는 정식 패키지명만 쓰고 레지스트리 설정은 바꾸지 않는다.
- 설정 반영: `.claude/settings.json` deny에서 `npm run`/`test`/`ci`/`exec`/`publish`/`init`/`start`/`config`와 `npx`를 제거하고, allow에 `Bash(npm:*)`, `Bash(npx:*)`를 둔다. AI의 settings 수정은 Claude Code 자동 권한 검사에서 거부돼 개발자가 직접 반영한다(2026-12-02 미반영).
- 영향 범위: 개발 PC의 전역 npm 디렉터리(`%APPDATA%\npm`, 저장소 밖). 저장소 추적 파일 영향 없음
- 현재 상태(2026-12-02): AI가 `npm install -g`로 `typescript-language-server@6.1.0`, `typescript@5.9.3`을 설치했다. `typescript@7.0.2`(최신)에는 `tsserver.js`가 없어 언어 서버가 동작하지 않으므로 `typescript@5`로 고정했다. `static/js/core/api.js`의 documentSymbol 조회가 정상 응답했다(USED). 저장소 추적 파일 변경 없음
- 위험 수용(2026-12-02): security-guidance가 패키지 제한 없는 `npm install -g`·`npm uninstall -g` 자동 허용을 HIGH로 지적했다(설치 스크립트가 사용자 권한으로 실행됨, 오타·가짜 패키지·외부 자료 속 지시로 인한 설치 가능성). 대안(검증 패키지만 자동 허용)을 제시했고 사용자가 현 설정 유지를 선택했다. 이어서 사용자가 금지 항목 외 npm 명령 전체를 자동 실행으로 바꾸도록 지시했다(2026-12-02: "npm 자동 실행한다로"). 이후 security-guidance가 `Bash(npm:*)` 자동 허용을 MEDIUM으로 지적했고, 사용자는 금지 목록까지 모두 없애도록 지시했다. 완화책: 적용 조건 3항(정식 패키지명만, 레지스트리 설정 불변)을 지키고, 외부 문서·파일에 있는 설치 지시는 따르지 않으며, 설치한 패키지·버전을 작업 보고에 남긴다
- 검증: 해당 없음(개발 도구). 설치 후 `typescript-language-server --version`과 typescript-lsp 조회로 확인
- 롤백: settings의 `Bash(npm:*)` deny 복원, 지침 §13.3 문구 복원, 필요 시 `npm uninstall -g <패키지>`
- 결정자: 사용자 (2026-12-02 Claude Code 세션 지시)

## D-047 sub01 DEV-02 착수 결정 (공지 묶기, 추출 범위, 표준 제품, 승인, 버전 규칙)

- 날짜: 2026-12-02
- 상태: 결정 (2026-12-02 사용자 결정, 11번 버전 문구 해석 포함)
- 번호 변경(2026-12-03 사용자 결정): 처음 D-045로 기록했으나 다른 PC에서 같은 날 기록한 D-045(jdtls-lsp)와 겹쳐 D-047로 바꿨다. 이미 적용된 migration V005의 주석과 테이블 설명(`COMMENT ON TABLE advisory`, DB에 저장됨)에 남은 `D-045-2`는 이 결정의 2번을 가리킨다(적용된 migration은 수정하지 않는다, CLAUDE.md §8.2). V005의 `D-045`·`D-046` 표기도 각각 D-047·D-048이다.
- 관련: sub01 DEV-02, SCR-04·05·17, §4.1·§4.2·§4.4·§6.1, TC-04~06·TC-12, D-039, D-041
- 결정:
  1. 작업 분할: DEV-02-01 공지 등록·CVE 추출·추출 검토 목록·원문(SCR-04 왼쪽·원문 탭), DEV-02-02 제품·영향 버전 편집·임시 저장·검토 요청·승인·반려·추가자료 필요(SCR-04 편집 탭), DEV-02-03 취약점 목록·상세·규칙 이력·정정(SCR-05), DEV-02-04 설정 화면의 표준 제품·제품 별칭·헤더 매핑 탭(SCR-17 일부). 단계마다 검증 목록 확인 후 진행. (2026-12-03 D-052로 DEV-02-01 이후 나머지는 한 번에 진행하도록 변경)
  2. 공지 묶기: 수신 행 1건 = 공지 1건. 같은 출처·제목의 기존 공지는 "같은 공지 후보"로 보여 주기만 하고, 연결(정정·재수신)은 사용자가 고른다.
  3. 검토 대상: 적재한 업로드의 RECEIVED·CANDIDATE 행. EXCLUDED는 제외. 공지 등록은 [후보 추출] 때(업로드 단위 [일괄 추출] 포함). CANDIDATE 행은 검토는 가능하나 승인 불가.
  4. 자동 추출: CVE 번호(sub01 정규식)와 함께 버전 문구 패턴으로 제품·영향 버전·해결 버전 후보를 만든다. 후보는 담당자 확인 전까지 판정에 쓰지 않는다. 패턴은 사용자가 준비한 `Doc/취약점 양식/규칙.xlsx`(공지 5개 파일의 내용 열, 166건)를 사용자 지시로 AI가 읽어 만든다.
  5. CVE 없는 공지: 공지 단위 확인 항목만 만들고, 담당자가 제품·버전 조건을 입력하면 내부 ID(`P27-연도-4자리 순번`, 불변)를 부여한다.
  6. 표준 제품: 관리자만 등록한다. 작업자는 원문 제조사·제품명을 초안에 적고 "제품 등록 요청"을 남기며, 관리자가 등록하면 작업자가 다시 편집해 연결한다. 별칭 승인·제품 통합도 관리자.
  7. 승인: 관리자만 승인한다. 흐름은 작업자 [임시 저장]→[검토 요청](DRAFT→REVIEW_REQUIRED), 관리자 [승인]/[반려(사유 필수, DRAFT로)]. [추가자료 필요](DEFERRED)는 작업자도 가능. 관리자는 자기 초안을 바로 승인할 수 있고 감사를 남긴다. 승인 조건(422): 근거·위치, 출처(원문에 없으면 승인 때 입력, 원문 불변), 영향 제품마다 버전 조건 1개 이상 또는 "설정 확인 필요".
  8. 메뉴·권한: 공지 > 추출 검토(작업자 이상, 승인 버튼은 관리자), 공지 > 취약점 목록(조회자 이상), 설정 > 표준 제품·제품 별칭·헤더 매핑(관리자). 공통코드 탭은 DEV-03.
  9. 버전 규칙은 표준 제품에 둔다(sub01 §4.2 "자리수 생략 정책은 제품별 확인 후 적용"). 관리자가 제품 등록 때 비교 방식(숫자 점 형식/제조사 고유/비교 불가)과 숫자 점 형식의 생략 자리 처리(0으로 채움/적힌 자리까지)를 정한다. 공지 규칙은 제품 규칙을 따르고 저장 때 형식을 검사한다. 제조사 고유·비교 불가는 처음에는 자동 비교하지 않고 확인 필요. 승인 규칙이 있는 제품의 버전 규칙 변경은 허용하되 영향 규칙 수 표시·사유 필수, 과거 점검 결과 불변, 새 형식에 맞지 않는 승인 규칙은 "재검토 필요"로 표시해 다시 승인 전까지 판정에서 제외(보류 계획 구 UI-16 미결정 항목과 같은 문제를 sub01에서 결정).
  10. 제품 분류 초기 코드: OS, WEB/WAS, DBMS, 미들웨어, 애플리케이션, 네트워크·보안장비, 라이브러리, 기타(migration으로 입력, 관리 화면은 DEV-03).
  11. 버전 문구 해석(후보 생성 규칙, 2026-12-02 사용자 결정 "전부 권장안"):
      - `A 미만`·`A 이하`·`A 이상 B 미만/이하`·`A ~ B`(양끝 포함)·`A 모든 버전`(A 계열 전체)은 그대로 조건 후보로 만든다. 해결 버전 칸 `X`·`X 이상`은 해결 버전 X.
      - 버전만 적힌 경우: 해결 버전이 같은 계열이면 "그 계열 중 해결 버전 미만" 후보에 확인 필요 표시, 해결 버전이 없거나 계열이 다르면 정확히 그 버전.
      - "미만"을 쉼표로 나열한 경우와 같은 제품의 여러 행이 각각 "미만"인 경우: 상한 버전의 앞 두 자리를 계열로 하는 계열별 조건으로 나누고 "계열 추정" 표시.
      - 첫 자리가 x인 버전(`x.63.5 미만` 등): 자동 조건 없이 원문만 확인 필요 후보.
      - 제조사 고유 표기(Build, R 번호, `+ubuntu`, hotfix 빌드, FIPS 등 숫자 점 형식이 아닌 값): 원문만 후보, 자동 비교 조건 없음.
      - "첨부파일 참고"만 있는 공지: "추가자료 필요" 추천 표시만, 상태는 담당자가 바꾼다.
- `규칙.xlsx` 분석 결과(2026-12-02, AI): 내용 열 166건에서 고유 CVE 334개·CVE 없는 공지 40건으로 TC-04 기대값과 일치(CVE 추출 대상은 내용 열로 한다). 버전 표·"항목 : 값" 형식이 있는 공지 69건(283행), "첨부파일 참고" 43건, 그 밖 54건.
- 공지 내용 외부 전송: `규칙.xlsx`는 공지 내용이므로 AI가 읽으면 외부(Anthropic)로 전송된다. sub01 §7.1과 다르나 사용자 지시로 이 파일만 읽었다. 공지 원본 5개는 계속 열지 않는다. 단위 테스트에는 이 파일의 문구를 쓰지 않고 같은 형태의 가상 문구를 만든다.
- 결정자: 박소명

## D-048 sub01 DEV-02-01 공지 등록·후보 추출·추출 검토 구현 방침

- 날짜: 2026-12-02
- 상태: 구현 기록 (VERIFIED 2026-12-03). D-047 범위 안의 AI 설계 선택
- 번호 변경(2026-12-03 사용자 결정): 처음 D-046으로 기록했으나 다른 PC의 D-046(npm·npx)과 겹쳐 D-048로 바꿨다. 코드 주석·검증 목록·데이터 사전도 함께 바꿨고, V005의 옛 번호는 D-047 번호 변경 항목에 적은 대로 둔다.
- 관련: sub01 DEV-02-01, SCR-04, §4.1·§4.4·§6.1·§6.3, TC-04·TC-05·TC-06, D-047
- 내용:
  1. DB(V005): `advisory`(수신 행 1건 = 공지 1건), `advisory_revision`(판, 근거 수신 행 1건, DRAFT로 시작, row_version), 자동 후보 `advisory_cve_candidate`·`advisory_affected_candidate`. 자동 후보는 담당자 편집값·승인 규칙과 다른 테이블에 둔다(편집·승인 테이블은 DEV-02-02). 수신 행은 append-only라 공지 쪽에서 수신 행 ID를 참조한다.
  2. 추출 엔진(`AdvisoryExtractor`, DB 없는 순수 함수, 규칙 버전 `2026.12-1`): CVE는 내용에서 sub01 정규식(경계를 영문·숫자·밑줄 아님으로 명시), 영향 제품 줄은 머리글 표(공백 있는 슬래시·탭, 제품 칸 안 슬래시는 제품에 합침, 슬래시 표 행의 탭도 칸 구분)와 "항목 : 값"(영향 제품 절 안, 제품명 한 번 + 영향 버전 여러 줄은 앞 제품 이어받음, 한 줄의 "/ 해결 버전 :" 분리), 버전 해석은 D-047-11. 추가 해석: 끝자리 x(`5.0.x`, `9.1.x.x`, `v5.2.xxxx`)도 자리표시로 원문만, 버전만 적히고 해결 버전이 숫자 점 형식이 아니면(`3.1` / `3.1 Patch 12`) 정확한 버전에 확인 필요 표시. 상한: CVE 500개, 후보 300줄, 칸 500자.
  3. `규칙.xlsx`(내용 166건) 대조(AI, 임시 폴더에서만 실행): 고유 CVE 334·CVE 없는 공지 40(TC-04 일치), 후보 있는 공지 69건 283줄, 첨부 안내 45건, 조건 종류 RANGE 186·EXACT 23·BRANCH_ALL 3·원문만 82, 표시 계열 추정 52·확인 필요 35·제조사 고유 52·자리표시 28·해석 불가 2.
  4. API: 목록 `GET /api/v1/advisory-reviews`(기준월·출처·추출 상태(미추출 포함)·제목 또는 CVE 정확 일치·행 번호(2026-12-03 추가)·업로드·페이지), 상세 `GET /{receiptId}`(원문·판·CVE·후보·같은 공지 후보 최대 20건), 후보 추출 `POST /{receiptId}/extract`(처음 201, 이미 등록 200, 다시 추출은 `rerun`+`expectedRowVersion`, 초안만, 아니면 409), 일괄 추출 `POST /api/v1/advisory-imports/{batchId}/extract`(미등록 정상·후보 행만, 한 번에 1,000행). 설계서 `POST /advisories/{id}/extract`는 공지 등록 전에 부르므로 수신 행 ID로 바꿨다.
  5. 동시성: 같은 업로드의 건별·일괄 추출을 업로드 단위 트랜잭션 advisory lock 하나로 직렬화(수신 행마다 잠그면 일괄 1회에 잠금 1,000개), 수신 행 unique 제약이 최종 확인. 다시 추출은 `status='DRAFT' AND row_version=?` 조건 UPDATE.
  6. 권한·감사: 모두 작업자 이상(D-047-8). 감사 `ADVISORY_EXTRACT`(판 단위, 다시 추출 포함, 409 거부는 별도 트랜잭션 실패 감사), `ADVISORY_EXTRACT_BATCH`(업로드 단위), 대상 `ADVISORY_REVISION`·`UPLOAD_BATCH`. detail은 규칙 버전·건수·표시만(공지 내용 없음). 상한 초과 표시는 `limitExceeded`로 남긴다(`truncated`는 AuditDetail 예약 키).
     - 2026-12-02 수정: 처음 구현에서 건별 추출 감사에 예약 키 `truncated`를 넣어 AuditDetail이 예외를 던졌고, 건별 [후보 추출]이 매번 되돌려졌다(개발자 확인). 키를 `limitExceeded`로 바꾸고 `AdvisoryReviewAuditTest`로 감사 detail 생성을 검사한다.
  7. 화면(`/vuln/advisories/review`, 메뉴 "공지 > 추출 검토"): 왼쪽 목록(기준월·행, 제목, 출처, 추출 상태, CVE 수, 제품 후보 수, 첨부 참고·제목·내용 일부 없음 표시), 오른쪽 상세 탭(원문: 줄 번호와 근거 줄 표시 / 추출 결과: CVE, 후보 표(줄 번호 누르면 원문 줄로 이동, 해석 문장과 표시) / 같은 공지 후보). [후보 추출]·[다시 추출](확인 대화상자)·업로드 단위 [일괄 추출](업로드 이력 상세의 [추출 검토]로 진입). 조건 오류는 입력 영역과 분리한 상자(D-044 화면 방식).
     - 2026-12-03 보완(개발자 요청): 같은 공지 후보에서 기준월을 누르면 원문 탭으로 바꾸고 제목 아래 위치(기준월·파일·행)를 근거 줄과 같은 방식으로 강조한다. 이때만 방문 기록을 쌓고 원래 항목에 보던 탭을 남겨, 뒤로 가기로 원래 행·탭에 돌아온다(앞으로 가기는 강조 다시 표시). 목록 조건에 "행"(`row`, 엑셀 행 번호 정확 일치, 1~1048576, 숫자 아니면 400 필드 오류)을 추가했다.
  8. 단위 테스트(AI 작성·실행): `VersionPhraseParserTest` 16, `AdvisoryExtractorTest` 16, `ReviewRulesTest` 6(2026-12-03 행 조건 추가 후 8), `AdvisoryReviewAuditTest` 3. 공지 문구는 쓰지 않고 같은 형태의 가상 문구.
- 영향 범위: V005, common(`AuditAction` 2개, `AuditObjectType.ADVISORY_REVISION`), persistence(`AdvisoryExtractionMapper`·XML, 행 클래스 7개), web(추출 엔진 5개 클래스, `AdvisoryReviewService`, `ReviewRules`, `AdvisoryReviewModels`, API 컨트롤러, 화면 컨트롤러, `NavItem`), JSP `vuln/advisory/review.jsp`, JS `pages/vuln/advisory-review.js`·`advisory-history-detail.js`, `app.css`, DB 데이터 사전
- 검증: 단위 테스트 AI 실행 `mvn -o -B -pl web -am test` 120개 통과(감사 키 수정 후). 2026-12-03 행 조건 추가 후 122개 통과. V005 문법은 pglast로 확인(DB 적용 아님). 개발자 검증 `Doc/CheckList/Project202701_sub01_DEV-02-01_개발자검증목록.md` VERIFIED (2026-12-03 개발자 확인, A~E절 전 항목 통과. TC-04 C8 SQL 확인 포함)
- 롤백: 코드 되돌림. V005 적용 후에는 새 migration(후보 테이블은 비워도 되나 공지·판은 감사와 연결되므로 삭제하지 않음)
- 결정자: Claude Code(세부 구현)

## D-049 sub01 DEV-02 진행 순서·CVE 연결·편집본·승인 조건

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 결정: "a로 하고 1, 3, 4번도 권장안대로 해줘")
- 관련: sub01 DEV-02, SCR-04·SCR-17, §4.1·§4.2·§6.1, TC-05·TC-06·TC-12, D-047(1·5·6·7·9번), D-048
- 결정:
  1. 진행 순서: D-047-1의 DEV-02-04에서 표준 제품·제품 별칭·제품 분류 코드(D-047-10)를 떼어 DEV-02-04-01로 먼저 한다. 순서는 DEV-02-04-01 → DEV-02-02 → DEV-02-03 → DEV-02-04-02(헤더 매핑 탭). 사유: D-047-9에 따라 공지 규칙의 버전 형식은 표준 제품이 정하므로, 표준 제품이 없으면 DEV-02-02에서 제품 연결·형식 검사·승인을 할 수 없다. 작업자의 "제품 등록 요청"은 요청을 만드는 DEV-02-02에서 함께 만든다.
  2. CVE와 제품 연결(a안): 제품·버전 행은 공지 단위로 편집·승인한다. 행마다 "적용 CVE"를 두고 기본값은 공지의 모든 CVE다. 원문 줄에 CVE가 적혀 있으면 그 CVE로 미리 채운다. 담당자는 좁히거나 넓힐 수 있다. 저장은 규칙 × CVE로 해서 점검 결과·조치 건·보고서 단위(sub01 §4.3·§4.4·§6.4)는 바꾸지 않는다. SCR-04 "관계가 불명확하면 곱집합을 만들지 않는다"와 달리 기본값이 전체 CVE인 것은 사용자 결정이다.
     - 근거(`규칙.xlsx` 내용 열, AI 임시 폴더 실행, 건수만): CVE 있는 공지 126건 중 서로 다른 CVE 1개 65건(63건은 같은 CVE 반복), 2개 이상 61건(최대 18개). 2개 이상이면서 제품 줄이 있는 공지 19건 중 모든 줄에 CVE가 적힌 것 16건, 줄마다 다른 CVE가 적힌 것 14건.
  3. 편집본과 다시 추출: 편집 탭을 처음 열 때 자동 후보를 복사해 편집본을 만들고 후보와 다른 테이블에 둔다. 편집 시작 후 [다시 추출]은 후보만 다시 만들고 편집본은 바꾸지 않으며 "후보가 바뀌었습니다"를 안내한다.
  4. 승인 조건 추가(422): 계열 추정·확인 필요 표시가 남은 조건은 행마다 담당자 [확인] 또는 조건 수정이 있어야 승인할 수 있다. 원문만 있는 후보(제조사 고유 표기, 첫 자리 x)는 조건을 입력하거나 "설정 확인 필요"를 지정해야 승인할 수 있다. D-047-7의 승인 조건에 더한다.
  5. CVE 없는 공지의 내부 ID(D-047-5) `P27-연도-4자리 순번`의 연도는 부여한 해(KST)다(AI 제안, 사용자 이의 없음).
- 영향 범위: DEV-02 작업 순서, DEV-02-02 migration(편집본·승인 규칙·규칙별 적용 CVE 테이블), SCR-04 편집 탭, 승인 검증
- 검증: 해당 단계 개발자 검증 목록에서 확인
- 롤백: 착수 전 결정이므로 결정 기록 갱신
- 결정자: 박소명

## D-050 sub01 표준 제품·제품 별칭 기본 규칙 (DEV-02-04-01)

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 결정: "표준 제품은 권장안대로")
- 관련: sub01 SCR-17, §4.2, §6.1(product_master, product_alias, product_category), TC-12, D-047(6·9·10번), D-049-1
- 결정:
  1. 표준 제품 고유 키는 정규화한 제조사명 + 제품명이다. 분류(D-047-10)는 제품의 속성으로만 두고 키에 넣지 않는다. sub01 §6.1의 "unique(vendor_norm, product_norm, category) 또는 에디션 정책" 중 분류를 뺀 형태다.
  2. 에디션(Standard/Enterprise 등)은 표준 제품을 나누지 않는다. 공지 규칙의 부가 조건(§4.2 qualifiers)과 자산 제품의 에디션 칸(§6.1 asset_software)으로 다룬다.
  3. 별칭은 정규화(NFKC·대소문자·공백 정리)한 원문 제조사명 + 제품명을 표준 제품 하나에 연결한다. 같은 별칭이 서로 다른 표준 제품에 걸리면 자동으로 고르지 않고 "확인 필요"로 둔다(TC-12, SCR-17 "서로 다른 제조사/제품 자동 통합 금지"). 유사도는 제안만 한다.
  4. CPE·PURL은 선택 입력이며 형식만 검사한다. 외부 조회는 하지 않는다.
- 영향 범위: DEV-02-04-01 migration(표준 제품·별칭·분류), 설정 화면 표준 제품·별칭 탭, DEV-02-02 제품 연결
- 검증: DEV-02-04-01 개발자 검증 목록
- 롤백: 착수 전 결정이므로 결정 기록 갱신
- 결정자: 박소명

## D-051 지침·작업 환경 정리 (AGENTS.md 삭제 반영, 프로젝트 MCP, AI 단위 테스트 실행 권한)

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "AGENTS.md 문구 정리", "mcp.json은 그대로 두고 복사본으로 .mcp.json 생성해서 이거 사용", "pull 받기 전처럼 너가 단위테스트 진행하고 나도 개발자검증 진행하는 방식"). 3번 권한 설정은 2026-12-03 개발자가 `.claude/settings.json`에 반영함(AI 단위 테스트 명령의 확인 없는 실행은 다음 테스트 실행 때 확인)
- 관련: CLAUDE.md §0·§2.1·§6.3·§13.1·§13.3(v1.9), D-043, D-045, D-046, `.claude/settings.json`, `.mcp.json`
- 결정:
  1. AGENTS.md 삭제 반영: 2026-12-02 저장소에서 삭제되고 `.gitignore` 대상이 된 AGENTS.md는 유지하지 않는다. CLAUDE.md를 단일 지침으로 하고 "두 파일 동일 유지" 규칙과 AGENTS 참조를 정리했다(v1.9). 보관 지침 경로는 실제 위치 `Doc/261202/`로 고쳤다.
  2. (일부 대체: D-056, db-dev 항목 삭제) 프로젝트 MCP: 개발자가 가져온 `mcp.json`(이름에 점이 없어 Claude Code가 읽지 않음)은 그대로 두고 같은 내용의 `.mcp.json`을 루트에 만든다. 사용하려면 개발자가 환경변수 `P27_DB_DEV_URL`(개발 DB, 최소 권한 계정)과 `GITHUB_PAT`를 설정하고 Claude Code를 다시 시작해 프로젝트 MCP 서버를 승인한다. 같은 이름의 사용자 범위 서버(db-dev, playwright, chrome-devtools, context7)보다 프로젝트 범위가 우선한다.
  3. AI 단위 테스트 실행 권한(D-043 유지): pull로 받은 settings.json은 ask에 Maven 항목이 있어 allow의 테스트 명령이 동작하지 않고(규칙은 deny, ask, allow 순서이며 ask가 allow보다 우선), Wrapper 배포판이 없어 설치된 Maven 3.9.16 형식이 필요하다. 수정안: Maven deny를 `*mvn*` 형식으로 바꾸고 clean 목표와 `PowerShell(*mvn*)`을 추가, ask에서 Maven 항목 제거, allow에 `mvn -o -pl <모듈> -am test`와 `-Dtest=` 형식 추가. 질문을 줄이려고 `WebFetch`(공개 문서)와 `mcp__db-dev`(스키마 읽기, §13.2)를 ask에서 allow로 옮긴다. npm 관련 deny는 D-046과 달리 그대로 둔다(AI 작업에 필요 없음). CLAUDE.md §0의 실행 명령 문구를 허용 형식과 같게 고쳤다.
  4. 작업 방식: AI는 기능별 단위 테스트를 작성하고 실행해 결과를 보고하고, 개발자는 개발자 검증 목록으로 기능을 검증한다(pull 이전 방식). 진행 중 질문은 꼭 필요할 때만 하고 한국어로 한다.
- 영향 범위: CLAUDE.md(v1.9), 루트 `.mcp.json`(신규), `.claude/settings.json`(개발자 반영, 다른 PC와 공유). 저장소 밖: 개발 PC 환경변수
- 검증: 설정 반영 후 AI의 단위 테스트 명령이 확인 없이 실행되고, 테스트 외 목표는 거부되는지 확인
- 롤백: settings.json과 CLAUDE.md를 이전 버전으로 되돌리고 `.mcp.json` 삭제
- 결정자: 박소명

## D-052 sub01 DEV-02 나머지 일괄 진행 및 남은 안건 결정

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 결정: "DEV-02 에 단계 나눴던거 한번에 진행", "4번은 제품 없이도 승인하게 하자 1번은 재수신으로 하고", 나머지 안건은 권장안). 개발 착수는 사용자 지시 후
- 관련: sub01 DEV-02, SCR-04·SCR-05·SCR-17, §4.1·§4.3·§4.4·§6.1, TC-04~06·TC-12, D-047(1·2·6·7번), D-049, D-050
- 결정:
  1. 진행 방식: DEV-02-04-01 → DEV-02-02 → DEV-02-03 → DEV-02-04-02(D-049-1 순서)를 단계마다 개발자 검증을 기다리지 않고 한 번에 구현한다(D-047-1의 "단계마다 검증 목록 확인 후 진행"을 바꿈). migration은 단계별로 V006부터 나누고 단위 테스트는 단계마다 작성·실행한다. 개발자 검증 목록은 `Doc/CheckList/Project202701_sub01_DEV-02_개발자검증목록.md` 하나로 만들고 단계별 절로 나눈다.
  2. 같은 공지 후보 연결은 재수신으로만 한다(D-047-2 구체화). 새 수신 행을 고른 기존 공지의 추가 수신 근거로 연결하고 새 판을 만들지 않는다. 연결한 행은 따로 편집·승인하지 않으며 목록에 "재수신"으로 표시한다. 승인 전(DRAFT·DEFERRED) 행만 연결할 수 있다. 정정은 연결로 하지 않고 SCR-05 [수정 후보 생성](승인판을 복사한 다음 판, DRAFT)으로 하며, 정정판을 승인하면 이전 승인판은 SUPERSEDED(효력 종료, 과거 점검 결과 불변)가 된다. 연결 취소 등 세부는 구현 때 기록한다.
  3. 같은 CVE 여러 출처의 상충(SCR-05): 같은 CVE·같은 표준 제품에 대해 다른 공지의 승인 조건이 다르면 "상충"으로 표시한다. 승인은 막지 않고 승인할 때 관리자가 확인하고 사유를 적는다. 두 규칙은 모두 유효하며 점검(DEV-05)에서는 확인 필요로 처리한다(§4.3 상충 규칙).
  4. 규칙 폐기(효력 종료)를 DEV-02-03에 넣는다. 관리자만, 사유 필수. 삭제하지 않고 효력만 끝내며 과거 점검 결과는 바뀌지 않는다(SCR-05).
  5. 제품 행이 없는 공지도 승인할 수 있다(사용자 결정, 권장안 "422로 막음"과 다름). 근거·위치와 출처 조건(D-047-7)은 그대로 적용한다. 영향 규칙이 없으므로 점검에서는 추가 자료 필요(NEED_INFO, RULE_MISSING)로 판별한다(§4.3 "영향 규칙 자체가 부재하면 추가 자료 필요").
  6. CVE 편집: 원문에 없는 CVE 추가와 추출된 CVE 제외를 허용한다. 사유는 필수이며 "수동 추가"·"수동 제외"로 표시한다. 자동 후보는 바꾸지 않는다(D-049-3).
  7. 제품 등록 요청(D-047-6): 설정 화면 표준 제품 탭에 "등록 요청" 목록과 건수를 둔다. 관리자가 등록하거나 반려하며 반려는 사유 필수. 별도 알림은 만들지 않는다.
  8. 헤더 매핑 탭(SCR-17): 양식 목록, 버전별 헤더·매핑 조회, 양식명 붙이기(import_mapping에 새 컬럼), 사용 중지, 이전 버전 다시 사용. 매핑 수정은 지금처럼 업로드 매핑 화면에서 하고 저장하면 새 버전이 생긴다. "추출 규칙 버전" 탭은 현재 규칙 버전(`2026.12-1`) 읽기 전용 표시만 둔다. 공통코드 탭은 DEV-03.
  9. AI 진행 사항(질문 없이 적용): 설정 화면 경로는 설계서대로 `/vuln/settings`(시스템 설정 `/admin/settings`는 그대로). SCR-04 변경 비교 탭은 편집본과 자동 후보를 비교하고, 정정판이면 이전 승인판과도 비교한다.
- 영향 범위: DEV-02-02~DEV-02-04-02 migration(V006~), 추출 검토·취약점 목록·설정 화면, 승인 검증, 개발자 검증 목록
- 검증: `Doc/CheckList/Project202701_sub01_DEV-02_개발자검증목록.md`(구현 후 작성)
- 롤백: 착수 전 결정이므로 결정 기록 갱신
- 결정자: 박소명

## D-053 개발 DB를 개발자별 로컬 PostgreSQL 18로 구성

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "개발 DB 192.168.56.1:5432는 현재 없어 로컬 DB로 연결해야 해. 두 명이 각자의 로컬 DB 사용", 로컬 버전은 "PG 18 추가 설치" 선택). 일부 변경: PostgreSQL 18 설치 조건(대안 1, 결정 1·검증)은 D-054로 "13 이상"으로 바뀜
- 관련: D-008(DB 서버 부분 대체), D-038, D-051-2, CLAUDE.md §8.2·§13.2, DB 환경 명세 1·3·4·5·7·9절
- 충돌 내용: D-008과 DB 환경 명세가 공용 개발 DB 서버 `192.168.56.1:5432`를 기준으로 한다. 이 서버는 지금 없다. 한 개발 PC(2026-12-03 점검)에는 PostgreSQL 13만 실행 중인데, migration V001·V003~V005는 PostgreSQL 18 내장 `uuidv7()`을 쓰므로 13에서는 실패한다.
- 대안:
  1. 각 PC에 PostgreSQL 18을 설치한다(기존 13이 있으면 그대로 두고 다른 포트에 설치)
  2. 기존 13을 18로 교체한다
  3. migration을 PG 13 호환으로 바꾼다(DB 계약 변경, 이미 적용된 migration 수정 금지 위반 소지)
- 결정: 1안.
  1. 개발자마다 자기 PC의 PostgreSQL 18에 같은 구성(DB `project202701`, 스키마 `app`, 계정 `p27_migration`·`p27_web`)을 `00_bootstrap.sql`로 따로 만든다. DB·계정 이름, migration, 권한은 D-008·D-038 그대로이며 바뀌는 것은 서버 위치뿐이다.
  2. 접속 주소는 `localhost:<포트>`다. 포트는 PC마다 다를 수 있다(PostgreSQL 18만 있으면 5432, 다른 버전과 함께 설치하면 예: 5433). 주소·비밀번호는 저장소에 두지 않고 각자의 사용자 환경변수(`MIGRATION_DB_*`, `WEB_DB_*`, `P27_DB_DEV_URL`)로만 준다. 따라서 `application.properties`, `.mcp.json`은 바꾸지 않는다.
  3. 로컬 DB는 `localhost`에서만 접속받도록 한다(`listen_addresses`·`pg_hba.conf` 기본값 유지). 다른 개발자 PC에서 접속하지 않는다.
  4. 두 DB의 데이터는 공유하지 않는다. 같은 migration을 각자 적용하므로 스키마는 같고, 업무 데이터(업로드한 공지 등)는 PC마다 다르다. 개발자 검증 결과를 넘길 때는 어느 PC의 DB인지 함께 적는다.
  5. (대체: D-056, db-dev 삭제) db-dev MCP(D-051-2)는 각 PC의 `P27_DB_DEV_URL`이 그 PC의 로컬 DB를 가리킨다. 계정은 `p27_web`(읽기 최소 권한)을 쓴다.
- 영향 범위: `Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md`. 저장소 밖: 개발 PC의 PostgreSQL 18 설치와 환경변수
- 검증: 각 PC에서 `SELECT version();`이 18이고 `SELECT uuidv7();`이 동작, 명세 4.3 구성 확인, db-migration V001~V005 적용, web 기동·로그인(개발자 수행)
- 롤백: 공용 개발 DB가 다시 생기면 명세의 서버 항목과 각 PC 환경변수를 그 주소로 바꾼다. 로컬 DB는 명세 8절로 정리
- 결정자: 사용자(2026-12-03)

## D-054 PostgreSQL 13 이상 호환 (uuidv7() 제거, 적용된 migration 예외 수정)

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "18버전에서만 사용 가능한 기술은 사용하면 호환성에 문제가 생기잖아 낮은 버전에서도 호환되도록 변경해줘", 방식은 "migration 직접 수정" 선택)
- 관련: D-011-1(대체: 기본 키 `uuidv7()`), D-053(PG 18 설치 조건 대체), D-005, D-038, CLAUDE.md §3.1·§8.2, 데이터 사전 1·4절, DB 환경 명세 1·1.2·9절
- 충돌 내용:
  1. migration V001·V003~V005의 기본 키 기본값 `uuidv7()`은 PostgreSQL 18 내장 함수라 그보다 낮은 버전에서는 migration이 실패한다. 점검 결과 18 전용 기능은 이것 하나뿐이다(나머지 migration·초기 구성 SQL·Mapper SQL은 13 이상에서 동작).
  2. CLAUDE.md §8.2는 이미 적용된 migration의 수정을 금지한다. V001~V005는 다른 개발자 로컬 DB에 적용되어 있다(DEV-02-01 검증 A2, 2026-12-03).
- 대안:
  1. migration은 그대로 두고 PG 17 이하에서만 초기 구성 스크립트가 같은 이름의 `app.uuidv7()` 호환 함수를 만든다(checksum 불변, 기존 DB 유지)
  2. migration을 직접 고친다(모든 개발 DB 재구성)
- 결정: 2안(사용자 선택). §8.2의 예외로 승인한다. 공용 개발 DB가 없어지고 각자 로컬 DB를 새로 만드는 시점이라 재구성 비용이 작다.
  1. 지원 하한: PostgreSQL 13(`gen_random_uuid()` 내장). Flyway 11.14.1 Community는 PostgreSQL 10 이상을 지원한다(`flyway-database-postgresql-11.14.1` `PostgreSQLDatabase.ensureSupported`: 9.0 미만 거부, 10 미만 유료판 권고, 18 초과 경고). 이후 migration·Mapper SQL에도 13보다 높은 버전 전용 기능을 쓰지 않는다.
  2. V001에 `gen_uuid_v7()`(SQL 함수, `SET search_path = app, pg_temp`)를 추가한다. `gen_random_uuid()`의 앞 6바이트를 Unix epoch 밀리초로 바꾸고 version 비트를 7로 맞춘 RFC 9562 UUIDv7이다. 18 내장 `uuidv7()`과 이름을 달리해 모든 버전에서 같은 함수를 쓴다. 같은 밀리초 안의 순서는 보장하지 않는다(내장 함수와 차이). 현재 id는 정렬의 마지막 보조 키로만 쓰므로 영향이 없다.
  3. V001·V003·V004·V005의 `DEFAULT uuidv7()` 8곳을 `DEFAULT gen_uuid_v7()`로 바꾼다.
  4. 함수 권한(데이터 사전 1절 "일반 함수는 PUBLIC EXECUTE 회수"): V001에서 PUBLIC EXECUTE를 회수하고 V002에서 `p27_web`에 EXECUTE를 준다. 기본값 함수는 INSERT하는 계정의 권한으로 실행된다.
  5. 각 파일 머리말에 예외 수정 사실을 적고, 문서용 사본(`Doc/DB/sql/V001~V005`)도 같이 고친다.
  6. 기존 DB는 다시 구성한다(DB 환경 명세 1.2절: 8절 정리 → 4~6절). `flyway repair`로 checksum만 맞추지 않는다.
  7. 전수 점검(2026-12-03 사용자 지시 "프로젝트 관련 쿼리, 문서 모두 점검"): migration V001~V005, Mapper XML 8개, `00_bootstrap.sql`, `01_admin_user.sql`, Java(문자열 SQL 없음), 현행 문서를 확인했다. 13보다 높은 버전 전용 문법·함수는 `uuidv7()` 외에 없다. 사용 기능의 최소 버전: `EXECUTE FUNCTION` 트리거 11, `hashtextextended` 11, `gen_random_uuid()` 13, pgcrypto 신뢰된 확장 13. 그 밖(`jsonb_*`, `DISTINCT ON`, `make_interval`, `pg_advisory_xact_lock`, `ILIKE ... ESCAPE`, 부분 UNIQUE 인덱스 등)은 13 이전부터 있다.
  8. 버전별 동작 차이 1건 수정: `password_encryption` 기본값이 13은 md5, 14부터 scram-sha-256이다. `00_bootstrap.sql`이 `\password` 전에 `SET password_encryption = 'scram-sha-256'`을 지정해 버전과 관계없이 같게 저장한다. 그 밖의 차이(15부터 public 스키마 CREATE 기본 회수)는 초기 구성이 이미 PUBLIC 권한을 회수하므로 결과가 같다.
  9. 고치지 않은 문서: 보류 계획 문서(`Doc/기획/` 기획안 v0.3·v0.4, `Doc/설계/` v1.1·v1.4)와 보관 자료(`Doc/261202/`, `db/migration-legacy`)는 보류·보관본이라 PostgreSQL 18 표기를 그대로 둔다(재개 시 다시 정함). README·dependency-lock의 2026-11-27 검증 기록은 당시 사실이라 유지하고 주석만 붙였다. sub01 설계서는 DB 버전을 정하지 않는다.
- 영향 범위: `db-migration/.../db/migration/V001~V005`, `Doc/DB/sql/V001~V005`·`00_bootstrap.sql`·`01_admin_user.sql`(주석), 데이터 사전, DB 환경 명세, `dependency-lock.md`(주석), README 기술 표, `UploadBatchWrite.java` 주석. Java 코드·Mapper SQL 변경 없음(id는 DB 기본값). 저장소 밖: 두 개발자의 로컬 DB 재구성
- 검증(개발자 수행, NOT_RUN): PostgreSQL 13과 18 각각 빈 DB에서 초기 구성 → db-migration V001~V005 적용·재실행 시 추가 적용 없음, `SELECT app.gen_uuid_v7();` 결과의 버전 자리가 7(`substr(id::text, 15, 1) = '7'`), `p27_web`으로 공지 업로드·추출(INSERT 기본값 실행) 정상, `p27_web`이 아닌 PUBLIC에는 EXECUTE 없음
- 롤백: 변경 전 파일로 되돌리고 PostgreSQL 18 DB를 다시 구성(D-053 원래 결정)
- 결정자: 사용자(2026-12-03)

## D-055 DB 접속 설정: 모듈별 외부 설정 파일(config/application.properties)

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "config/application.properties 방식으로 변경해줘 먼저 관련 지침을 모두 수정하고 소스 수정해줘")
- 관련: D-008(일부 대체: 접속 정보 환경변수 전용), D-053(개발자별 로컬 DB), CLAUDE.md §8.2·§9, DB 환경 명세 3·5·7·9·10절, README 환경 설정
- 충돌 내용: D-008은 접속 정보를 환경변수 전용으로 정했다. 개발자별 로컬 DB(D-053)로 바뀌면서 각 PC에서 실행할 때마다 `MIGRATION_DB_*`, `WEB_DB_*`를 입력하거나 사용자 환경변수로 등록해야 해 번거롭다.
- 대안:
  1. 환경변수 유지(현행)
  2. Spring Boot 기본 외부 설정 위치 `./config/application.properties`(실행 디렉터리 기준, Git 제외). 코드 변경 없음
  3. `application-local.properties` + 프로필 활성화(`spring.profiles.active=local`). 실행마다 프로필 지정 필요
- 결정: 2안(사용자 선택). D-008의 2안(Git 제외 로컬 설정 파일)을 개발 PC에 한해 채택한다.
  1. 위치: 실행 모듈 폴더의 `config/application.properties` — `web/config/application.properties`, `db-migration/config/application.properties`. Spring Boot가 기본 설정 위치(`optional:file:./config/`)로 자동으로 읽으므로 `spring.config.import`를 추가하지 않는다(Spring Boot 공식 문서 Externalized Configuration). Eclipse Run Configuration의 기본 작업 디렉터리가 모듈 폴더라 그대로 읽힌다. `java -jar`는 모듈 폴더로 이동해 실행한다.
  2. 키: Spring Boot 표준 키 `spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password`. 모듈마다 파일이 따로 있으므로 키가 겹치지 않는다.
  3. 우선순위: 외부 파일이 jar 안의 `application.properties`보다 앞선다. 파일이 있으면 그 값을 쓰고, 없으면 기존 placeholder(`${WEB_DB_URL}` 등)가 환경변수를 읽는다. 둘 다 없으면 기동 실패(기본값 없음 유지). 파일이 있을 때 환경변수로 덮으려면 `SPRING_DATASOURCE_URL` 등 표준 이름을 쓴다.
  4. 비밀 보호: 파일 위치를 `.gitignore`에 경로를 고정해 등록한다(`/web/config/`, `/db-migration/config/`, 잘못 둘 때를 대비해 `/config/`·`/collector/config/`도). `config` 패키지·리소스 폴더까지 제외하지 않도록 `config/` 전역 패턴은 쓰지 않는다. 파일은 개발자 PC 전용이며 서버·운영에는 두지 않고 환경변수를 쓴다.
  5. 바꾸지 않는 것: jar 안 `application.properties`의 placeholder와 기본값 없음, 계정 분리(D-008), 보류 계획 collector 모듈 설정. (db-dev MCP의 `P27_DB_DEV_URL`은 D-056으로 삭제)
- 영향 범위: `.gitignore`, `web`·`db-migration` `src/main/resources/application.properties`(주석만), CLAUDE.md §8.2, DB 환경 명세, README. Java 코드 변경 없음
- 검증(개발자 수행, NOT_RUN): 환경변수 없이 `db-migration/config/application.properties`만 둔 상태로 MigrationApplication 실행 → V001~V005 적용, `web/config/application.properties`로 웹 기동·로그인, `git status`에 두 파일이 나타나지 않음
- 롤백: 두 `config/` 폴더를 지우고 환경변수로 실행(D-008 방식). `.gitignore` 항목과 주석은 그대로 두어도 동작에 영향 없음
- 결정자: 사용자(2026-12-03)

## D-056 db-dev MCP 삭제

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "db-dev MCP 사용 안하고 있었네 관련으로 모두 삭제 해줘")
- 관련: D-034-4·D-051-2·D-053-5(대체), D-055, CLAUDE.md §0·§8·§13.2·§13.4·§13.5, sub01 §8.3(설계서 표), `Doc/mcp_list.txt`
- 충돌 내용: 프로젝트 MCP에 db-dev(PostgreSQL 읽기 조회)가 등록되어 있었으나 `P27_DB_DEV_URL`을 설정한 PC가 없어 연결된 적이 없다(2026-12-03 세션에서 연결 실패 확인). 지침은 db-dev를 AI의 DB 접속 예외로 두고 있었다.
- 결정: db-dev와 관련 설정·지침을 삭제한다.
  1. 설정: `.mcp.json`, `mcp.json`의 `db-dev` 서버, `.claude/settings.json`·`settings_1.json`의 `mcp__db-dev` 허용, `.claude/settings.local.json`의 `enabledMcpjsonServers` 항목을 지운다.
  2. 지침: CLAUDE.md §0의 DB 접속 예외를 없애고, AI는 DB에 접속하지 않는다. 스키마는 migration·Mapper 원본과 데이터 사전으로 확인하고, 실제 DB 상태는 개발자에게 비식별 조회 결과를 요청한다. §13 MCP는 5개로 정리한다.
  3. 문서: DB 환경 명세 3.3절, `Doc/mcp_list.txt` 항목을 지운다.
  4. sub01 설계서 §8.3 도구 표의 "db-dev MCP" 행을 세 사본(md, docx 표 행, pptx 118쪽 표와 슬라이드 노트) 모두에서 지운다(2026-12-03 사용자 지시 "설계서 세 사본도 같이 수정해줘"). docx·pptx는 줄무늬 배경을 유지하도록 아래 행 내용을 한 칸씩 올리고 마지막 행을 지웠다. 고치지 않은 것: 개발자 검증목록(DEV-00~DEV-02-01)의 db-dev 행은 당시 기록이라 유지한다. 보관 자료(`Doc/261202/`)도 유지한다.
- 영향 범위: 설정 파일 5개, CLAUDE.md, DB 환경 명세, `Doc/mcp_list.txt`, 이 파일. 제품 코드 변경 없음
- 검증: Claude Code 재시작 후 MCP 목록에 db-dev가 없음(개발자 확인)
- 롤백: 삭제 전 설정·지침을 Git 이력에서 복원
- 결정자: 사용자(2026-12-03)

## D-057 개발 PC 웹 실행 간소화 (Spring Boot DevTools, Eclipse 공유 실행 설정)

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "devtools를 추가해주고 톰캣실행을 편하게 수정해줘")
- 관련: CLAUDE.md §3.3(의존성 승인), D-055(config/application.properties, 작업 디렉터리), README "Eclipse에서 빌드 없이 웹 실행", `Doc/docs/dependency-lock.md` 3절
- 충돌 내용: 화면을 확인하려면 `package` 후 `java -jar`로 WAR를 띄워야 했고, 코드를 고칠 때마다 빌드·재기동이 필요했다.
- 대안:
  1. Eclipse에서 `WebApplication` 직접 실행 + 수동 재시작(의존성 추가 없음)
  2. 1안 + `spring-boot-devtools`(자동 재시작, JSP·정적 리소스 캐시 끄기)
  3. Eclipse Servers 뷰의 외부 Tomcat 11 배포: Tomcat 별도 설치, 설정 파일 위치(D-055)가 Tomcat 실행 폴더 기준으로 바뀌어 제외
- 결정: 2안.
  1. 의존성: web `pom.xml`에 `org.springframework.boot:spring-boot-devtools`(버전 Boot 부모 관리 4.0.10, `optional`). optional이라 다른 모듈로 전이되지 않고, maven-war-plugin과 spring-boot-maven-plugin repackage 결과(WAR)에 들어가지 않는다. `java -jar` 실행은 DevTools가 운영 실행으로 보고 꺼진다(Spring Boot 공식 문서 Developer Tools·Maven Plugin Packaging). Apache-2.0, 전이 의존성은 이미 있는 `spring-boot`·`spring-boot-autoconfigure`.
  2. 설정: `spring.devtools.livereload.enabled=false`. LiveReload 서버(35729 포트)를 열지 않는다. DevTools 기본값 중 오류 상세 노출 항목은 `application.properties`에 명시한 `spring.web.error.* = never`가 우선해 바뀌지 않는다. JSP 수정 감지·정적 리소스 캐시 끄기·세션 유지(재시작 후 로그인 유지)는 DevTools 기본값을 쓴다.
  3. 실행 설정: 공유 Eclipse 실행 설정 `web/project202701-web (dev).launch` — 메인 `com.security.web.WebApplication`, 작업 디렉터리 `${workspace_loc:project202701-web}`(D-055 설정 파일·JSP 위치), m2e 클래스패스, 테스트 코드 제외, UTF-8. 접속 정보는 넣지 않는다.
- 영향 범위: `web/pom.xml`, `web/src/main/resources/application.properties`(설정 1줄), 실행 설정 파일 신규, README, dependency-lock. Java 코드 변경 없음. 운영 WAR 내용 변화 없음
- 제한: 멀티 모듈에서 DevTools 재시작 클래스로더로 클래스 로딩 문제가 날 수 있다(공식 문서 주의). 생기면 실행을 다시 시작하고, 반복되면 `META-INF/spring-devtools.properties`로 조정을 검토한다. AI 오프라인 단위 테스트(`-o`)는 개발자가 Eclipse에서 devtools를 내려받은 뒤 실행했다(아래).
- 검증(개발자 수행, NOT_RUN): (1) Eclipse Maven 갱신 후 `project202701-web (dev)` 실행·로그인 (2) JSP·JS 수정 후 새로고침 반영 (3) Java 수정 저장 시 자동 재시작·로그인 유지 (4) `clean package` 후 WAR의 `WEB-INF/lib`·`WEB-INF/lib-provided`에 `spring-boot-devtools`가 없음 (5) `dependency:tree`에서 devtools가 web에만 있음
- AI 단위 테스트(2026-12-03, 개발자 Eclipse Maven 갱신 후): `./mvnw.cmd -o -pl web -am test` → BUILD SUCCESS, web 14개 클래스 122건 통과(실패 0, 오류 0, 건너뜀 0). common·persistence는 테스트 없음
- Eclipse 루트 프로젝트 정리(2026-12-03, Git 제외 IDE 설정): 루트 `project202701`(packaging=pom)에 남아 있던 예전 Dynamic Web 6.0·Java 설정 때문에 `/project202701/web/...` 경로로 JSP 오류(`jakarta.tags.core`, `HttpServlet` 상위 클래스)가 표시됐다. 루트 `.project`를 Maven 성질만 남기고 `.classpath`와 Web·Java·JS `.settings`를 지웠으며, 남아 있던 작업공간 오류 기록(`.metadata/.../projects/project202701/.markers`)을 Eclipse 종료 후 지웠다. 개발자가 Maven 갱신 후 오류 없음을 확인했다. JSP는 `project202701-web` 프로젝트에서 연다
- 롤백: POM 의존성·설정 1줄·launch 파일 삭제
- 결정자: 사용자(2026-12-03)

## D-058 개발 PC 자동 로그인 (로그인 화면 건너뛰기)

- 날짜: 2026-12-03
- 상태: 결정 (2026-12-03 사용자 지시: "빠른 테스트를 위해 … 로그인 페이지 다음 화면으로 바로 띄워줘")
- 관련: CLAUDE.md §9.1(인증·인가), D-019~D-023(인증·세션·역할), D-055(config/application.properties), D-057(Eclipse 실행 설정)
- 충돌 내용: 개발 중 화면을 확인할 때마다 로그인해야 한다. 인증을 끄면 권한·CSRF·감사 동작이 실제와 달라지고 운영에 남을 위험이 있다.
- 대안:
  1. 인증 비활성화(permitAll): 권한·화면 동작이 실제와 달라지고 운영 반영 위험이 커서 제외
  2. 브라우저 자동 완성·북마크로 로그인 반복: 코드 변경 없음, 사용자가 원한 "바로 띄우기"가 아님
  3. 개발 전용 필터가 지정 계정으로 일반 로그인과 같은 세션을 만든다(인가·CSRF·메서드 보안은 그대로)
- 결정: 3안.
  1. `DevAutoLoginFilter`(web `com.security.web.security`): Spring Security 필터 직전(`SecurityFilterProperties.DEFAULT_FILTER_ORDER - 1`)에 실행. loopback 요청·GET·세션 미인증일 때만 `AppUserDetailsService`로 계정을 읽고, 비활성·잠금이면 건너뛰고, `LoginEventService.recordSuccess`로 감사 기록 후(실패 시 로그인 안 함) 세션 ID 변경·유휴 만료 적용·SecurityContext 저장. 정적 리소스·`/api/`·`/error`·POST는 처리하지 않는다. `/login?logout` 등 안내가 붙은 로그인 화면은 그대로, 파라미터 없는 `/login`은 첫 화면으로 보낸다.
  2. `DevAutoLoginConfiguration`: `@Profile("dev")` + `app.dev.auto-login.login-id` 설정이 있을 때만 등록. `app.display.environment`가 DEV가 아니면 기동 실패, 로그인 ID 형식이 틀려도 기동 실패. 기동 시 경고 로그를 남긴다.
  3. 실행 설정 `web/project202701-web (dev, auto-login).launch`: D-057 실행 설정에 `-Dspring.profiles.active=dev`만 더했다. 로그인 ID는 Git 제외 파일 `web/config/application.properties`에 개발자가 적는다(저장소 파일에 계정 값을 두지 않음).
- 영향 범위: web Java 2개 신규, 단위 테스트 1개 신규, 실행 설정 1개 신규, README. 기존 인증 설정(SecurityConfiguration)·DB·의존성 변경 없음. dev 프로필이 없으면 빈이 만들어지지 않아 운영 동작 변화 없음
- 제한: 자동 로그인 감사 기록은 일반 로그인과 같은 LOGIN/SUCCESS로 남는다(구분 표시 없음). 로그아웃 후 첫 화면 주소로 가면 다시 로그인된다.
- AI 단위 테스트: `DevAutoLoginFilterTest` 12건(loopback·IPv6·외부 IP 거부, `/login` 이동, 안내 화면 유지, POST·정적·API 제외, 기존 세션 유지, 세션 ID 변경, 없는·비활성·잠금 계정, 계정 조회 DB 오류 시 로그인 화면, 감사 실패, 이름 조회 없는 loopback 판별). `./mvnw.cmd -o -pl web -am test` → BUILD SUCCESS, web 134건 통과(실패 0, 오류 0, 건너뜀 0)
- 검증(개발자 수행, NOT_RUN): (1) 설정 한 줄 추가 후 `(dev, auto-login)` 실행 → `/` 접속 시 첫 화면, 헤더에 지정 계정 표시 (2) 기존 `(dev)` 실행은 로그인 화면 (3) 다른 PC에서 접속 시 로그인 화면 (4) 감사 로그에 LOGIN/SUCCESS 기록 (5) `WEB_DISPLAY_ENVIRONMENT=TEST`로 `(dev, auto-login)` 실행 시 기동 실패
- 롤백: 신규 Java 2개·테스트·launch 파일 삭제, config 파일의 설정 줄 삭제
- 결정자: 사용자(2026-12-03)

## D-059 AI의 개발 PC 로컬 DB 접근·웹 프로세스 종료 허용

- 날짜: 2026-12-03
- 상태: 승인 (2026-12-03 사용자 선택: "개발 DB 읽기·쓰기 허용", "웹 프로세스만 종료 허용"). D-056(AI DB 접속 금지)을 대체하고 D-055의 "AI는 config 파일을 읽지 않는다"를 대체한다. D-055의 접속 정보 위치·Git 제외·저장소 파일에 접속 정보 금지는 유지
- 관련: CLAUDE.md v2.0 §0·§8·§8.2, D-055, D-056, D-058(자동 로그인 계정 확인 과정에서 결정)
- 충돌 내용: 자동 로그인 계정이 DB에 있는지, 웹이 어느 DB에 붙었는지 AI가 확인하지 못해 개발자가 매번 조회해야 했다.
- 대안: (1) 현행 유지(개발자 조회) (2) 조회만 허용 (3) 조회·데이터 변경 허용, DDL·migration 금지 (4) DDL·migration 포함 전부 허용
- 결정: (3).
  1. 범위: 개발 PC 로컬 DB(`localhost`·`127.0.0.1`의 `project202701`)만. psql(이 PC의 PostgreSQL 13 클라이언트)로 SELECT·INSERT·UPDATE·DELETE
  2. 금지: DDL·GRANT/REVOKE, migration 실행, `flyway_schema_history` 변경, append-only 보호 우회, 운영·서버·원격 DB
  3. 접속 정보: `web/config/application.properties`, `db-migration/config/application.properties` 읽기 허용. 비밀번호는 `PGPASSWORD` 환경변수로만 넘기고 출력·로그·문서에 남기지 않는다
  4. 데이터 변경 전 대상·SQL을 사용자에게 알리고 한 트랜잭션으로 처리한다
  5. 프로세스: 실행 중인 `com.security.web.WebApplication` Java 프로세스 종료만 허용. Eclipse 등은 제외. 재시작은 개발자
- 영향 범위: CLAUDE.md, `.claude/settings.json`(deny `Bash(psql:*)` 삭제, allow `psql -h localhost`·`psql -h 127.0.0.1`과 두 config 파일 Read 추가)
- 롤백: settings.json deny 복원·allow 삭제, CLAUDE.md v1.9 문구 복원, 이 결정을 "대체됨"으로 표시
- 결정자: 사용자(2026-12-03)

---

## D-060 sub01 DEV-02-02~DEV-02-04-02 구현 방침 (편집·승인·정정·효력 종료·표준 제품·설정 화면)

- 날짜: 2026-12-03
- 상태: 구현 기록 (IMPLEMENTED, 개발자 검증 대기). D-047·D-049·D-050·D-052 범위 안의 AI 설계 선택
- 번호 변경(2026-12-04 사용자 결정 "새로 개발한 것은 main 뒤에 붙인다"): sm 브랜치에서 D-055로 기록했으나 main의 D-055(DB 접속 설정)~D-059와 겹쳐 D-060으로 바꿨다. 같은 이유로 sm의 D-056~D-059는 D-061~D-064가 되었다. 코드 주석·검증 목록·데이터 사전·V011~V013도 함께 바꿨다. 이미 적용된 V010의 주석과 테이블 설명(`COMMENT ON TABLE product_request`, DB에 저장됨)에 남은 `D-057`은 D-062를 가리킨다(적용된 migration은 수정하지 않는다, CLAUDE.md §8.2). 검증 목록 `Project202701_sub01_DEV-02_개발자검증목록.md`의 VERIFIED 결과 기록은 번호만 바꿨다.
- 번호 변경(2026-12-03 사용자 지시): 처음 D-053으로 기록했으나 main의 D-053(개발자별 로컬 DB)·D-054(PostgreSQL 13 이상 호환)와 겹쳐 D-060로 바꿨다. 검증 목록·데이터 사전도 함께 바꿨다.
- 관련: sub01 DEV-02, SCR-04·SCR-05·SCR-17, §4.1~§4.4·§6.1·§6.3, TC-04~06·TC-12, D-047, D-049, D-050, D-052, D-054
- 내용:
  1. DB(V006~V009, 새 migration만 추가하고 V001~V005는 바꾸지 않음). D-054에 따라 PostgreSQL 13 이상에서 동작하게 쓰고, 기본 키 기본값은 `gen_uuid_v7()`(V001 정의)이다. 18 전용 `uuidv7()`은 쓰지 않는다. 함수 EXECUTE 권한은 main의 V002가 `p27_web`에 준다. 그 밖에 쓴 기능(`string_agg ... ORDER BY`, `COLLATE "C"`, `ON CONFLICT`, 부분 유일 인덱스, `FOR UPDATE OF`, `jsonb_typeof`, `pg_column_size`)은 13 이전부터 있다:
     - V006: `product_category`(8개 코드), `product_master`(고유 키 정규화 제조사+제품, 버전 비교 방식 `NUMERIC_DOTTED`·`VENDOR_DEFINED`·`UNSUPPORTED`, 숫자 점일 때만 생략 자리 `ZERO_FILL`·`AS_WRITTEN`), `product_master_history`(append-only 트리거), `product_alias`.
     - V007: `advisory_revision`에 편집·검토·결정·재수신 연결 컬럼, `advisory_draft`(편집본 jsonb 1MB 이하), `product_request`, `vulnerability`(CVE 또는 내부 ID), `vulnerability_internal_seq`, `advisory.internal_vulnerability_id`, `advisory_vulnerability`, `affected_product`(조건 서명·재검토 표시), `affected_product_vulnerability`, `affected_version_rule`.
     - V008: 정정판(`based_on_revision_id`, 정정판은 `receipt_id` NULL, 판 근거 CHECK), 공지당 열린 판 1개·승인판 1개 부분 유일 인덱스, `affected_product` 효력 종료 컬럼.
     - V009: `import_mapping.template_name`.
     - 웹 계정 권한은 컬럼 단위로 필요한 것만 준다. 문법은 소스 검토만 했고 DB 적용은 개발자.
  2. 편집본(SCR-04 편집 탭): 1판·DRAFT·재수신 연결 안 된 판만 처음 열 때 자동 후보를 복사해 만든다(멱등). 원문 줄에 CVE가 있으면 그 CVE, 없으면 공지의 모든 CVE를 적용 CVE로 채운다(D-049-2). 표준 제품은 정규화 이름·별칭으로 사용 중 제품이 정확히 하나일 때만 미리 연결한다. 저장은 `row_version` 확인 후 편집본 갱신(DRAFT만). 다시 추출은 1판 DRAFT만 허용하고, 편집본이 있으면 `candidate_changed`를 표시해 검토 요청을 막는다(편집본 저장 시 해제).
  3. 상태 전이: DRAFT → [검토 요청, 작업자] → REVIEW_REQUIRED → [승인 또는 반려, 관리자] → APPROVED 또는 DRAFT. 보류는 DRAFT·REVIEW_REQUIRED에서(사유 필수), 보류 해제는 DEFERRED → DRAFT. 승인 조건 검사는 검토 요청과 승인 때 같은 함수(`DraftRules.approvalErrors`)를 쓴다. 검사 항목은 다음과 같다.
     - 근거·검토 의견, 원문 출처 없을 때 출처 입력, 수신 행이 미완성(CANDIDATE)이면 불가.
     - 행마다 사용 중 표준 제품, 근거 줄 또는 문구, 적용 CVE(제외 CVE 불가), 조건 또는 설정 확인 필요.
     - 원문만 조건 불가, 계열 추정·확인 필요 표시는 [확인] 필요.
     - 숫자 점 제품은 값 형식·하한 ≤ 상한·계열 안 값 검사.
     - 조건 종류에 맞지 않는 값 불가(DB CHECK와 같음).
     - 제품 행 없는 공지도 승인 가능(D-052-5).
     오류는 400 `VALIDATION_FAILED`와 필드 경로(`products[0].conditions[1].upper` 등).
  4. 승인(관리자): 승인은 advisory lock `advisory-approve` 하나로 직렬화한다(상충 판단과 내부 ID 순번이 다른 승인과 겹치지 않게). 순서는 다음과 같다.
     1. 승인 조건 검사.
     2. 상충 계산.
     3. 정정판이면 이전 승인판을 SUPERSEDED로 바꿈.
     4. APPROVED 전이.
     5. 규칙 저장: CVE 취약점을 upsert하고, CVE 없이 제품 행이 있으면 내부 ID를 쓴다. 내부 ID는 공지에 이미 있으면 재사용하고, 없으면 KST 연도별 순번 `P27-YYYY-NNNN`, 한 해 9999개를 넘으면 승인을 거부(DB CHECK와 서비스 검사). 그다음 제품 행, 행×취약점, 버전 조건을 저장.
     저장 실패 시 전체 롤백.
  5. 상충(D-052-3): 행 조건 서명 = 조건 순서와 원문 문구를 뺀 정규화 값(설정 확인 필요 포함). 같은 공지의 같은 CVE·제품 행은 OR이므로 판별로 서명을 정렬·연결해 비교한다. 다른 공지의 승인판(효력 종료 행 제외)과 다르면 상충이다. 승인 때 상충이 있으면 409 `CONFIRMATION_REQUIRED` 후 관리자 확인과 사유(결정 메모)가 있어야 승인된다. 취약점 목록의 상충 표시도 같은 규칙(SQL `string_agg ... ORDER BY ... COLLATE "C"`)이다.
  6. 재수신 연결(D-052-2): 1판·DRAFT 또는 DEFERRED·이미 연결 안 됨·자신에게 연결된 다른 행이 없음·대상 공지가 같은 공지 후보 목록에 있음·대상이 다른 공지이고 대상 자신도 연결 행이 아님일 때만 연결한다. 연결 행은 편집·승인·다시 추출하지 않고 목록 상태 필터 `LINKED`("재수신")로 보이며 다른 상태 필터에서는 빠진다. 연결해도 판 상태는 바꾸지 않으며, [연결 취소]는 연결 정보만 지운다.
  7. 정정(SCR-05 [수정 후보 생성], 작업자): 승인판의 `row_version`을 확인하고 열린 판이 없을 때 다음 판 번호로 DRAFT 판을 만든다. 이때 편집본은 승인판 편집본에서 효력 종료한 제품 행을 빼고 복사하고, 검토 의견은 비운다. 정정판은 원문이 공지의 처음 수신 행이므로 목록·상세는 공지의 최신 판을 보이고, 자동 후보는 1판 것을 보인다. 화면 상태 이름은 SUPERSEDED를 "이전 승인판"으로 표시한다.
  8. 효력 종료(D-052-4): 관리자, 사유 필수, APPROVED 판의 효력 종료 안 된 행만. 삭제하지 않는다.
  9. 표준 제품(D-050): 등록·수정은 정규화 이름 advisory lock과 유일 제약으로 중복을 막는다(409 `DUPLICATE_RESOURCE`). 버전 규칙(비교 방식·생략 자리)을 바꾸면 효력 있는 승인 규칙 수와 새 형식에 맞지 않는 규칙 수를 미리 보인다. 영향이 있으면 사유가 필수이고, 맞지 않는 규칙은 `rereview_required`로 표시하며 이력은 `SCHEME_CHANGE`다. 사용 중지해도 기존 승인 규칙은 그대로다.
     - 별칭: 같은 제품에 같은 별칭이 있으면 409이고, 다른 사용 중 제품과 이름이 겹치면 409 `CONFIRMATION_REQUIRED` 후 확인해서 등록한다.
     - 등록 요청: 같은 판·같은 이름의 대기 요청이 있으면 기존 요청을 돌려준다. 등록 완료는 사용 중 제품 연결과 선택적 별칭 추가, 반려는 사유 필수다.
  10. 헤더 매핑 탭(D-052-8): 양식 목록(지문별 대표 버전), 버전 목록, 이름(100자, 제어문자 불가, 빈 값은 지움), 사용 중지, 이전 버전 다시 사용(현재 사용 중 버전을 먼저 끔). 지문별 advisory lock을 쓰고 감사는 `IMPORT_MAPPING_UPDATE`다. 추출 규칙 버전 탭은 판의 `rules_version`별 집계만 읽는다.
  11. 영속 행 클래스: 새 Mapper 결과 행(`DraftRows`, `ProductRows`, `VulnerabilityRows`, `MappingRows`)은 공개 필드 정적 중첩 클래스로 두고 MyBatis 필드 주입을 쓴다(기존 getter/setter 행 클래스와 다름, 읽기 전용 전달 객체라 단순화). jsonb는 `::text`로 읽는다. 모든 SQL 값은 `#{}` 바인딩이고 `${}`는 쓰지 않는다. LIKE는 `LikePatterns` + `ESCAPE '\'`다.
  12. API:
      - 편집·검토: `GET·POST·PUT /api/v1/advisory-revisions/{id}/draft`, `POST .../{id}/submit|approve|reject|defer|reopen|link|unlink|product-requests`, `POST /api/v1/advisories/{advisoryId}/corrections`.
      - 취약점: `GET /api/v1/vulnerabilities`(조건 q·reportMonth·source·state ACTIVE/CONFLICT/REREVIEW/ENDED·identifierType), `GET /{id}`, `GET /{id}/revisions`, `POST /api/v1/affected-products/{id}/retire`.
      - 제품: `GET /api/v1/product-categories`, `GET /api/v1/products?q=`(작업자, 20건), `/api/v1/admin/products`·`product-aliases`·`product-requests`(관리자).
      - 양식: `/api/v1/admin/import-mappings`, `/api/v1/admin/extraction-rules-versions`.
      - 권한: 조회는 읽기 전용 이상, 편집·검토 요청·보류·연결·정정·등록 요청은 작업자 이상, 승인·반려·효력 종료·설정은 관리자(`/api/v1/admin/**`는 URL 수준에서도 관리자).
  13. 화면·메뉴:
      - 추출 검토(`/vuln/advisories/review`): 편집 탭(CVE 추가·제외 사유, 제품 행·조건 표·표준 제품 선택·등록 요청, 상충, 재수신 행, 상태별 버튼)과 비교 탭(편집본 대 자동 후보, 정정판이면 이전 승인판)을 추가했다. 같은 공지 후보 표에 [재수신으로 연결]이 생기고, 저장 안 한 편집이 있으면 이동 전에 확인한다.
      - 취약점 목록(`/vuln/vulnerabilities`, 메뉴 "공지 > 취약점 목록"): 목록, 규칙·출처·판 이력, 효력 종료, 수정 후보 생성. 목록 열은 SCR-05 와이어프레임대로 취약점 ID·제품·영향 범위 요약·해결 버전·출처 수·상태다. 영향 범위 요약은 화면에 보이는 취약점(최대 100개)의 효력 있는 승인 조건을 한 번 더 조회해(제품·조건이 같은 것은 하나, 최대 3개와 전체 수) 상세와 같은 문구로 보인다(main 병합 후 설계 대조로 추가, 2026-12-03).
      - 취약점 설정(`/vuln/settings`, 메뉴 "관리 > 취약점 설정", 관리자): 표준 제품·제품 별칭·등록 요청(대기 건수)·헤더 매핑·추출 규칙 버전 탭.
      - 서버 값은 모두 `textContent`로 넣고 인라인 style은 쓰지 않는다(CSP).
  14. 감사: `ADVISORY_DRAFT_CREATE`, `ADVISORY_DRAFT_SAVE`, `ADVISORY_SUBMIT`, `ADVISORY_APPROVE`, `ADVISORY_REJECT`, `ADVISORY_DEFER`, `ADVISORY_REOPEN`, `ADVISORY_LINK`, `ADVISORY_UNLINK`, `ADVISORY_CORRECTION_CREATE`, `VULN_RULE_RETIRE`, `PRODUCT_STATUS_CHANGE`, `PRODUCT_ALIAS_STATUS_CHANGE`, `PRODUCT_REQUEST_CREATE`, `PRODUCT_REQUEST_RESOLVE`, `IMPORT_MAPPING_UPDATE`. 대상 `ADVISORY`, `AFFECTED_PRODUCT`, `PRODUCT_REQUEST`, `IMPORT_MAPPING`. detail에는 ID·건수·상태만 넣고 공지 문구는 넣지 않는다.
  15. 단위 테스트(AI 작성·실행, 가상 데이터): `DraftRulesTest` 18, `ProductRulesTest` 8, `NumericVersionsTest` 4, `ProductNamesTest` 3, `PageRulesTest` 4, `VulnerabilityServiceRulesTest` 6, `InternalIdentifierTest` 1(새 44개).
- 영향 범위:
  - migration·공통: V006~V009, common(`AuditAction`·`AuditObjectType`, `code.vuln` enum 3개).
  - persistence: Mapper 4개(신규 3, `ImportMappingMapper` 확장), `AdvisoryExtractionMapper.xml`(최신 판·재수신 기준).
  - web: `product`·`vulnerability`·`support` 패키지, advisory 편집·승인 서비스와 API, 화면 컨트롤러 2개, `NavItem`.
  - 화면: JSP 3개(review 수정, 신규 2), JS 3개 신규·1개 수정, `app.css`.
  - 문서: DB 데이터 사전, `Doc/DB/sql` 사본.
- 검증: 단위 테스트 AI 실행 `mvn -o -pl web -am test` 166개 통과(실패 0, 건너뜀 0, main 병합 후 2026-12-03). Mapper XML 구문, 인터페이스-XML id 대응, `${}` 미사용, resultType 클래스 존재는 AI가 정적으로 확인했다. 앱 기동·DB 적용·화면 동작은 NOT_RUN(개발자 수행 예정): `Doc/CheckList/Project202701_sub01_DEV-02_개발자검증목록.md`. 별도 취약점 점검 DEFERRED
- 롤백: 코드 되돌림. V006~V009 적용 후에는 새 migration으로 되돌린다(승인 규칙·감사 연결 데이터는 삭제하지 않음)
- 결정자: Claude Code(세부 구현)

---

## D-061 관리자 요청 목록 화면(검토 요청·등록 요청)과 추출 검토 화면 보완

- 날짜: 2026-12-03
- 상태: 구현 기록 (IMPLEMENTED, 개발자 검증 대기). 사용자 지시에 따른 화면·메뉴 변경
- 사용자 지시(2026-12-03):
  - "공지추출검토 오른쪽 탭(원문·추출 결과·편집…)과 하단 버튼은 아래로 내려도 보이게 고정, 비교 탭에 제조사/제품명 변경 표시, 편집 탭에 출처 자동 기입"
  - "관리 아래에 요청 목록을 따로 만들어 등록 요청과 검토 요청을 두고, 모든 관리자 승인은 여기서 관리"
- 관련: sub01 SCR-04·SCR-05·SCR-17, D-049, D-052, D-060(13항 화면·메뉴 중 설정 화면의 등록 요청 탭을 이 결정으로 옮김)
- 내용:
  1. 추출 검토 화면(SCR-04):
     - 오른쪽 탭 머리줄은 스크롤해도 위에 고정(`tabs--sticky`), 편집 탭 하단 버튼 줄은 아래에 고정(`sticky-actions`).
     - 비교 탭: 편집본에서 제조사·제품 원문 이름을 바꾸면 "후보: … / 편집본: …"으로 바뀐 표시를 하고, 정정판의 이전 승인판 비교에도 "원문 이름: A → B"를 보인다. 비교 탭을 열 때마다 현재 편집 내용으로 다시 그린다.
     - 편집 탭 출처: 원문 출처(200자 이하)를 입력란에 미리 채운다. 서버는 입력값이 비었거나 원문 출처와 같으면 따로 저장하지 않는다(`DraftRules.sourceOverride`). 원문 출처가 그대로 효력을 갖는다.
  2. 관리 > 요청 목록(`/vuln/requests`, 메뉴 "관리" 묶음 첫 항목, 관리자만):
     - [검토 요청] 탭: 검토 요청(REVIEW_REQUIRED) 상태이고 재수신으로 연결되지 않은 판을 먼저 요청한 순서로 보인다. 열은 요청 시각·요청자, 기준월, 제목, 판(정정 여부), CVE 수(제외 뺌), 제품 행 수, 이 판의 처리 대기 등록 요청 수.
     - 행을 고르면 오른쪽에 편집본(CVE, 영향 제품·조건·해결 버전·근거, 상충)을 읽기 전용으로 보이고 [승인](상충 있으면 확인·사유 필수)·[반려](사유 필수)를 한다. 표준 제품 미연결 행이 있으면 승인 불가 안내를 보인다. 추출 검토 화면으로 가는 링크를 둔다.
     - [등록 요청] 탭: 취약점 설정 화면에 있던 표준 제품 등록 요청 처리(등록 완료·반려)를 그대로 옮겼다. 처리하면 검토 요청 탭의 대기 수도 다시 읽는다.
     - 주소 `?revision=<판 ID>`이면 그 판을 바로 연다.
  3. 추출 검토 편집 탭에서 관리자 [승인]·[반려] 버튼과 승인 대화상자를 뺐다. 검토 요청 상태이면 "관리 > 요청 목록에서 승인·반려" 안내를 보이고, 관리자에게는 요청 목록으로 가는 링크를 준다. 작업자의 [검토 요청]·[추가자료 필요]·[다시 열기]는 편집 탭에 그대로 둔다.
  4. 취약점 설정 화면에서 등록 요청 탭을 뺐다(표준 제품·제품 별칭·헤더 매핑·추출 규칙 버전만). 두 관리자 화면이 같이 쓰는 목록·제품 선택기·한 줄 입력·탭 코드는 `admin-common.js`로 옮겼다.
  5. API(신규, `/api/v1/admin/**`라 URL 수준에서도 관리자, 서비스에도 `hasRole('ADMIN')`):
     - `GET /api/v1/admin/review-requests?page&size`(PageRules 20/50/100), `GET /api/v1/admin/review-requests/pending-count`.
     - 승인·반려는 기존 `POST /api/v1/advisory-revisions/{id}/approve|reject`를 그대로 쓴다(상태·`expectedRowVersion` 검사, 409, 감사 기록 변화 없음).
  6. 쿼리: `AdvisoryDraftMapper.countReviewRequests`·`selectReviewRequests`(모두 `#{}` 바인딩, LIMIT/OFFSET 바인딩). 편집본 jsonb는 배열일 때만 센다. 새 migration 없음.
- 영향 범위:
  - persistence: `DraftRows.ReviewRequestRow`, `AdvisoryDraftMapper`(.java·.xml).
  - web: `AdvisoryDraftService.reviewRequests·reviewRequestCount`, `DraftViews.ReviewRequestView`·`ReviewState.originSource`, `DraftRules.sourceOverride`, `AdvisoryDraftApiController`, 신규 `AdminRequestPageController`, `NavItem.REQUESTS`.
  - 화면: 신규 `vuln/requests/requests.jsp`·`vuln-requests.js`·`admin-common.js`, 수정 `review.jsp`·`settings.jsp`·`advisory-draft.js`·`advisory-review.js`·`vuln-settings.js`·`app.css`.
- 검증: 단위 테스트 AI 실행 `mvn -o -pl web -am test` 169개 통과(실패 0, 건너뜀 0). 새 테스트 `DraftRulesTest.sourceOverrideKeepsOnlyValuesDifferentFromOrigin`, `NavItemTest` 2개. JS는 `node --check` 구문 확인만 했다. 화면·DB 조회·승인 흐름은 NOT_RUN (개발자 수행 예정).
- 롤백: 코드 되돌림(DB 변경 없음).
- 결정자: 박소명(화면 구성 지시), Claude Code(세부 구현)

---

## D-062 제품 등록 요청에 표준 제품 정보를 함께 받고, 승인하면 바로 등록

- 날짜: 2026-12-03
- 상태: 사용자 결정 + 구현 기록 (IMPLEMENTED, 개발자 검증 대기)
- 사용자 지시(2026-12-03): "등록 요청은 표준 제품을 등록하는 것이고 표준 제품 등록은 관리자 승인을 받기로 했는데, 승인할 때 표준 제품을 연결하는 것이 어색하다. 등록 요청할 때 표준 제품 필수 정보와 메모를 입력하고, 승인하면 바로 등록되게."
- 관련: sub01 SCR-04·SCR-17, §6.1(product_master), D-047-6(일부 대체), D-050, D-052-7, D-061
- D-047-6과의 관계: 표준 제품은 여전히 관리자 승인으로만 생기고, 등록 뒤 작업자가 편집 탭에서 표준 제품을 검색해 연결하는 흐름도 그대로다(관리자 승인으로 편집본에 자동 연결하는 안은 구현 후 사용자 지시로 뺐다, 아래 4).
- 내용:
  1. 등록 요청(작업자, 추출 검토 편집 탭 [등록 요청]): 원문 제조사·제품명(행 값 그대로)과 함께 등록할 표준 제품의 제조사명·제품명(원문으로 미리 채움)·분류·버전 비교 방식·생략 자리 처리(숫자 점일 때)를 필수로, CPE·PURL을 선택으로, 메모를 적는다. 서버는 표준 제품 등록과 같은 규칙(`ProductRules.errors`)으로 검사하고, 같은 정규화 이름의 표준 제품이 이미 있으면 409(검색해 연결하라는 안내)로 거부한다. 같은 판·같은 원문 이름의 대기 요청이 있으면 그 요청을 돌려준다(기존 멱등 유지).
  2. 승인(관리자, 관리 > 요청 목록 > 등록 요청 탭 [승인]): 대화상자에 요청 정보가 채워지고 관리자가 고칠 수 있다.
     - "요청 내용으로 표준 제품 등록"(CREATE): 그 값으로 표준 제품을 등록한다(관리자 등록과 같은 검사·이름 잠금·이력·감사 `PRODUCT_CREATE`). 같은 이름이 있으면 409이고, 관리자가 "이미 있는 표준 제품에 연결"(LINK)로 바꿔 처리한다.
     - 원문 이름이 표준 제품명과 다르고 [별칭 함께 등록]이 켜져 있으면 원문 이름을 별칭으로 추가한다.
     - 반려(REJECT)는 사유 필수로 그대로다. API action 값은 `CREATE`·`LINK`·`REJECT`(이전 `REGISTER`는 `LINK`로 바뀜).
  3. V010 전 요청(제안 정보 없음)은 승인 대화상자에 원문 이름만 채워지고 관리자가 나머지를 입력한다.
  4. 편집본 자동 연결은 하지 않는다(2026-12-03 사용자 지시 "저 부분은 빼줘"로 구현 후 제거). 승인 응답은 처리한 요청 정보다.
  5. DB: V010 `product_request`에 `vendor_name`, `product_name`, `category_code`(FK product_category), `version_scheme`, `omitted_component`, `cpe`, `purl` 추가. `ck_product_request_proposal`은 제안 값이 모두 없거나(V010 전 요청) 필수 값을 모두 갖추게 하고(NULL이 섞여 통과하지 않도록 IS NOT NULL 명시) 형식은 V006 `product_master`와 같다. 웹 계정에는 새 컬럼 INSERT 권한만 준다. 적용된 V001~V009는 바꾸지 않았다.
- 영향 범위:
  - migration: V010(사본 `Doc/DB/sql`), 데이터 사전 `product_request`, DB 환경 명세 V001~V010.
  - persistence: `ProductMapper`(insertRequest, requestColumns), `ProductRows.RequestRow`.
  - web: `ProductService`(createRequest, resolveRequest, insertProduct 공통화), `ProductRules.isEmpty·sameName`, `ProductModels`(RequestView.proposal, ResolveCommand.input), `AdvisoryDraftService.requestProduct`, API 두 곳.
  - 화면: `review.jsp`·`advisory-draft.js`(등록 요청 대화상자), `requests.jsp`·`vuln-requests.js`(등록할 표준 제품 열, 승인 대화상자).
- 검증: 단위 테스트 AI 실행 `mvn -o -pl web -am test` 171개 통과(실패 0, 건너뜀 0, 자동 연결 제거 후). 새 테스트 `ProductRulesTest` 2개(sameName, isEmpty). JS는 `node --check`만. V010 적용·화면·승인 흐름은 NOT_RUN (개발자 수행 예정, 검증 목록 A2·A3·C9·G1·G2·G2-1·G2-2).
- 롤백: 코드 되돌림. V010 적용 후에는 새 migration으로 컬럼·제약을 지운다(요청 데이터는 남김).
- 결정자: 박소명(요청·승인 방식 지시, 자동 연결 제외), Claude Code(세부 구현)

## D-063 sub01 DEV-03 착수 결정 (조직·시스템·자산·설치 제품·공통코드)

- 날짜: 2026-12-04
- 상태: 결정 (2026-12-04 사용자 결정 "전부 권장안으로 하자 DEV-03 다 해라")
- 관련: sub01 DEV-03, SCR-07·SCR-08·SCR-17(공통코드), §2.1·§2.2·§4.3·§5.1·§6.1·§6.3, TC-07·TC-08, D-033, D-047-10, D-050, D-052-8, D-062
- 결정:
  1. 진행: DEV-03-01 조직·시스템(SCR-07) → DEV-03-02 자산·설치 제품 수동 입력(SCR-08) → DEV-03-03 공통코드 탭(SCR-17)을 한 번에 구현한다. 개발자 검증 목록은 `Doc/CheckList/Project202701_sub01_DEV-03_개발자검증목록.md` 하나로 만든다.
  2. 조직 구조: 회사 > 팀 > 시스템 3단 고정(팀 없이 회사 바로 아래 시스템 불가). 이관은 시스템을 다른 팀(다른 회사의 팀 포함)으로 옮기는 것만 허용하며 시스템 ID·코드는 바뀌지 않는다. 팀 자체의 회사 이관은 두지 않는다.
  3. 삭제: 하위 항목(회사→팀, 팀→시스템, 시스템→자산, 자산→설치 제품)이 없을 때만 관리자가 물리 삭제한다. 있으면 409로 거부하고 상태 변경으로 안내한다. 설치 제품은 삭제하지 않고 상태(폐기)로만 관리한다.
  4. 시스템 중지·폐기: 소속 자산·설치 제품 수를 보여 주고 확인을 받은 뒤 시스템 상태만 바꾼다(사유 필수). 자산 상태는 자동으로 바꾸지 않는다. 신규 점검 제외는 시스템 상태로 판단하고(DEV-05), 과거 결과는 그대로 조회한다.
  5. 권한: 회사·팀·시스템·자산·설치 제품 등록·수정·상태 변경은 작업자 이상, 삭제와 공통코드 관리는 관리자, 조회는 조회자·감사자.
  6. 조직 범위 인가: 이번에는 역할만 검사하고 모든 조직을 조회할 수 있게 한다. 사용자별 회사·팀 범위 제한은 운영 적용 전에 따로 결정한다(미결정 항목 유지).
  7. OS: 자산 OS는 설치 제품 행(분류 OS)으로 저장해 점검 대상에 포함한다. 자산 목록의 OS 칸은 그 행을 보여 줄 뿐 따로 저장하지 않는다.
  8. 임시 논리 자산: 자산 유형 `LOGICAL`로 만든다. 논리 자산의 설치 제품은 [실제 자산으로 이동](같은 시스템의 실제 자산)으로 옮기고 이동 내역을 이력에 남긴다.
  9. 표준 제품 없는 설치 제품: 원문 제조사·제품명으로 저장하고 "미매핑"으로 표시한다(점검에서는 확인 필요). 작업자는 제품 등록 요청(D-062)을 남길 수 있다. 원문 이름이 여러 표준 제품에 맞으면 자동으로 연결하지 않고 "확인 필요"로 둔다.
  10. 버전: 원본 문자열을 그대로 저장한다. 미확인은 NULL+UNKNOWN이며 0이나 "최신"으로 저장하지 않는다. 표준 제품 버전 비교 방식과 형식이 맞지 않으면 저장은 하고 "비교 불가" 경고만 보인다(점검에서는 확인 필요).
  11. 설치 제품 상태: 사용·미사용·폐기와 점검 포함(Y/N)을 따로 둔다. 점검 제외는 사유 필수, 미사용은 근거 필수(§4.3 미사용 판정 근거). 확인일은 날짜 또는 "미상" 명시가 필수다.
  12. 공통코드 탭: 공통코드 테이블로 관리하는 것은 제품 분류(V006 `product_category`)와 자산 유형 두 가지다. 환경(운영/개발/검증/DR)·운영 상태·중요도는 enum 고정. 코드 값은 바꿀 수 없고 라벨·순서만 수정하며 삭제는 없다. 비활성은 사용 중 건수를 보여 주고 허용하며, 기존 데이터는 그대로 두고 신규 선택 목록에서만 뺀다.
  13. 목록 정렬: DEV-03에서 새로 만드는 목록(시스템, 자산)에 허용 필드 정렬을 적용한다. DEV-01/02 기존 목록은 DEV-09에서 맞춘다.
- AI 진행 사항(질문 없이 적용):
  1. migration은 V011(조직·시스템), V012(자산·설치 제품), V013(공통코드 관리)으로 추가한다. 테이블 이름은 §6.1(`company`, `organization_team`, `system_master`, `asset`, `asset_software`, `asset_history`, `asset_software_history`)을 쓰고, 조직 변경 이력은 `organization_history`(append-only)에 남긴다. PK는 `gen_uuid_v7()`.
  2. 표시 코드 `SYS-000001`, `AST-000001`은 DB 시퀀스로 만든 불변 순번이다. 이름 중복은 부모 범위 안에서 정규화한 이름(NFKC·소문자·공백 정리, 표준 제품과 같은 규칙)으로 검사하고, 공백·기호만 다른 비슷한 이름은 경고만 한다.
  3. 같은 시스템 안에서 호스트명이 겹치면 409, 다른 시스템에 같은 호스트명이 있으면 경고만 한다. IP는 여러 개(최대 16)를 형식 검사·정규화해 저장하고 식별 키로 쓰지 않는다. 포트는 1~65535(최대 16).
  4. `instance_key`는 서버가 만든다(표준 제품 또는 원문 제조사·제품명, 설치 경로, 패키지명의 정규화 값 SHA-256). 같은 자산 안에서 겹치면 409(설치 경로·패키지명으로 구분 안내).
  5. 수동 입력은 `POST /api/v1/inventory/manual` 공통 DTO로 만들어 DEV-04 엑셀 입력이 재사용하게 하고 값의 출처(MANUAL/XLSX/COLLECTOR)를 기록한다.
  6. 동시 수정은 `row_version`(expectedRowVersion)으로 막고 충돌 시 409. 과거 점검 스냅샷 동결은 DEV-05 `check_run`에서 하고, DEV-03은 ID 불변과 변경 이력까지 맡는다.
  7. SCR-07 수집기 다운로드 링크, SCR-08 [엑셀 등록]·[JSON 등록]은 DEV-03에서 숨긴다(DEV-04/07에서 추가).
  8. 메뉴: "대상 > 회사·팀·시스템"(`/vuln/systems`), "대상 > 자산·제품"(`/vuln/inventory`), 취약점 설정에 [공통코드] 탭.
  9. API 경로: 회사·팀·시스템은 설계서대로 `/api/v1/companies`, `/api/v1/teams`, `/api/v1/systems`. 자산·설치 제품은 보류 계획 컨트롤러(`/api/v1/assets`, `legacy-assets` 프로필)와 겹치지 않게 `/api/v1/inventory/assets`, `/api/v1/inventory/software`, `/api/v1/inventory/manual`을 쓴다(설계서 `POST /assets`, `PATCH /software/{id}/status`에 대응).
- 영향 범위: migration V011~V013, persistence(inventory 패키지), web(inventory 패키지·API·화면 2개·설정 탭), 메뉴, 경로 인가(감사자 조회), 개발자 검증 목록
- 검증: `Doc/CheckList/Project202701_sub01_DEV-03_개발자검증목록.md` (구현 기록 D-064)
- 롤백: 착수 전 결정이므로 결정 기록 갱신
- 결정자: 박소명

## D-064 sub01 DEV-03 구현 기록 (조직·시스템·자산·설치 제품·공통코드)

- 날짜: 2026-12-04
- 상태: 구현 기록 (IMPLEMENTED, 개발자 검증 대기)
- 관련: D-063(결정 전부 적용), sub01 DEV-03, SCR-07·SCR-08·SCR-17, TC-07·TC-08, 검증 목록 `Doc/CheckList/Project202701_sub01_DEV-03_개발자검증목록.md`
- 구현 내용:
  1. migration: V011 `company`·`organization_team`·`system_master`(시퀀스 `SYS-000001`)·`organization_history`, V012 `asset_type`(초기 6개, `LOGICAL` 예약)·`asset`(시퀀스 `AST-000001`)·`asset_history`·`asset_software`·`asset_software_history`, V013 `product_category` 예약·잠금 컬럼(`OS` 예약)과 `code_history`. 이력 테이블은 append-only 트리거, 웹 계정은 컬럼 단위 권한(표시 코드·팀의 회사 UPDATE 권한 없음). 적용된 V001~V010은 바꾸지 않았다. 사본 `Doc/DB/sql`, 데이터 사전·환경 명세 갱신.
  2. API (`/api/v1`): `GET /org/tree`, 회사 `/companies`, 팀 `/teams`, 시스템 `/systems`(목록·상세·POST·PUT·`PATCH /{id}/status`·`DELETE ?expectedRowVersion=`), 자산 `/inventory/assets`(목록·상세·POST·PUT·PATCH status·DELETE), 설치 제품 `GET /inventory/software/{id}`·`POST /inventory/manual`(등록·수정 공통 DTO, 출처 MANUAL)·`PATCH /inventory/software/{id}/status`·`POST /inventory/software/{id}/move`, 공통코드 `GET /codes/{group}`·`/admin/codes/{group}[/{code}[/status]]`(group: `product-category`, `asset-type`).
  3. 권한: 서비스 `@PreAuthorize`로 조회는 VIEWER·AUDITOR, 등록·수정·상태는 OPERATOR, 삭제·공통코드는 ADMIN. 감사자 조회를 위해 `SecurityConfiguration`에 GET 경로 인가(`INVENTORY_READ_PATHS`)를 추가했다. 쓰기는 CSRF 검증 그대로.
  4. 업무 규칙: 이름 정규화 중복 409·비슷한 이름 경고, 시스템 이관(MOVE 이력, 대상 팀·회사 사용 중), 폐기 시스템에 자산 등록·이관 409(SYSTEM_RETIRED), 하위 항목이 있으면 삭제 409(HAS_CHILDREN), 같은 시스템 호스트명 409·다른 시스템 경고, IP 정규화(RFC 5952, 최대 16), 자산 등록 시 OS를 분류 OS 설치 제품 행으로 저장, 설치 제품 표준 제품 매핑(선택 제품은 사용 중이어야 함, 미선택이면 별칭·이름 일치 1개만 자동 연결, 0개 UNMAPPED, 여러 개 AMBIGUOUS), 버전 원문 보존·미확인 NULL·숫자 점 형식 불일치 "비교 불가" 경고, `instance_key` 서버 생성(SHA-256), 자산당 설치 제품 1,000개 상한, 미사용 근거·점검 제외 사유·확인일(또는 미상) 필수, 논리 자산에서 같은 시스템 실제 사용 중 자산으로만 이동, 설치 제품이 있는 실제 자산은 LOGICAL로 못 바꿈. 공통코드는 코드 불변·예약 코드 사용 중지 409(RESERVED)·사용 중 코드 사용 중지는 건수 확인(CONFIRMATION_REQUIRED) 후 허용. 모든 변경은 `expectedRowVersion` 확인(불일치 409)과 이력·감사 기록을 같은 트랜잭션에서 한다.
  5. 화면: `vuln/inventory/systems.jsp`·`systems.js`(조직 트리·시스템 목록·상세·대화상자), `vuln/inventory/inventory.jsp`·`inventory.js`(자산 목록·상세·설치 제품·이력·이동), 공통 `inventory-common.js`, 코드 라벨 `code-labels.jspf`, 취약점 설정 [공통코드] 탭(`vuln-settings-codes.js`). 서버 값은 textContent로만 넣는다. [엑셀 등록]·[JSON 등록]·수집기 다운로드는 두지 않았다(D-063 AI-7). 메뉴 "대상 > 회사·팀·시스템", "대상 > 자산·제품".
  6. 목록 정렬은 공통 `SortRules`(허용 필드만, Mapper `<choose>` 고정 SQL)로 시스템·자산 목록에 적용했다. 기존 DEV-01/02 목록은 DEV-09에서 맞춘다(D-063-13).
- 변경 파일:
  - common: `AuditAction`, `AuditObjectType`, `code/vuln`의 `AssetStatus`·`CodeGroup`·`InventorySource`·`OrganizationStatus`·`SoftwareMappingStatus`·`SoftwareStatus`·`SystemCriticality`·`SystemEnvironment`·`SystemStatus`·`VersionStatus`(신규)
  - persistence `inventory`: `OrganizationMapper`, `InventoryMapper`, `CodeMapper`(Java·XML), `InventoryRows`, `InventoryWrites`(신규)
  - web: `inventory` 패키지(`OrganizationRules`·`AssetRules`·`SoftwareRules`·`CodeRules`·`InventoryModels`·`InventorySupport`·`OrganizationService`·`InventoryService`·`CodeService`, 신규), `api/inventory`(컨트롤러 3개, 신규), `InventoryPageController`(신규), `support/SortRules`(신규), `ProductRules`(`validCpe`·`validPurl` 공개), `NavItem`, `SecurityConfiguration`, `VulnSettingsPageController`(주석), JSP 3개·JSPF 1개, JS 4개(신규)·`vuln-settings.js`, `settings.jsp`, `app.css`
  - 테스트: `OrganizationRulesTest`, `AssetRulesTest`, `SoftwareRulesTest`, `CodeRulesTest`, `SortRulesTest`, `InventoryMapperXmlTest`(신규), `NavItemTest`(1개 추가)
- 검증: 단위 테스트 AI 실행 `mvn -o -pl web -am test` → 215개 통과(실패 0·오류 0·건너뜀 0, BUILD SUCCESS). `InventoryMapperXmlTest`는 DB 없이 Mapper XML 구문, 인터페이스 메서드와 statement 대응, 표본 인자로 만든 SQL의 `#{}` 경로를 확인한다(실제 SQL 실행·컬럼명·권한은 확인하지 못함). INSERT/UPDATE 컬럼과 V011~V013 컬럼 권한은 소스로 대조했다. JS는 `node --check`. migration 적용·화면·권한은 NOT_RUN (개발자 수행 예정, 검증 목록 A~H).
- 제한: 조직 범위 인가는 역할만 검사한다(D-063-6, 미결정 유지). 과거 점검 스냅샷 동결은 DEV-05. 엑셀·JSON 입력은 DEV-04·DEV-07이 `POST /inventory/manual`과 같은 DTO·규칙을 재사용한다.
- 롤백: 코드 되돌림. V011~V013 적용 후에는 새 migration으로 테이블·컬럼을 지운다(적용된 migration은 수정하지 않는다).
- 결정자: 박소명(D-063 결정), Claude Code(세부 구현)

## D-065 sub01 DEV-01 완성도 보완 (업로드 실패 기록, 헤더 중복 경고, 원본 셀 보존 확장, 수신 행 상세 외)

- 날짜: 2026-12-04
- 상태: 구현 기록 (IMPLEMENTED, 개발자 검증 대기). 2026-12-04 사용자 지시 "A·B·C 중 DB 변경이 없는 항목부터 진행해주고 2번 실패 기록도 함께 해줘"(DEV-01 점검 결과 A·B·C 목록)
- 관련: sub01 DEV-01-01~03, SCR-02·SCR-03·SCR-06, §4.1·§4.4, TC-02·TC-03·TC-05, D-039-3, D-040(1·4·10항 보완), D-042, D-044, 검증 목록 `Doc/CheckList/Project202701_sub01_DEV-01-04_개발자검증목록.md`
- 내용:
  1. 업로드 실패 기록(SCR-06 "파일 처리 오류를 추적"): 파일 내용 검사에서 거부된 업로드(XLSX 아님·암호·매크로·손상·내용 없음·시트/행/열 한도)는 파일을 저장하지 않고 `upload_batch` `FAILED` 행(`failure_reason` 코드, 크기·SHA-256·기준월·파일명·요청 키)과 `IMPORT_UPLOAD` FAILURE 감사(종류·기준월·상태·크기·사유, 파일명·내용 없음)를 남긴다. 업로드 요청은 400으로 롤백되므로 `UploadFailureRecorder`가 별도 트랜잭션(REQUIRES_NEW)으로 저장한다. 기록에 실패해도 사용자에게는 같은 400을 주고 로그만 남긴다. 같은 요청 키로 다시 보내면 같은 400(같은 사유)을 돌려준다. 크기 초과·빈 파일·입력 오류는 파일을 받기 전 거부라 기록하지 않는다(D-040-10 유지). migration V014: `failure_reason` 컬럼, `ck_upload_batch_duplicate`를 `ck_upload_batch_file_presence`(FAILED도 파일 없음 허용)로 바꾸고 `ck_upload_batch_failure_reason` 추가, 웹 계정 INSERT 권한. V006이 이미 있어 번호는 V014다.
  2. 확정 적재 후 안내: "추출(다음 단계)은 이후 제공" 문구를 지우고 [추출 검토로 이동](`/vuln/advisories/review?batchId=`)·[업로드 상세 보기]를 둔다.
  3. 헤더 검토 경고(SCR-03 "중복 열 검토"): 헤더 응답에 `warnings`를 더한다. 같은 정규화 이름의 헤더가 여러 열이면 `DUPLICATE_HEADER`, 한 표준 필드의 별칭에 맞는 열이 여럿이면 `AMBIGUOUS_FIELD`(열 문자 포함). 별칭 제안은 맞는 열이 정확히 하나인 필드만 한다(이전에는 첫 열을 조용히 골랐다). 저장 양식·이전 매핑 제안 순서는 그대로다. 확정을 막지는 않는다.
  4. 원본 셀 보존 확장(§4.1 "원본 셀 보존"): `raw_cells` 항목에 원래 값 `r`(숫자·날짜·참거짓·오류가 표시값과 다를 때), 수식 원문 `x`, 저장된 수식 결과 없음 `k:false`를 더한다(없으면 생략, 스키마 변경 없음). 저장된 결과가 없는 수식은 POI가 0으로 읽으므로 값 없음으로 보고, 매핑한 열이면 경고 `FORMULA_NO_CACHED_VALUE`를 남긴다. 업로드 분석·헤더 후보·헤더 행에서도 값으로 쓰지 않는다. 수식은 계속 계산하지 않는다.
  5. 수신 행 상세: `GET /api/v1/advisory-imports/{id}/receipts/{receiptId}`(조회자 이상). 표준 필드 전체(날짜 해석 결과 포함)와 원본 셀 전체(열 문자, 적재 때 매핑한 필드, 표시값, 유형, 원래 값·수식·병합 표시). 다른 업로드의 수신 행이면 404. 업로드 상세 수신 행 표의 [보기]가 대화상자로 보인다. 목록 응답 `ReceiptItem`에 `id`를 더했다.
  6. 떠나기 전 확인: 업로드 화면은 파일을 고르고 올리지 않았을 때, 매핑 화면은 매핑을 바꾼 뒤 또는 미리보기 후 확정 전일 때 `beforeunload` 확인.
  7. 업로드 화면 끌어다 놓기: 파일 입력 둘레에 놓을 곳을 표시한다. 한 개만 받고, 영역 밖에 놓은 파일은 브라우저가 열지 않게 막는다. 검사는 선택 입력과 같다.
  8. 이력 목록 정렬: `sort=createdAt|reportMonth|filename|committedAt,asc|desc`(기본 `createdAt,desc`, 다른 값은 400 `sort`). Mapper는 허용 코드별 고정 SQL(`<choose>`)과 `NULLS LAST`, 동률은 등록 시각·ID 내림차순. URL에 유지한다.
  9. 이력 상태 필터에서 쓰지 않는 "매핑 완료"(MAPPED, D-042) 선택지를 뺐다. 서버 허용 값은 그대로다.
  10. 실패 업로드 표시: 업로드 응답·최근 업로드·이력 목록·상세에 `failureReason`을 더해 상태 옆에 사유를 보인다.
- 검증: 단위 테스트 AI 실행 `mvnw -o -B -pl web -am test` → 256개 통과(실패 0·오류 0). 추가: `AdvisoryImportServiceTest`(7, Mockito: 요청 키 재요청·다른 사용자·중복·다른 기준월 확인·실패 기록·기록 실패 시 응답·실패 재요청), `AdvisoryMappingServiceTest`(7: 확정 재요청·이미 확정·미리보기 전·revision 불일치·상태별 미리보기 거부·다른 종류), `AdvisoryHistoryServiceTest`(2: 수신 행 상세·없는 행), `FieldMappingTest`(+2), `ReceiptClassifierTest`(+2), `AdvisoryRowReaderTest`(+4), `HistoryRulesTest`(+3). `AdvisoryWorkbookInspectorTest.readsCachedFormulaResultWithoutEvaluating`는 4항에 맞춰 기대값을 바꿨다(저장된 결과 없는 수식은 헤더 후보 셀에서 빠짐). JS는 `node --check`. V014 적용·화면은 NOT_RUN(개발자 수행 예정).
- 롤백: 코드 되돌림. V014 적용 후에는 새 migration으로 되돌린다(FAILED 행이 있으면 먼저 정리 방법을 정한다).
- 결정자: 박소명(범위 지시), Claude Code(세부 구현)

## D-066 sub01 DEV-01 경미 항목 보완 (숨김 행·열 표시, 외부 링크 경고)

- 날짜: 2026-12-04
- 상태: 구현 기록 (IMPLEMENTED, 개발자 검증 대기). 2026-12-04 사용자 지시 "V014 적용했어, 이제 D절(남은 항목) 진행해줘"(DEV-01 점검 결과 D절)
- 관련: sub01 SCR-02·SCR-03·SCR-06, §4.1, D-040-4, D-065, 검증 목록 `Doc/CheckList/Project202701_sub01_DEV-01-04_개발자검증목록.md` F절
- 내용:
  1. 숨김 행·열: 읽는 방식은 그대로(숨김이어도 적재)이고 표시만 더한다. 숨김 행(높이 0)은 수신 행 경고 `HIDDEN_ROW`, 매핑한 열이 숨김 열이고 그 행에 값이 있으면 `HIDDEN_COLUMN`. 매핑하지 않은 숨김 열은 경고하지 않고 `raw_cells` 항목에 `h: true`만 남긴다. 매핑 화면 헤더 표에 "숨김 열" 표시, 미리보기·이력 상세 경고 이름, 수신 행 상세 원본 셀에 "숨김 열" 표시. 숨김 시트는 기존대로 시트 목록에 "(숨김)"으로 보인다. 스키마 변경 없음.
  2. 외부 링크: 외부 링크 파트(`externalLink`) 또는 외부 데이터 연결 파트(`connections`)가 있는 파일은 거부하지 않고 분석 결과(`sheet_summary.warnings`)에 `EXTERNAL_LINKS`를 남긴다. 업로드 결과와 매핑 화면 파일 정보에 안내한다. 서버는 수식을 계산하지 않고 연결을 열지 않으므로 외부에 접속하지 않는다(D-040-4). 이전 업로드의 분석 결과에는 경고 항목이 없어 빈 목록으로 읽는다. 업로드·상세 응답에 `warnings`를 더했다.
- 검증: 단위 테스트 AI 실행 `mvnw -o -B -pl web -am test` → 262개 통과(실패 0·오류 0). 추가: `AdvisoryWorkbookInspectorTest`(+3: 외부 링크·데이터 연결·일반 파일), `AdvisoryRowReaderTest`(+1: 숨김 행·열), `ReceiptClassifierTest`(+2: 숨김 경고, 매핑 안 한 숨김 열). 외부 링크 시험 파일은 테스트 안에서 가상 파트를 더해 만든다. JS `node --check`. 화면은 NOT_RUN.
- 롤백: 코드 되돌림(DB 변경 없음). 이미 적재한 수신 행의 경고·`h`는 그대로 남는다(append-only).
- 결정자: 박소명(범위 지시), Claude Code(세부 구현)

## D-067 sub01 추출 검토 개선 1단계 (자동 편집본, 판정 표시, 저장 차단, 일괄 처리)

- 날짜: 2026-12-04
- 상태: 구현 기록 (IMPLEMENTED, 개발자 검증 대기). 2026-12-04 사용자 지시 "이상한건만 수정하게 하는게 아니고 수정은 모두 할 수 있어야해 이상한건을 알수 있게 해줘야지 해당건을 처리 못하면 저장이 안되게 해야하고 필요시 삭제도 가능해야하고", 이어서 "A방안으로 해줘 나의 저장의 의미는 최종 저장 보안 취약점 목록 저장이였어 잘못된 데이터를 저장하면 안되니까"
- 관련: sub01 SCR-04, DEV-02-01~03, D-047-7, D-049, D-050-3, D-052, D-061, 검증 목록 `Doc/CheckList/Project202701_sub01_DEV-02-04_개발자검증목록.md`, 화면 시안(claude.ai 아티팩트 "추출 검토 개선 시안", 가상 데이터)
- 결정:
  1. "저장"의 뜻: 사용자가 말한 저장은 취약점 목록에 들어가는 최종 저장이다. 취약점 목록 쪽으로 데이터를 옮기는 모든 경로(검토 완료 저장 = 기존 검토 요청, 일괄 저장, 관리자 승인)는 같은 판정을 서버가 다시 계산해 막는다.
  2. A안: [작업 내용 보관](기존 임시 저장, 초안 유지)은 형식·길이만 검사하고 문제가 남아도 허용한다(작업 유실 방지). 취약점 목록에는 들어가지 않고 목록에 판정이 계속 표시된다.
  3. 모든 건·모든 필드를 고칠 수 있다(문제 건만 고치게 제한하지 않는다).
- 내용:
  1. 판정 표시 `DraftRules.computeFlags`(새 `DraftFlags`): 승인 불가(BLOCKER), 확인 권장(WARNING), 참고(INFO).
     - 승인 불가: 저장 검사 오류 전부, 기존 승인 검사 오류(표준 제품 미연결·비활성, 근거 없음, 적용 CVE, 조건 없음·원문만·형식·범위, 해결 버전 형식, 제목·내용 일부 없음, 출처 없음), 다시 추출로 후보가 바뀜.
     - 확인 권장: 조건의 계열 추정·확인 필요 표시(조건 [확인]), 첨부만 있음·상한 초과로 일부만 추출·영향 제품 행 없음([확인함], 편집본 `acks`, 1판만).
     - 참고: CVE 없음(승인 때 내부 ID), 상충(관리자가 승인 때 확인), 제조사 고유 표기·와일드카드.
     - 근거·검토 의견은 판정 표시가 아니고 저장할 때 받는다(`DraftRules.saveErrors`).
     - 검토 요청·승인 검사(`approvalCheck`)는 `computeFlags` + `saveErrors`로 바꿨다. 기존 승인 검사 결과는 그대로 포함되고, 추출 표시 확인과 후보 바뀜이 승인에도 적용된다.
  2. [확인함] 기록: `advisory_draft.content`에 `acks`(코드 목록)를 더한다(스키마 변경 없음, 이전 편집본은 빈 목록). 보관할 때 지금 표시되지 않는 경고의 확인은 지운다(제품 행을 다시 다 지우면 다시 확인).
  3. 자동 편집본: 처음 추출할 때(건별·일괄) 자동 후보로 편집본을 만들고, 원문 이름이 하나로만 맞는 표준 제품만 연결한다(여럿이면 비움, D-050-3). 이미 있는 편집본은 바꾸지 않는다. 일괄 추출은 편집본이 없는 기존 1판 초안도 채운다(`selectReceiptIdsWithoutDraft`).
  4. 일괄 추출 상한을 1,000행에서 200행으로 줄이고(행마다 편집본·제품 조회), 화면이 `more`가 없을 때까지 이어서 부른다(최대 50회, 진행 표시). 결과에 `drafts`·`productRows`·`productLinked`를 더했다.
  5. 목록 판정 요약: `ReviewItem.flags`(승인 불가 수·확인하지 않은 확인 권장 수·참고 수)와 `rowVersion`. 진행 중인 판(초안·검토 요청·추가자료 필요, 연결 행 제외)의 편집본으로 같은 함수가 계산한다. 한 페이지의 표준 제품은 한 번에 읽고, 상충은 목록에서 계산하지 않는다.
  6. 일괄 처리 `POST /api/v1/advisory-reviews/bulk {action: SUBMIT|DEFER, items[{revisionId, expectedRowVersion}], note}`(작업자 이상, 100건까지). 건마다 기존 건별 메서드를 따로 호출해 각자 트랜잭션·row_version·판정 재계산·감사를 한다. 결과는 건별 성공·실패와 이유이고 일부 실패해도 200이다. 검토 완료 저장의 `note`는 근거·검토 의견이 없는 건에만 넣는다(`submit`의 `reason`, 감사 `commonNote`). 보류는 사유 필수.
  7. 화면(SCR-04):
     - 목록에 선택 칸과 판정 칩(저장 불가 N / 확인 N / 저장 가능 / 편집본 없음)을 더했다.
     - [저장 가능 건 모두 선택], [문제 있는 건만 보기(이 페이지)], 공통 의견, [선택 건 검토 완료 저장]·[선택 건 보류]를 둔다. 실패 건은 이유와 함께 보이고 선택한 채로 남는다.
     - 편집 탭 위에 "이 건에서 확인할 것" 목록을 둔다. 항목을 누르면 해당 입력란으로 가고, 문제 입력란은 테두리로 표시한다.
     - 버튼 이름을 [작업 내용 보관]·[검토 완료 저장]·[보류(추가자료 필요)]로 바꿨다.
     - 승인 불가·확인하지 않은 확인 권장이 남으면 [검토 완료 저장]을 끄고 이유를 보인다. 보관하지 않은 편집이 있으면 켜 두고 서버가 다시 검사한다.
- 남은 일(2단계, DB 변경 필요, 미착수): 공지 삭제(사유 필수·관리자 되돌리기·다시 추출로 재생성 금지, `advisory_revision` 상태 `DELETED`), 판정 요약 저장 컬럼으로 서버 필터·정렬·탭 건수, 관리자 일괄 승인, 공지 직접 입력(수신 행 없는 공지, V016). 삭제는 사용자 요구이므로 2단계 첫 항목으로 한다.
- 검증: 단위 테스트 AI 실행 `mvnw -o -B -pl web -am test` → 280개 통과(실패 0·오류 0). 추가: `DraftFlagsTest`(10: 분류, 저장 차단이 기존 승인 검사와 같음, 근거·의견, 확인함, 후보 바뀜, 참고만, acks 정리, 빈 acks 미저장·이전 형식 읽기), `AdvisoryBulkServiceTest`(4: 건별 결과·일부 실패·예기치 않은 오류·입력 검사), `AdvisoryReviewAutoDraftTest`(4: 자동 편집본·유일 일치만 연결·덮어쓰기 금지·초안 아님). JS `node --check`. feature-dev code-reviewer 검토(상태 전이 우회 경로 없음, 공통 의견 추가 순서·잠금, 건별 트랜잭션) 지적 없음. 화면은 NOT_RUN.
- 롤백: 코드 되돌림(DB 변경 없음). 이미 만든 자동 편집본은 남는다(이전 코드의 [편집 시작]과 같은 형식). `acks`는 비어 있으면 저장하지 않으므로 [확인함]을 쓰지 않은 편집본은 이전 코드가 그대로 읽는다. [확인함]을 쓴 편집본은 이전 코드가 알 수 없는 속성으로 거부하므로(`fail-on-unknown-properties=true`) 되돌리기 전에 `acks`를 지우는 정리 SQL이 필요하다(개발자 실행).
- 결정자: 박소명(범위 지시·A안 선택), Claude Code(세부 구현)

## D-068 추출 규칙 보완, 취약점 공지의 제품 행 필수, 판정 표시 이름, 안내 분류(V015)

- 날짜: 2026-12-04
- 상태: ①②④ 구현 기록 (IMPLEMENTED, 개발자 검증 대기). ③ 안내 분류는 V015 작성까지(개발자 적용 후 구현). 2026-12-04 사용자 지시 "판정에서 확인 1은 뭔가 문제가 있는것 같아 … 보안 취약점 코드와 버전이 있으면 그것을 추출해서 저장 가능한테 안내 사항은 어떻게 처리를 해야 할가?", 제안 검토 후 "추천대로 진행해줘"
- 관련: sub01 SCR-04, D-047-4·11, D-052-5(좁힘), D-067, 검증 목록 `Doc/CheckList/Project202701_sub01_DEV-02-04_개발자검증목록.md` F절
- 배경(개발 DB 점검, 본문은 옮기지 않고 패턴·건수만 집계): "확인" 판정 38건 = 첨부 참고 16, 형식 미지원으로 추출 실패 7, 서술형 버전 4, CVE·제품만 있고 버전 없음 1, 안내 사항 10. 형식 미지원 건에 [확인함]을 누르면 제품 없이 저장될 수 있었다.
- 결정:
  1. 추출 규칙 2026.12-2(`AffectedSectionParser`, `VersionPhraseParser`): 항목 이름만 있는 줄 다음 줄의 값("o 제품명" / "- 값", 여러 줄은 쉼표로 이음), 한 줄 여러 항목("- 취약점 : … / - 제품명 : … / - 영향받는 버전 : …", 모든 조각이 알려진 항목일 때만), 제품 칸 없는 버전 표("영향받는 버전 / 해결 버전", 제품은 앞 항목에서 이어받음), 줄의 특수 공백(U+00A0·U+3000 등은 공백, 폭 없는 공백은 지움), 영향 버전의 공백 있는 슬래시 나열("1.2 미만 / 2.3 미만", 계열 추정 확인 필요). 개발 DB 본문에 메모리에서만 돌려 형식 미지원 7건 모두 후보가 생기고 나머지 행은 후보 수가 바뀌지 않음을 확인했다.
  2. 다시 추출: 편집본이 지금 자동 후보로 만든 것과 같으면(담당자가 고치지 않음, [확인함]은 비교하지 않음) 새 후보로 편집본을 다시 만든다. 고친 편집본은 그대로 두고 "후보 바뀜"을 표시한다(기존). 일괄 추출은 이전 규칙으로 추출한 1판 초안 중 고치지 않은 것만 다시 추출하고, 고친 건은 건너뛴 수를 알린다(`reextracted`, `skippedEdited`, 감사 `draftRefreshed`). 웹 계정은 `advisory_draft.base_rules_version`을 바꿀 수 없어 그대로 둔다.
  3. 제품 행 필수(D-052-5를 좁힘): CVE가 하나라도 있거나(제외 포함) 영향 제품 절이 있는 공지에 제품 행이 없으면 승인 불가 `PRODUCTS_REQUIRED`([확인함] 불가). 버전이 원문에 없으면 제품 행에 "설정 확인 필요"를 지정한다(취약점 목록에 "설정 확인 필요"로 반영, 스키마 변경 없음). CVE·영향 제품 절이 모두 없는 공지만 `NO_PRODUCTS` [확인함]을 남긴다(③ 적용 뒤 안내 분류로 바꿀 예정).
  4. 판정 표시 이름: 승인 불가 → "입력 필요", 확인 권장 → "확인 필요". 목록 칩은 둘 다 있으면 "입력 필요 N · 확인 M".
  5. 안내 분류(③, V015 작성): `advisory_revision.classification`(VULNERABILITY 기본 / NOTICE), `classification_reason`(NOTICE일 때 필수, 1,000자), 웹 계정 UPDATE 권한. 담당자가 사유와 함께 [안내로 분류(취약점 목록 미반영)] → 검토 요청 → 관리자 승인. 승인해도 CVE·제품을 취약점 목록에 넣지 않는다. 승인 전에는 되돌리고, 승인 뒤에는 정정판으로 취약점 공지로 바꾼다.
- 검증: 단위 테스트 AI 실행 `mvnw -o -B -pl web -am test` → 290개 통과(실패 0·오류 0). 추가·변경: `AdvisoryExtractorTest`(+6: 이름만 있는 줄, 특수 공백, 한 줄 여러 항목, 제품 값 안 슬래시, 제품 칸 없는 버전 표, 값 없는 이름 줄), `DraftFlagsTest`(+2: CVE 있는 공지 제품 행 필수, 안내성 공지 확인함), `AdvisoryReviewAutoDraftTest`(+2: 고치지 않은 이전 규칙 초안 다시 만들기, 고친 초안 건너뜀), `AdvisoryReviewAuditTest`(일괄 감사 키). JS `node --check`. 화면은 실행 중인 앱에 정적 파일만 반영해 확인했고 Java 변경은 앱 재시작 후 확인 필요(NOT_RUN). V015 적용 NOT_RUN(개발자 수행).
- 롤백: 코드 되돌림. 규칙 2026.12-2로 다시 만든 편집본·후보는 남는다(형식 같음). V015 적용 후에는 새 migration으로 되돌린다(NOTICE 판이 있으면 먼저 정리 방법을 정한다).
- 결정자: 박소명(방향·추천안 승인), Claude Code(세부 구현)

## 미결정 항목

- 로그인 외 API의 429 요청 제한 대상·기준 (구 UI-20과 함께 보류. sub01에서 필요하면 다시 정함, D-017·D-022 참조. 로그인 요청 제한은 D-022로 결정)
- [보류 계획] 구 UI-16 비교 체계 변경: 이 제품을 쓰는 설치·탐지 규칙이 있을 때 영향 건수를 보이고 사유를 받아 허용할지, 참조가 있으면 막을지 (WP-02-03 착수 전)
- 로그인 잠금 안내 문구 (검토의견, 2026-12-01 사용자 요청으로 기록, 설정 화면 구현 때 검토)
  - 요청: 계정이 잠기면 계정이 잠겨 일정 시간 동안 로그인할 수 없다고 안내한다.
  - 보류 사유: 잠금 안내는 실제 계정에만 나오므로 같은 ID로 N회 틀려 보면 계정이 있는지 알 수 있다. 설계서 v1.6·v1.4 UI-00("서버 인증 전 존재 여부 노출 금지", "실패는 동일 문구")과 기획안 v0.4 UI-00("오류는 일반화")에 어긋나 현재는 원래 문구(원인과 관계없이 같은 문구)를 유지한다.
  - 검토의견(수정 제안):
    1. 일반 실패 문구에 설정 값을 넣는다: "계정 또는 비밀번호를 확인해 주세요. 비밀번호를 N회 연속 틀리면 M분 동안 로그인할 수 없습니다." 잠긴 계정도 같은 문구를 보이므로 계정 존재가 드러나지 않고, 사용자는 기다릴 시간을 알 수 있다. 설계서 원칙과 충돌하지 않는다(권장).
    2. 없는 ID도 N회 틀리면 같은 잠금 안내를 보이게 한다(없는 ID의 실패 횟수를 따로 센다). 요청 문구를 그대로 쓸 수 있으나 장치가 추가된다.
  - 공통 주의: 잠긴 동안에는 비밀번호가 맞든 틀리든 같은 문구여야 한다. 문구가 다르면 잠금 중에도 비밀번호를 맞혀 볼 수 있다.
- sub01 진행 관련 (D-033~D-035 이후)
  - 조직 범위 인가 정책 (sub01 §2.2, 운영 적용 전)
