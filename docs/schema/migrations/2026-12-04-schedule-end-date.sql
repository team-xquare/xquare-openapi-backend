-- 일정 종료일(OPN-171). 2026-12-01-timetable-field.sql 다음에 적용한다(ddl-auto: validate).
-- 새 앱은 schedules.end_date가 없으면 뜨지 않으므로, 이 SQL을 끝까지 적용한 뒤 새 앱을 배포한다.
--
-- 적용 시점: 스테이징 DB는 develop 병합 직전, 운영 DB는 main 병합 직전에 적용한다. 미리 넣어 두지 않는다(아래 이유).
--
-- 순서: 1) 컬럼을 null 허용으로 추가 2) 기존 행을 end_date = schedule_date(하루짜리)로 채움 3) NOT NULL로 바꿈 4) 목록 조회 인덱스 추가.
-- 3)에서 기본값을 (schedule_date)로 둔다. 이 SQL 적용 후 새 앱으로 바뀌기 전까지 이전 앱이 end_date 없이 INSERT해도(나이스 동기화 04:10, 관리자 등록)
-- 하루짜리 일정으로 저장되어 NOT NULL 오류가 나지 않는다. 새 앱은 항상 end_date를 직접 넣는다.
-- 기본값은 INSERT에만 적용된다. 이전 앱은 end_date를 모르므로, 그사이 관리자가 이전 앱으로 일정 날짜를 고치면(PATCH) schedule_date만 바뀌고
-- end_date는 옛 날짜로 남는다(뒤로 옮기면 종료일이 시작일보다 이르고, 앞으로 옮기면 여러 날 일정이 생긴다).
-- 그래서 새 앱이 그 DB에서 뜨기 직전에 아래 재동기화를 한 번 더 실행하고 확인 쿼리로 0을 본다. 병합한 뒤 배포 워크플로가 컨테이너를 바꾸기 전
-- (test 잡이 도는 몇 분)에 실행하고, 그 몇 분 동안은 이전 앱으로 일정을 수정하지 않는다.
--   update schedules set end_date = schedule_date where end_date <> schedule_date;
-- 새 앱이 뜨기 전에는 여러 날 일정을 만들 방법이 없어 모든 행이 하루짜리여야 하므로 이 쿼리는 안전하다. 새 앱이 뜬 뒤에는 실행하지 않는다
-- (진짜 여러 날 일정의 종료일을 지운다). 새 앱을 이전 이미지로 되돌렸다가 다시 올릴 때도 같은 이유로 쓰지 않는다(docs/deploy.md 되돌리기 항목).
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

-- 확인: 새 앱이 뜨기 전에는 0이어야 한다(뜬 뒤에는 여러 날 일정이 있어 0이 아니다). 적용 직후와 위 재동기화 뒤에 실행한다.
select count(*) as invalid_rows from schedules where end_date is null or end_date <> schedule_date;
