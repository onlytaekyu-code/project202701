# Project202701 sub01 DEV-01-01 개발자 검증 목록

- 작성일: 2026-12-02
- 작성: Claude Code
- 대상: sub01 DEV-01-01 공지 파일 업로드·분석(SCR-02), 시스템 설정(파일 저장 위치), Apache POI 6.0.0 추가, migration `V003`(upload_batch)
- 관련: 결정 D-039·D-040 (`Doc/docs/decisions-claude.md`), `Doc/DB/Project202701_sub01_DB_데이터사전.md` upload_batch, `Doc/docs/dependency-lock.md` 4.8절
- 관련 시험: TC-01(5종 양식 분석 부분), TC-03(동일 파일 재업로드·다른 파일명 중복 방지), TC-15(빈 목록·요청 실패·중복 클릭)

## 현재 상태

| 항목 | 상태 |
|---|---|
| AI 구현·소스 검토 | IMPLEMENTED (2026-12-02) |
| 단위 테스트 | 작성: `web/src/test/java/com/security/web/advisory/` 4개(`UploadRulesTest`, `AdvisoryFieldTest`, `AdvisoryWorkbookInspectorTest`, `AdvisoryFileStoreTest`), `web/src/test/java/com/security/web/setting/StoragePathValidatorTest`. 개발자 실행 통과(2026-12-02, A1) |
| 개발자 검증 | VERIFIED (2026-12-02 개발자 확인, A~D절 전 항목 통과) |
| 별도 취약점 점검 | DEFERRED (개발 완료 후 필요 시 별도 승인) |

- 아래 항목은 개발자가 개발 DB와 개발 PC에서 수행한다. AI는 빌드·테스트 실행·기동·DB 접속·migration 실행을 하지 않는다(CLAUDE.md §0).
- 공지 원본 파일(`Doc/취약점 양식`)은 이 PC 안에서만 쓴다. 결과를 전달할 때 공지 내용(제목·본문)을 옮기지 말고 건수·행 번호·상태만 알려 준다.
- 역할별 권한 시험은 메뉴가 모두 만들어진 뒤 한 번에 한다(사용자 결정). 아래는 관리자 계정으로 수행한다.

## A. 빌드·의존성·단위 테스트

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| A1 | 루트 `clean package` (단위 테스트 포함) | 빌드 성공. 단위 테스트 5개 클래스 통과 | CLAUDE.md §0 | 통과 (2026-12-02) |
| A2 | 전 모듈 `dependency:tree` 출력 전달 | `poi-ooxml` 6.0.0과 전이 의존성이 web에만 있음. 출력은 AI가 `dependency-lock.md` 4.8절과 대조 | D-039-1 | 통과 (2026-12-02 (POI 계열 web에만 있음. commons-codec 1.19.0·log4j-api 2.25.5는 Boot BOM 버전, dependency-lock 4.8절)) |
| A3 | Eclipse에서 실행할 경우 Project > Clean 후 실행 | 이전 빌드 출력이 남지 않음 | D-038 | 통과 (2026-12-02) |

## B. migration

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| B1 | db-migration 실행 | V003 적용 후 정상 종료. `flyway_schema_history`에 1~3 | D-040 | 통과 (2026-12-02) |
| B2 | `\d app.upload_batch` | 컬럼·제약·인덱스가 데이터 사전 upload_batch와 같음(`uq_upload_batch_active_file` 부분 유일 색인 포함) | 데이터 사전 | 통과 (2026-12-02) |
| B3 | `SELECT column_name, privilege_type FROM information_schema.column_privileges WHERE grantee = 'p27_web' AND table_name = 'upload_batch' AND privilege_type IN ('INSERT','UPDATE') ORDER BY 2, 1;` | 데이터 사전 4절 upload_batch 행과 같음 | V003 | 통과 (2026-12-02) |

## C. 시스템 설정 (파일 저장 위치)

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| C1 | 관리자로 로그인, 왼쪽 메뉴 | "공지 > 공지 업로드", "관리 > 시스템 설정"이 보임. "메뉴가 아직 없습니다" 문구는 사라짐 | D-033-3, D-039 | 통과 (2026-12-02) |
| C2 | 시스템 설정 화면 처음 열기 | 현재 값 "설정되지 않음", 상태 "미설정: 공지 업로드를 할 수 없습니다" | D-039-2 | 통과 (2026-12-02) |
| C3 | 저장 위치 없이 공지 업로드 화면에서 분석(D절 파일 아무거나) | 화면 위 경고 "파일 저장 위치가 설정되지 않았거나 사용할 수 없습니다. 관리자에게 문의해 주세요."(503), DB에 업로드 기록 없음 | D-039-2 | 통과 (2026-12-02) |
| C4 | 잘못된 경로 저장: `storage`(상대 경로), 없는 폴더, 파일 경로, `C:\`(드라이브 최상위) | 각각 입력란 옆 오류: 전체 경로 요청 / 폴더 없음 / 폴더 아님 / 최상위 불가. 값은 저장되지 않음 | D-039-2 | 통과 (2026-12-02) |
| C5 | 서버에 폴더(예: `D:\project202701-storage`)를 만들고 저장 | "저장 위치를 저장했습니다", 현재 값 표시, 상태 "사용 가능". 폴더에 쓰기 확인 파일이 남지 않음 | D-039-2 | 통과 (2026-12-02) |
| C6 | 같은 값으로 다시 저장 | 성공, 감사 기록·revision이 늘지 않음 | D-039-2 | 통과 (2026-12-02) |
| C7 | 두 탭에서 설정 화면을 열고 한쪽에서 저장한 뒤 다른 쪽에서 다른 값 저장 | "다른 관리자가 먼저 변경했습니다" 안내(409), 입력값 유지 | CLAUDE.md §8.2 | 통과 (2026-12-02) |
| C8 | `SELECT action, outcome, object_id, detail FROM app.audit_logs WHERE action = 'SETTING_UPDATE' ORDER BY occurred_at DESC LIMIT 3;` | C5 저장이 `SUCCESS`, detail에 before·after 경로. C7이 `FAILURE`(`REVISION_CONFLICT`) | D-039-2 | 통과 (2026-12-02) |

## D. 공지 파일 업로드·분석 (SCR-02)

| 번호 | 확인 방법 | 기대 결과 | 근거 | 결과 |
|---|---|---|---|---|
| D1 | 공지 업로드 화면 처음 열기 | 업로드 양식과 "최근 업로드" 표. 업로드가 없으면 "아직 업로드한 파일이 없습니다" 안내 | TC-15 | 통과 (2026-12-02) |
| D2 | 공지 파일 5개를 하나씩 선택 | 파일명의 월로 기준월이 채워지고 "파일명에 연도가 없어 올해로 채웠습니다. 연도를 꼭 확인해 주세요" 안내. 연도를 실제 값으로 고친다 | sub01 §1.4 | 통과 (2026-12-02) |
| D3 | 5개 파일을 각각 분석 | 각각 "업로드와 분석을 마쳤습니다", 상태 "분석 완료". 시트별 행 수·열 수와 헤더 후보 표가 보임 | TC-01 | 통과 (2026-12-02) |
| D4 | D3 결과의 헤더 후보 1순위 행 번호 | 5월·7월·8월·9월은 1행, 10월은 3행(sub01 §1.4). 표준 필드와 맞는 헤더는 "→ 출처" 등으로 표시. 다르면 시트 이름·후보 행 번호·일치 수를 전달 | TC-01 | 통과 (2026-12-02) |
| D5 | 저장 위치 폴더 확인 | `advisory/YYYY/MM/`(기준월) 아래 UUID 이름의 `.xlsx` 5개. `tmp` 폴더는 비어 있음. 원본 파일명은 경로에 쓰이지 않음 | D-039-2 | 통과 (2026-12-02) |
| D6 | `SELECT report_month, original_filename, status, file_size, storage_key IS NOT NULL AS stored FROM app.upload_batch ORDER BY created_at;` | 5행 `RECEIVED`, stored = t | V003 | 통과 (2026-12-02) |
| D7 | 같은 파일·같은 기준월로 다시 분석. 파일 이름만 바꾼 복사본으로도 한 번 더 | 둘 다 "같은 파일이 이 기준월로 이미 업로드되어 있어 … 중복으로 기록했습니다"와 원래 업로드 정보. 저장 폴더에 새 파일 없음, DB에 `DUPLICATE` 2행(`duplicate_of` = 원래 업로드) | TC-03, D-039-3 | 통과 (2026-12-02) |
| D8 | 같은 파일을 다른 기준월로 분석 → 대화상자에서 [취소] | "같은 파일이 다른 기준월(…)로 이미 업로드되어 있습니다" 대화상자. 취소하면 아무것도 기록되지 않음 | D-039-3 | 통과 (2026-12-02) |
| D9 | D8을 다시 하고 [계속 업로드] | 새 업로드 `RECEIVED`(다른 기준월), 저장 폴더에 새 파일 | D-039-3 | 통과 (2026-12-02) |
| D10 | 형식이 다른 파일: `.csv`를 `.xlsx`로 이름만 바꾼 파일, 암호를 건 xlsx, 매크로 통합 문서(.xlsm)를 `.xlsx`로 바꾼 파일, 빈 파일(0바이트), 확장자 `.xls` | 각각 파일 입력란 오류: XLSX만 / 암호 / 매크로 / 빈 파일 / XLSX만. DB 기록·저장 파일 없음 | sub01 §8.1 | 통과 (2026-12-02) |
| D11 | 20MB를 넘는 파일 | "파일이 너무 큽니다(최대 20MB)" 오류. 기록 없음 | D-035-5 | 통과 (2026-12-02) |
| D12 | [분석]을 빠르게 두 번 누르기 | 업로드 기록 1건(버튼이 처리 중 잠김) | TC-15, D-027 | 통과 (2026-12-02) |
| D13 | C5의 저장 폴더 이름을 잠시 바꾼 뒤 분석, 이후 원래대로 | C3과 같은 503 경고. 기록 없음 | D-039-2 | 통과 (2026-12-02) |
| D14 | `SELECT action, outcome, object_type, detail FROM app.audit_logs WHERE action = 'IMPORT_UPLOAD' ORDER BY occurred_at DESC LIMIT 5;` | `UPLOAD_BATCH`/`SUCCESS`, detail에 기준월·상태(`RECEIVED`/`DUPLICATE`)·크기·시트 수. 파일명·공지 내용·저장 경로 없음 | D-039 | 통과 (2026-12-02) |
| D15 | 업로드 중 서버 로그 | 공지 내용·파일 경로 출력 없음. 거부 시 사유 코드만 | CLAUDE.md §4-7 | 통과 (2026-12-02) |
| D16 | [취소] 버튼 | 입력과 결과가 지워짐 | SCR-02 | 통과 (2026-12-02) |

## E. 이번 범위에서 확인하지 않는 항목

| 항목 | 시점 |
|---|---|
| 필드 매핑·미리보기·확정 적재, 수신 행 건수(37/30/11/29/59) | DEV-01-02 |
| 업로드 이력 화면, 원본 다운로드, 다시 처리 | DEV-01-03 |
| 역할별 권한 시험(조회자·작업자로 업로드·설정 접근) | 메뉴가 모두 만들어진 뒤 일괄 |

## F. 도구 사용 기록 (CLAUDE.md §13.4)

| 도구 | 상태 | 사용 내용 | 반영 파일 |
|---|---|---|---|
| WebSearch / 웹 문서 | USED | POI 최신 버전·출시일·변경 이력 확인(6.0.0, 2026-10-22, Java 17 이상, ZIP 처리 보안 수정, 전이 의존성 버전) | D-039-1, `pom.xml`, `dependency-lock.md` |
| Context7 | USED | `/apache/poi`: `DataFormatter.setUseCachedValuesForFormulaCells`(6.0.0 기본 true), `ZipSecureFile` 한도 설정, `OPCPackage` 읽기 전용 열기 | `AdvisoryWorkbookInspector` |
| jdtls-lsp | USED | 로컬 jar로 Boot 4.0.10 `JsonMapper` 빈(`jacksonJsonMapper`), multipart·Tomcat 설정 키, Jackson 3 패키지 확인. 진단·문서 기호로 컴파일 오류 확인 | 서비스·설정 |
| SQL 파서 | USED | pglast 8.9로 V003 문법 확인(DB 적용 아님) | V003 |
| code-review | FALLBACK | 변경 diff 직접 검토. 업로드 기록 등록자(`created_by`) 누락을 찾아 수정 | `AdvisoryImportService` |
| db-dev / Playwright | DEVELOPER_ONLY | - | - |

## G. 결과 기록

| 날짜 | 수행자 | 범위 | 결과 요약 | 후속 조치 |
|---|---|---|---|---|
| 2026-12-02 | 박소명 | 전 범위 | 전 항목 점검 완료 | |

## 변경 이력

| 날짜 | 내용 |
|---|---|
| 2026-12-02 | 최초 작성 (sub01 DEV-01-01 IMPLEMENTED 시점) |
| 2026-12-02 | 개발자 확인 결과 반영: A~D절 전 항목 통과(G절 개발자 기록), 단위 테스트 통과, 개발자 검증 상태 VERIFIED. D11은 테스트 폴더의 23.6MB 가상 XLSX로 확인 |
