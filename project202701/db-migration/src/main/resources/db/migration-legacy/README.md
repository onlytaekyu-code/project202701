# 이전 계획 migration 보관 (적용하지 않음)

- 이전 계획(통합 화면 계약 v1.4, 기획안 v0.4)의 Flyway migration V001~V011이다. 2026-12-02 sub01 기준으로 DB를 새로 구성하면서 `db/migration`에서 이 폴더로 옮겼다(D-038).
- Flyway 위치(`spring.flyway.locations=classpath:db/migration`)에 들어 있지 않으므로 어떤 DB에도 적용되지 않는다. 파일을 수정하거나 `db/migration`으로 되돌리지 않는다.
- 보류 계획을 재개할 때 참고한다. 문서용 사본과 데이터 사전은 `Doc/261202/DB/`에 있다.
