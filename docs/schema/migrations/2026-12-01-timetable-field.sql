-- 시간표 TIMETABLE 분야(공개 단계, OPN-129). 2026-11-28-project-service-url.sql 다음에 적용한다.
-- 새 앱을 배포하기 전에 스테이징·운영 DB에 먼저 적용한다. ddl-auto: validate는 enum의 값 목록을 비교하지 않으므로
-- (Hibernate ColumnDefinitions.hasMatchingType은 타입 코드나 인자를 뗀 타입 이름만 본다) 빠뜨려도 앱은 정상 기동하고,
-- TIMETABLE을 넣은 분야 신청만 insert에서 실패해 500이 된다. 기동 성공으로 적용 여부를 판단하지 않는다.
-- 값을 목록 끝에 붙이므로 기존 행의 값은 바뀌지 않고, MySQL 8.0에서는 테이블 복사 없이 메타데이터만 바뀐다.
-- 이전 앱은 TIMETABLE을 쓰지 않아 먼저 적용해도 그대로 동작한다.
alter table api_project_fields
    modify column field enum ('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER','TIMETABLE') not null;

-- 롤백: 앱을 이전 버전(TIMETABLE 없음)으로 되돌리기 직전에(또는 동시에) TIMETABLE 행을 먼저 지운다.
-- 이전 앱은 분야를 EnumType.STRING으로 읽어서, TIMETABLE 행이 남아 있으면 그 프로젝트의 분야 조회가 변환 예외로 실패한다
-- (키 인증 필터가 승인 분야를 모두 읽으므로 그 프로젝트의 다른 분야 키 조회까지 500).
-- 다시 배포할 때 복구할 수 있게 지우기 전에 대상 행을 백업한다.
-- create table api_project_fields_timetable_backup as select * from api_project_fields where field = 'TIMETABLE';
-- delete from api_project_fields where field = 'TIMETABLE';
-- 지운 뒤 TIMETABLE만 신청했던 프로젝트는 분야가 0개이고 키(key_hash)만 남는다. 승인 분야가 없어 키로 열리는 경로는 없지만,
-- 그 프로젝트가 다시 신청하면 구분은 FIRST로 기록되고 키는 이미 있어 응답의 apiKey는 null이다.
-- enum 축소는 선택이다(행을 지웠으면 남겨 둬도 이전 앱은 동작한다):
-- alter table api_project_fields
--     modify column field enum ('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER') not null;
