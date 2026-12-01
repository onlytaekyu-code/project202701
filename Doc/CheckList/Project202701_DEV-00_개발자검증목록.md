# Project202701 DEV-00 개발자 검증 목록

- 작성일: 2026-11-30 (DEV-00 완료 후 기존 기록을 옮겨 정리)
- 작성: Claude Code
- 대상: DEV-00 프로젝트 골격 (WP-00-01 Maven 멀티모듈·빌드 기준, WP-00-02 WAR/JSP·DB 연결·Flyway 독립 모듈)
- 관련: 결정 D-001~D-010 (`Doc/docs/decisions-claude.md`), `Doc/docs/dependency-lock.md` 1~5절, `Doc/DB/Project202701_DB_환경_및_계정_명세.md` 4·5절, `README.md`
- 근거: 아래 결과는 2026-11-27 개발자 보고로 각 문서에 기록된 내용이다. 이 문서를 만들면서 새로 확인한 항목은 없다.

## 현재 상태

| 항목 | 상태 |
|---|---|
| AI 구현·소스 검토 | IMPLEMENTED (2026-11-27) |
| 개발자 검증 | DONE (2026-11-27 개발자 확인) |
| 별도 취약점 점검 | DEFERRED (DEV-00 범위 제외, 개발 완료 후 필요 시 별도 승인) |

## A. 빌드 환경 (WP-00-01)

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| A1 | `java -version`, `.\mvnw.cmd -v` | Java 25, Maven 3.9.16(Wrapper) | D-007 | 통과 (2026-11-27) |
| A2 | `.\mvnw.cmd validate` | Enforcer `requireJavaVersion [25,26)`, `requireMavenVersion [3.9,)`, `banDynamicVersions` 통과 | D-010 | 통과 (2026-11-27, Eclipse m2e) |
| A3 | `banDynamicVersions` 내부 모듈 제외 | 내부 모듈(`com.security:project202701-*`) SNAPSHOT만 허용, 외부 SNAPSHOT·범위·LATEST·RELEASE 금지 유지 | D-010 | 통과 (2026-11-27, Enforcer 3.6.3) |
| A4 | 루트 좌표·모듈 parent 해석 | `com.security:project202701:0.0.1-SNAPSHOT`, 5개 모듈 parent 해석 성공 | D-009 | 통과 (2026-11-27) |

## B. 빌드·의존성 (WP-00-01)

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| B1 | 루트 `clean package` | common·persistence·db-migration·collector JAR, web WAR 생성 | D-006 | 통과 (2026-11-27, Eclipse m2e, 테스트 소스 없음) |
| B2 | `help:effective-pom` | Boot parent 4.0.10, `java.version=25`, Enforcer 규칙 상속 | D-001, D-006 | 통과 (2026-11-27) |
| B3 | 전 모듈 `dependency:tree` | `dependency-lock.md` 4절의 BOM 관리 버전과 일치 | — | 통과 (2026-11-27, 차이 없음, 4.5절) |
| B4 | 모듈 경계 | Flyway는 db-migration에만 있음. collector·persistence에 웹·Tomcat·JSP 없음. JDBC 드라이버는 runtime, 테스트 라이브러리는 web test scope에만 있음 | D-005, D-006 | 통과 (2026-11-27, 4.5절) |

## C. DB 초기 구성 (WP-00-02)

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| C1 | DB 서버 버전 | PostgreSQL 18 | — | 통과 (2026-11-27) |
| C2 | `Doc/DB/sql/00_bootstrap.sql` 실행 | DB `project202701`, 스키마 `app`, 계정 `p27_migration`·`p27_web`·`p27_collector` 생성 | D-008 | 통과 (2026-11-27) |

## D. 실행 단위 (WP-00-02)

| # | 확인 내용 | 기대 결과 | 관련 | 결과 |
|---|---|---|---|---|
| D1 | 빈 DB에서 db-migration 실행 (`MIGRATION_DB_*`, `p27_migration`) | 정상 종료, `app.flyway_schema_history` 생성 | D-005, D-008 | 통과 (2026-11-27) |
| D2 | web 기동 (`WEB_DB_*`, `p27_web`) | WAR 기동, `http://localhost:8808/` JSP/JSTL 첫 화면 렌더링 | D-003, D-008 | 통과 (2026-11-27) |

## E. DEV-00 범위에서 확인하지 않은 항목

| 항목 | 처리 |
|---|---|
| SBOM 생성, 알려진 취약점 점검 | DEV-00 범위 제외 (DEFERRED) |
| migration 순차 적용·재실행 (T-32 일부) | DEV-01 WP-01-01 B절에서 확인 완료 |
| 런타임 계정 최소 권한 (T-28) | DEV-01 WP-01-02 C·D절에서 확인 완료 |
| collector 기동 | 기록 없음. 실행 골격만 있으며 DEV-03 이후 확인 |
| 외부 Tomcat 배포 시 내장 Tomcat·servlet-api scope 조정 | 필요해지면 별도 변경 요청 (`dependency-lock.md` 4.5절) |

## F. 결과 기록

| 날짜 | 수행자 | 범위 | 결과 요약 | 후속 조치 |
|---|---|---|---|---|
| 2026-11-27 | 박소명 | 전 범위 | 전 항목 통과 | |
| | | | | |

## G. 도구 사용 기록 (CLAUDE.md §13.4)

- 작업 지시서 v1.6(2026-11-30)보다 DEV-00(2026-11-26~27)이 먼저 끝나 당시에는 기록하지 않았다. 2026-12-01 Claude Code 세션 기록을 근거로 사후 정리했다.
- 플러그인(jdtls-lsp, code-review, claude-code-setup, hookify 등)은 2026-11-30에 설치되어 DEV-00 시점에는 쓸 수 없었다.
- 도구 결과는 실행 시험이 아니다. 빌드·기동·DB 결과는 위 A~D절의 개발자 보고가 근거다.

### WP-00-01 개발 골격 및 의존성 고정

| 도구 | 상태 | 사용 내용·근거 | 반영 파일 |
|---|---|---|---|
| 공식 문서 조회 (web-fetch) | USED | Maven Central `apache-maven` 배포 목록으로 3.9.x 최신 배포판 확인(D-007), maven.apache.org `banDynamicVersions` 규칙 문서 확인(D-010) | `.mvn/wrapper/maven-wrapper.properties`, 루트 `pom.xml` |
| Context7 | USED | OWASP Dependency-Check·OSV-Scanner 사용법 조회. SBOM·취약점 점검 방법 검토용이며 실행하지 않았고, 이후 DEV-00 범위에서 제외했다 | 없음 |
| jdtls-lsp | UNAVAILABLE → FALLBACK | 당시 미설치. POM·소스를 직접 읽어 모듈 좌표·parent·의존성 대조 | — |
| claude-code-setup | UNAVAILABLE | 당시 미설치 | — |
| hookify | UNAVAILABLE | 당시 미설치. 2026-11-30부터 빌드·테스트·기동 명령 차단 규칙이 이 범위를 보호한다(WP-01-01 체크리스트 G절) | — |
| GitHub | FALLBACK | 로컬 `git status`·`diff`·`log` 읽기로 대체 | — |

### WP-00-02 WAR/JSP·DB 설정 구현 및 인계

| 도구 | 상태 | 사용 내용·근거 | 반영 파일 |
|---|---|---|---|
| Context7 | USED | Spring Framework 7.0.5·Spring Boot 4.1.0 문서로 `@Controller` 요청 매핑 확인(적용 버전은 7.0.11·4.0.10, 기본 애너테이션만 사용). Spring Boot 4.0 문서로 JSP view resolver·WAR 제한, `spring.flyway.schemas`·`create-schemas` 확인 | `HomeController`, web·db-migration `application.properties` |
| jdtls-lsp | UNAVAILABLE → FALLBACK | 당시 미설치. 소스 직접 대조 | — |
| code-review | UNAVAILABLE → FALLBACK | 당시 미설치. 변경 diff 직접 검토 | — |
| db-dev | DEVELOPER_ONLY | AI는 DB에 접속하지 않았다. DB 버전·초기 구성·migration 결과는 개발자 보고(C·D절) | — |
| Playwright / Chrome DevTools | DEVELOPER_ONLY | WAR 기동·JSP 렌더링은 개발자 확인(D2) | — |

## 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-11-30 | 최초 작성. 2026-11-27 DEV-00 확인 기록(`dependency-lock.md` 5절, D-005~D-010)을 체크리스트 형식으로 옮김 |
| 2026-12-01 | G절 도구 사용 기록 추가(세션 기록 근거 사후 정리) |
