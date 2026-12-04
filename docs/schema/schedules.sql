-- 학사 일정(OPN-68, #43) 테이블. 운영 DB(MySQL 8)는 ddl-auto: validate라 앱을 띄우기 전에 먼저 만들어야 한다.
-- 엔티티 domain/schedule/Schedule.kt 매핑 그대로다. OPN-68 때 MySQL 8.4(Testcontainers)에서 Hibernate가 만든 SHOW CREATE TABLE과
-- 컬럼·타입·인덱스가 같고, 이 DDL로 만든 테이블이 Hibernate 스키마 검증(validate)을 통과하는 것을 확인했다.
-- OPN-171에서 end_date와 idx_schedules_date를 더했다. end_date의 기본값 (schedule_date)은 Hibernate DDL에 없고, 기존 DB에 적용하는
-- migrations/2026-12-04-schedule-end-date.sql과 같은 스키마가 되도록 넣었다. 두 경로의 SHOW CREATE TABLE이 같은지와
-- 이 DDL로 만든 테이블에 엔티티를 저장·조회하는 것은 ScheduleSchemaMySqlTest가 확인한다(Docker가 있는 CI에서만 돈다).
--
-- 계약:
-- - source는 NEIS(나이스 동기화)·SCHOOL(관리자 등록)이다. 값을 더하면 ScheduleSource와 함께 ALTER TABLE로 enum 목록도 맞춘다.
-- - title 100자, content 1000자는 Schedule.TITLE_COLUMN_LENGTH·CONTENT_COLUMN_LENGTH다. 나이스 값은 이 길이로 잘라 저장한다.
-- - schedule_date는 시작일, end_date는 종료일이다(OPN-171). end_date >= schedule_date이고 기간은 시작일을 포함해 31일까지다
--   (Schedule.MAX_SPAN_DAYS, 요청 검증). 나이스 일정과 하루짜리 일정은 end_date = schedule_date다.
-- - idx_schedules_source_date는 동기화가 그 달의 NEIS 행을 읽을 때 쓴다.
-- - idx_schedules_date는 목록 조회가 쓴다. 조회는 schedule_date를 [조회 시작일 - 30일, 조회 종료일]로 좁힌 뒤 end_date >= 조회 시작일로 거른다.

create table schedules (
    id            bigint                  not null auto_increment,
    schedule_date date                    not null,
    end_date      date                    not null default (schedule_date),
    title         varchar(100)            not null,
    content       varchar(1000)           null,
    source        enum ('NEIS', 'SCHOOL') not null,
    primary key (id),
    index idx_schedules_source_date (source, schedule_date),
    index idx_schedules_date (schedule_date)
) engine = InnoDB default charset = utf8mb4;
