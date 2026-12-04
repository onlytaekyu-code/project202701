-- Project202701 개발 DB 초기 구성: sub01(침해예방 취약점 관리) 기준 새 구성 (D-008, D-038)
--
-- 실행 주체: 개발자 (PostgreSQL 관리자 계정, 예: postgres). AI 도구는 실행하지 않는다.
-- 실행 횟수: 빈 PostgreSQL 서버에서 1회. 이미 계정이나 DB가 있으면 첫 오류에서 중단된다.
--   같은 서버에 이전 계획의 project202701 DB와 p27_* 계정이 남아 있으면 먼저 정리한다(명세 8절).
-- 실행 방법: psql 전용 스크립트다(\password, \c 사용). pgAdmin Query Tool로는 실행하지 않는다.
--   psql -h localhost -p 5432 -U postgres -d postgres -f ./Doc/DB/sql/00_bootstrap.sql
-- 대상 버전: PostgreSQL 13 이상(D-054).
-- 비밀번호: 이 파일에 쓰지 않는다. 실행 중 \password 프롬프트에서 직접 입력한다.
-- 수집기 계정은 만들지 않는다(sub01에 DB 접속 수집기 없음).
-- 테이블·컬럼·함수 권한은 이 스크립트 범위가 아니다. db-migration의 V002에서 부여한다.
-- 명세: Doc/DB/Project202701_sub01_DB_환경_및_계정_명세.md

\encoding UTF8
\set ON_ERROR_STOP on

-- ---------------------------------------------------------------
-- 1. 계정 (관리자 DB에서 실행)
--    migration(DDL)과 런타임(web) 계정을 분리한다.
-- ---------------------------------------------------------------
CREATE ROLE p27_migration LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
CREATE ROLE p27_web       LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

-- 비밀번호 저장 방식을 버전과 관계없이 scram-sha-256으로 맞춘다(D-054). 기본값은 PostgreSQL 13이 md5,
-- 14부터 scram-sha-256이다. psql \password는 이 세션 설정에 맞춰 해시를 만든다.
-- md5로 저장하면 pg_hba.conf가 scram-sha-256인 서버에서 로그인에 실패한다.
SET password_encryption = 'scram-sha-256';

\echo '[p27_migration] 비밀번호를 입력하세요'
\password p27_migration
\echo '[p27_web] 비밀번호를 입력하세요'
\password p27_web

-- ---------------------------------------------------------------
-- 2. 데이터베이스
--    소유자는 migration 계정. 시각 컬럼은 timestamptz로 저장한다.
-- ---------------------------------------------------------------
CREATE DATABASE project202701
    OWNER p27_migration
    ENCODING 'UTF8'
    TEMPLATE template0;

-- psql 등 클라이언트가 시간대를 지정하지 않을 때의 기본값. JDBC는 JVM 시간대를 세션에 전달한다.
ALTER DATABASE project202701 SET timezone TO 'UTC';

-- 기본 PUBLIC 권한(CONNECT, TEMPORARY)을 회수하고 웹 런타임 계정에만 접속을 허용한다.
REVOKE ALL ON DATABASE project202701 FROM PUBLIC;
GRANT CONNECT ON DATABASE project202701 TO p27_web;

-- ---------------------------------------------------------------
-- 3. 스키마 (새 DB에서 실행)
-- ---------------------------------------------------------------
\c project202701

-- public 스키마는 사용하지 않는다.
REVOKE ALL ON SCHEMA public FROM PUBLIC;

-- 업무 스키마. 객체 생성은 소유자(p27_migration)만 할 수 있다.
CREATE SCHEMA app AUTHORIZATION p27_migration;
GRANT USAGE ON SCHEMA app TO p27_web;

ALTER ROLE p27_migration IN DATABASE project202701 SET search_path = app;
ALTER ROLE p27_web       IN DATABASE project202701 SET search_path = app;

\echo '초기 구성 완료: project202701 / app / p27_migration, p27_web'
