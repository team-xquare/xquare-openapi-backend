-- 동아리 CLUB 분야를 교내에서 제한 단계로 되돌린다(12/1 디자인 기준). 2026-12-01-timetable-field.sql 다음에 적용한다.
-- 스키마는 바뀌지 않는다. 교내 단계였던 동안 신청과 동시에 자동 승인된 동아리 행만 대기(PENDING)로 되돌린다.
--
-- 적용 시점: 앱 배포와 같은 시점에 적용한다. 앱을 먼저 배포하면 되돌리기 전까지 자동 승인된 키로
-- 동아리 응답(부원 학번·이름)이 계속 열려 있고, 마이그레이션을 먼저 적용하면 새 앱이 뜨기 전까지
-- 이전 앱에서 이미 쓰던 키가 403이 된다. 두 작업 사이 간격을 짧게 둔다.
-- 시각은 앱과 같은 서울 시각(Asia/Seoul) 기준이다. 이 SQL은 시각 값을 쓰지 않고 decided_at을 null로 비운다.
--
-- 대상 판별: field = 'CLUB' and status = 'APPROVED' and decided_by is null.
-- 자동 승인 행은 decided_by가 null이다. 관리자가 직접 승인한 행(decided_by not null)은 그대로 둔다.
-- 자동 승인은 같은 신청에서 decided_at = applied_at으로 기록되므로 decided_by null이 자동 승인의 표지다.

-- 1) 실행 전: 대상 행을 조회해 건수와 내용을 기록한다(되돌릴 때 필요하므로 백업 테이블도 만든다).
select id, project_id, status, applied_at, decided_at, decided_by
from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

select count(*) as target_count
from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

create table api_project_fields_club_restricted_backup as
select * from api_project_fields
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

-- 2) 되돌리기
update api_project_fields
set status = 'PENDING', decided_at = null
where field = 'CLUB' and status = 'APPROVED' and decided_by is null;

-- 3) 실행 후 확인: 첫 번째는 0이어야 하고, 두 번째는 실행 전 건수와 같아야 하며, 세 번째는 관리자가 승인한 행만 남는다.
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

-- 영향: 되돌린 행의 프로젝트는 승인 전까지 GET /clubs, GET /clubs/{id}가 403 API_KEY_FIELD_FORBIDDEN이다.
-- 키와 다른 분야는 그대로다. 관리자 신청 목록(대기)에 나타나므로 관리자가 승인하면 다시 열린다.
-- 이 행은 이미 사용 중인 신청이므로 신청자에게 재승인이 필요하다고 알린다.

-- 롤백(원래 자동 승인 상태로 복원): 앱을 이전 버전으로 되돌릴 때만 사용한다. 백업의 원래 값으로 되돌리고,
-- 그 사이 관리자가 승인·반려한 행은 건드리지 않도록 아직 대기이고 decided_by가 null인 행만 복원한다.
-- update api_project_fields f
--     join api_project_fields_club_restricted_backup b on b.id = f.id
-- set f.status = b.status, f.decided_at = b.decided_at
-- where f.status = 'PENDING' and f.decided_by is null;
-- drop table api_project_fields_club_restricted_backup;
