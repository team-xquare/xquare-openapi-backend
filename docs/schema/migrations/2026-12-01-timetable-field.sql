-- 시간표 TIMETABLE 분야(공개 단계, OPN-129). 2026-11-28-project-service-url.sql 다음에 적용한다.
-- 새 앱은 ddl-auto: validate라 배포 전에 스테이징·운영 DB에 먼저 적용해야 한다. 이전 앱은 TIMETABLE을 쓰지 않아 먼저 적용해도 그대로 동작한다.
-- 값을 목록 끝에 붙이므로 기존 행의 값은 바뀌지 않고, MySQL 8.0에서는 테이블 복사 없이 메타데이터만 바뀐다.
alter table api_project_fields
    modify column field enum ('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER','TIMETABLE') not null;

-- 롤백(이전 앱으로 되돌린 뒤 필요할 때만). TIMETABLE 행이 남아 있으면 enum에서 뺄 수 없으므로 먼저 지운다:
-- delete from api_project_fields where field = 'TIMETABLE';
-- alter table api_project_fields
--     modify column field enum ('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER') not null;
