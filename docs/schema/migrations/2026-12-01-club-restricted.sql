-- [적용하지 않는다] 12/4 결정(남우현)으로 동아리는 다시 교내다. 이 파일은 12/1 #80 이력으로만 남긴다.
-- 이미 적용했다면 대기로 되돌린 동아리 행을 관리자가 승인하거나 아래 롤백 또는
-- update api_project_fields set status='APPROVED', decided_at = convert_tz(utc_timestamp(6), '+00:00', '+09:00') where field='CLUB' and status='PENDING' 로 승인한다.
--
-- 동아리 CLUB 분야를 교내에서 제한 단계로 되돌린다(12/1 디자인 기준). 2026-12-01-timetable-field.sql 다음에 적용한다.
-- 스키마는 바뀌지 않는다. 교내 단계였던 동안 신청과 동시에 자동 승인된 동아리 행만 대기(PENDING)로 되돌린다.
--
-- 적용 순서(고정): 1) 새 앱을 배포하고 이전 버전 인스턴스가 모두 내려간 것을 확인한다. 2) 이 SQL을 적용한다.
-- 3) 마지막에 확인 쿼리를 다시 실행한다.
-- 앱을 먼저 배포하는 이유: 새 앱만 남은 뒤에는 자동 승인된 동아리 행이 새로 생길 수 없어서 update 한 번으로 완전히 닫힌다.
-- 그 사이(SQL 적용 전)에는 기존 자동 승인 키로 동아리 응답이 열려 있지만, 이는 배포 전과 같은 상태다.
-- SQL을 먼저 적용하면 안 된다: 이전 앱이 살아 있는 동안 들어온 동아리 신청은 이전 코드가 다시 APPROVED(decided_by null)로 저장하고,
-- 이 행은 이미 끝난 update의 대상이 아니라서 새 앱이 뜬 뒤에도 승인 상태로 남는다. 어쩔 수 없이 먼저 적용했다면
-- 새 앱만 남은 뒤 아래 1)~3)을 다시 실행한다(백업 테이블은 이미 있으므로 재실행할 때는 create table 대신 insert into ... select).
-- 시각은 앱과 같은 서울 시각(Asia/Seoul) 기준이다. 이 SQL은 시각 값을 쓰지 않고 decided_at을 null로 비운다.
--
-- 대상 판별: field = 'CLUB' and status = 'APPROVED' and decided_by is null.
-- 자동 승인 행은 decided_by가 null이다(decided_by를 채우는 것은 관리자 승인·반려뿐). 관리자가 직접 승인한 행(decided_by not null)은 그대로 둔다.
-- MySQL Workbench 등 safe update 모드에서는 update가 1175 오류로 막힐 수 있다. update가 백업 테이블과 id로 join하므로
-- 보통은 통과하지만, 막히면 해당 세션에서만 SET SQL_SAFE_UPDATES = 0 으로 풀고 끝나면 되돌린다.

-- 1) 실행 전: 대상 행을 조회해 건수와 내용을 기록한다. 되돌릴 때 필요하므로 백업 테이블도 만든다.
--    백업에는 사용 목적 원문과 프로젝트 id가 들어 있고 키 해시는 없다.
select id, project_id, status, applied_at, decided_at, decided_by
from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

select count(*) as target_count
from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

-- create table은 DDL이라 트랜잭션으로 묶이지 않는다. 재실행(이미 백업 테이블이 있음)이면 아래 create 대신 insert를 쓴다.
create table api_project_fields_club_restricted_backup as
select * from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;
-- 재실행: insert into api_project_fields_club_restricted_backup
--     select * from api_project_fields f
--     where f.field = 'CLUB' and f.status = 'APPROVED' and f.decided_by is null
--       and not exists (select 1 from api_project_fields_club_restricted_backup b where b.id = f.id);

-- 2) 되돌리기: 백업한 행만 바꾼다(백업 = 바뀐 행). 백업 뒤에 새로 생긴 행은 바뀌지 않고 아래 확인에서 드러난다.
update api_project_fields f
    join api_project_fields_club_restricted_backup b on b.id = f.id
set f.status = 'PENDING', f.decided_at = null
where f.field = 'CLUB' and f.status = 'APPROVED' and f.decided_by is null;

-- 3) 실행 후 확인(마지막에 다시 한 번 실행한다): 첫 번째는 0이어야 한다. 0이 아니면 백업 뒤에 생긴 행이므로
--    1)의 재실행 insert와 2)를 다시 돌린다. 두 번째는 실행 전 건수와 같아야 하고, 세 번째는 관리자가 승인한 행만 남는다.
select count(*) as remaining_auto_approved
from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

select count(*) as now_pending
from api_project_fields f
join api_project_fields_club_restricted_backup b on b.id = f.id
where f.status = 'PENDING' and f.decided_at is null;

select id, project_id, status, decided_by
from api_project_fields
where field = 'CLUB' and status = 'APPROVED';

-- 영향: 되돌린 행의 프로젝트는 승인 전까지 GET /clubs, GET /clubs/{id}가 403 API_KEY_FIELD_FORBIDDEN이다(키 인증이 승인 분야를
-- 요청마다 DB에서 읽어서 update 직후부터 적용). 키와 다른 분야는 그대로다. 관리자 신청 목록(대기)에 나타나므로 승인하면 다시 열린다.
-- 이미 사용 중이던 신청이므로 신청자에게 재승인이 필요하다고 알린다.
--
-- 노출 기간 조회: 사용 기록의 access_level은 기록 시점의 값이라 배포 전 /clubs 기록은 SCHOOL로 남는다. 단계 필터(제한)가 아니라
-- 분야=CLUB(경로 /clubs, /clubs/{clubId})와 상태 200으로 조회하고, 1)의 project_id와 맞춰 보면 재승인 심사에 쓸 수 있다.
--
-- 백업 테이블 정리: 롤백하지 않기로 정하고 되돌린 행의 승인 처리가 끝나 안정화되면 지운다(사용 목적 원문이 들어 있다).
-- drop table api_project_fields_club_restricted_backup;

-- 롤백(원래 자동 승인 상태로 복원): 앱을 이전 버전으로 되돌릴 때만 사용한다. 백업의 원래 값으로 되돌리고,
-- 그 사이 관리자가 승인·반려한 행은 건드리지 않도록 아직 대기이고 decided_by가 null인 행만 복원한다.
-- update api_project_fields f
--     join api_project_fields_club_restricted_backup b on b.id = f.id
-- set f.status = b.status, f.decided_at = b.decided_at
-- where f.status = 'PENDING' and f.decided_by is null;
-- drop table api_project_fields_club_restricted_backup;
