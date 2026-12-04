-- 일정 종료일(OPN-171). 2026-12-01-timetable-field.sql 다음에 적용한다(ddl-auto: validate).
-- 새 앱은 schedules.end_date가 없으면 뜨지 않으므로, 이 SQL을 끝까지 적용한 뒤 새 앱을 배포한다.
--
-- 순서: 1) 컬럼을 null 허용으로 추가 2) 기존 행을 end_date = schedule_date(하루짜리)로 채움 3) NOT NULL로 바꿈 4) 목록 조회 인덱스 추가.
-- 3)에서 기본값을 (schedule_date)로 둔다. 이 SQL 적용 후 새 앱으로 바뀌기 전까지 이전 앱이 end_date 없이 INSERT해도(나이스 동기화 04:10, 관리자 등록)
-- 하루짜리 일정으로 저장되어 NOT NULL 오류가 나지 않는다. 새 앱은 항상 end_date를 직접 넣는다.
-- 다른 열을 쓰는 식 기본값은 MySQL 8.0.13 이상에서 된다(운영·스테이징 compose는 mysql:8.4).
-- 다시 실행하면 1)과 4)는 이미 있다는 오류가 난다. 그때는 2)~3)만 다시 실행한다(2는 null인 행만 채운다).

-- 1)
alter table schedules add column end_date date null after schedule_date;

-- 2)
update schedules set end_date = schedule_date where end_date is null;

-- 3)
alter table schedules modify column end_date date not null default (schedule_date);

-- 4) 목록 조회(schedule_date 범위, 출처 조건 없음)용. 기존 idx_schedules_source_date는 source가 앞이라 이 조회에 쓰이지 않는다.
create index idx_schedules_date on schedules (schedule_date);

-- 확인: 0이어야 한다.
select count(*) as invalid_rows from schedules where end_date is null or end_date < schedule_date;
