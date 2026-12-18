-- QA용 mock 데이터(계정·프로젝트·분야 신청·사용 기록). 스테이징처럼 QA를 하는 DB에만 넣는다. 운영 DB에는 넣지 않는다.
-- 먼저 docs/schema/migrations/의 2026-11-28-*.sql을 모두 적용해야 한다(빈 프로젝트·분야별 목적·구분·서비스 URL·사용 기록 확장).
-- 다시 실행해도 된다: 앞부분에서 qa_로 시작하는 계정과 그 계정의 프로젝트·신청·사용 기록을 지우고 새로 넣는다.
--
-- 계정 (비밀번호 원문은 저장소에 두지 않는다. 팀 채널로 전달받는다. DB에는 BCrypt 해시만 있고 계정마다 비밀번호가 다르다)
--   qa_admin  ADMIN  관리자 화면(신청 승인·반려, 사용 기록)
--   qa_user1  USER   프로젝트 2개: 키 발급·공개/교내 승인, 제한 대기·반려
--   qa_user2  USER   관리자가 승인한 제한 분야가 있는 프로젝트
--   qa_user3  USER   분야를 아직 신청하지 않은 빈 프로젝트(키 없음)
--   qa_user4  USER   만료된 키
--
-- 주의: 계정 이메일(qa.*@dsm.hs.kr)은 QA가 받을 수 있는 메일함인지 확인하지 않은 주소다. 실제 학교 도메인이라 다른 사람의 주소일 수도 있으니 이 주소로 OTP를 보내지 않는다.
--   이메일 인증 토큰이 필요한 흐름(교내·제한 분야가 있으면 분야 신청·추가, 키 재발급·갱신, 비밀번호 재설정)은 토큰의 이메일과 계정 이메일이 같아야 하므로 이 계정 그대로는 시험할 수 없다.
--   시험하려면 QA가 받을 수 있는 @dsm.hs.kr 주소로 해당 계정의 이메일을 먼저 바꾼다. 예: update users set email = '받을수있는주소@dsm.hs.kr' where username = 'qa_user3';
--   (회원가입 흐름은 QA 본인 주소로 새 계정을 만들어 시험한다.)
--
-- API 키 (원문은 저장소에 두지 않는다. 팀 채널로 전달받아 X-API-Key 헤더에 넣는다. DB에는 SHA-256 해시만 있다)
--   급식 알리미   MEAL·SCHEDULE 승인
--   학생 인증 봇  STUDENT 대기, TEACHER 반려, CLUB 미신청 → 학생·교사·동아리 조회는 403
--   시간표 위젯   STUDY_SUPERVISOR·TEACHER 승인, STUDENT 대기
--   만료 테스트   SCHEDULE 승인이지만 만료 → 401 API_KEY_EXPIRED
--
-- 비밀번호나 키를 바꾸려면 새 BCrypt 해시·SHA-256 해시로 이 파일의 값을 바꾸고, 이미 넣은 서버에는 다시 실행한다.
--
-- 이미 넣은 DB: 2026-12-01 이전 버전의 이 파일을 넣은 DB는 계정 비밀번호와 키가 공개 히스토리에 있다. 이 파일을 다시 실행해 값을 바꾼다.
--   다시 실행하기 전에 qa_admin의 id를 적어 두고(select id from users where username = 'qa_admin'),
--   qa 계정 소유가 아닌 프로젝트에 대한 처리 내역이 있는지 본다(다시 실행하면 qa_admin의 id가 바뀐다).
--     select f.* from api_project_fields f join api_projects p on p.id = f.project_id
--      where f.decided_by = (select id from users where username = 'qa_admin')
--        and p.user_id not in (select id from users where username like 'qa!_%' escape '!');
--   값을 바꾼 뒤 1시간(액세스 토큰 만료 PT1H)은 이전 ADMIN 액세스 토큰이 통할 수 있다.
--   실행 뒤 새 해시가 들어갔는지 확인한다(해시 앞 12자가 이 파일의 값과 같아야 한다).
--     select username, left(password, 12) from users where username like 'qa!_%' escape '!';
--
-- 실행 조건: 이 파일 전체는 #72의 docs/schema/migrations/2026-11-28-api-usage-logs-detail.sql이 적용된 DB에서만 끝까지 실행된다.
--   그 마이그레이션이 없는 develop 스키마에서는 api_usage_logs의 user_id 등이 없어 첫 delete에서 멈추고 비밀번호가 바뀌지 않는다.
--   그런 DB에는 파일 맨 끝의 주석 처리된 update 블록만 골라 실행한다.
-- 시각: api_projects·api_project_fields는 한국 시간, api_usage_logs.occurred_at은 UTC로 저장한다(앱과 같음).

set names utf8mb4;
set @now = convert_tz(utc_timestamp(6), '+00:00', '+09:00');

-- 1) 이전 mock 데이터 지우기
delete l from api_usage_logs l join users u on u.id = l.user_id where u.username like 'qa!_%' escape '!';
delete f from api_project_fields f join api_projects p on p.id = f.project_id join users u on u.id = p.user_id where u.username like 'qa!_%' escape '!';
delete p from api_projects p join users u on u.id = p.user_id where u.username like 'qa!_%' escape '!';
delete from users where username like 'qa!_%' escape '!';

-- 2) 계정
insert into users (username, password, student_number, name, email, role) values
    ('qa_admin', '$2a$10$o3GIoKyyaCzz0.QHGrGviO5F6vMXgu9a6UIbr4iLcjxN8c1IHW0Sq', 1101, 'QA관리자', 'qa.admin@dsm.hs.kr', 'ADMIN'),
    ('qa_user1', '$2a$10$TBEC9qd9XsS9xyy39sVaIuzGYPfdc7ym5az0uRwOB6w3nQU4oJ3li', 2101, 'QA학생일', 'qa.user1@dsm.hs.kr', 'USER'),
    ('qa_user2', '$2a$10$E7JuRJbfVdUWAOwyaBy6I.IXIhhPsk3HPp7mZfE.1ZUBqBKp.IDS.', 2202, 'QA학생이', 'qa.user2@dsm.hs.kr', 'USER'),
    ('qa_user3', '$2a$10$7cNBpSvcYsAUBkummO/mXe828J7X3hG5nh2T2zyAd8jyWepYPqee2', 3103, 'QA학생삼', 'qa.user3@dsm.hs.kr', 'USER'),
    ('qa_user4', '$2a$10$ofwDvtrHItUjcrvcFfK95uJtnwz/Gzh3mBouNZJfjXfDaIw9NZyAm', 1304, 'QA학생사', 'qa.user4@dsm.hs.kr', 'USER');
set @admin = (select id from users where username = 'qa_admin');
set @u1 = (select id from users where username = 'qa_user1');
set @u2 = (select id from users where username = 'qa_user2');
set @u3 = (select id from users where username = 'qa_user3');
set @u4 = (select id from users where username = 'qa_user4');

-- 3) 프로젝트
insert into api_projects (user_id, name, service_url, key_hash, issued_at, expires_at, created_at) values
    (@u1, '급식 알리미', 'https://meal-alimi.example.com', 'ad0c3cb4113290580efa57126030c75c1d19fbac8a52cededc8a659864468ba0',
        @now - interval 10 day, @now + interval 50 day, @now - interval 10 day);
set @p1 = last_insert_id();
insert into api_projects (user_id, name, service_url, key_hash, issued_at, expires_at, created_at) values
    (@u1, '학생 인증 봇', null, '4e064abb73ff2ac42455b8f4b6ccb8a3a29ba10f7ed33921959bf4a96d3d7052',
        @now - interval 3 day, @now + interval 57 day, @now - interval 3 day);
set @p2 = last_insert_id();
insert into api_projects (user_id, name, service_url, key_hash, issued_at, expires_at, created_at) values
    (@u2, '시간표 위젯', 'https://widget.example.com', '42f18030ceec18dc9fb7d380209c2eaa9fdbad59dc1a7a6b11f478196ba957ac',
        @now - interval 7 day, @now + interval 53 day, @now - interval 7 day);
set @p3 = last_insert_id();
insert into api_projects (user_id, name, service_url, key_hash, issued_at, expires_at, created_at) values
    (@u3, '준비 중 프로젝트', null, null, null, null, @now - interval 1 day);
set @p4 = last_insert_id();
insert into api_projects (user_id, name, service_url, key_hash, issued_at, expires_at, created_at) values
    (@u4, '만료 테스트', null, '3e8babfea13fb67b0787472f3ed754f7fa119f6924151239abc1536b6b89ba29',
        @now - interval 70 day, @now - interval 10 day, @now - interval 70 day);
set @p5 = last_insert_id();

-- 4) 분야 신청 (관리자 신청 목록: 대기 2건, 관리자 승인 1건, 반려 1건 + 자동 승인)
--    새 신청으로 생길 수 있는 상태만 넣는다. 공개(MEAL·TIMETABLE)·교내(SCHEDULE·CLUB·STUDY_SUPERVISOR)는 신청하면 바로 승인돼 decided_by가 null이고,
--    제한(STUDENT·TEACHER)만 대기로 들어가 관리자가 승인·반려한다.
insert into api_project_fields (project_id, field, purpose, application_type, status, reject_reason, applied_at, decided_at, decided_by) values
    (@p1, 'MEAL', '반 단톡방에 매일 급식을 올리려고 합니다.', 'FIRST', 'APPROVED', null, @now - interval 10 day, @now - interval 10 day, null),
    (@p1, 'SCHEDULE', '급식과 함께 학사 일정도 알려 주려고 합니다.', 'FIRST', 'APPROVED', null, @now - interval 10 day, @now - interval 10 day, null),
    (@p2, 'STUDENT', '동아리 지원서에서 학번으로 학생을 확인하려고 합니다.', 'FIRST', 'PENDING', null, @now - interval 3 day, null, null),
    (@p2, 'TEACHER', '지원서를 확인할 담당 선생님을 보여 주려고 합니다.', 'ADDITIONAL', 'REJECTED', '선생님 실명이 필요한 이유를 구체적으로 적어 주세요.', @now - interval 2 day, @now - interval 1 day, @admin),
    (@p3, 'STUDY_SUPERVISOR', '오늘의 자습 감독 선생님을 위젯에 보여 줍니다.', 'FIRST', 'APPROVED', null, @now - interval 7 day, @now - interval 7 day, null),
    (@p3, 'CLUB', '동아리 부원 명단을 위젯에 보여 줍니다.', 'ADDITIONAL', 'APPROVED', null, @now - interval 6 day, @now - interval 6 day, null),
    (@p3, 'TEACHER', '감독 선생님의 담당 과목을 함께 보여 줍니다.', 'ADDITIONAL', 'APPROVED', null, @now - interval 6 day, @now - interval 5 day, @admin),
    (@p3, 'STUDENT', '자습 출석을 학번으로 확인하려고 합니다.', 'ADDITIONAL', 'PENDING', null, @now - interval 4 hour, null, null),
    (@p5, 'SCHEDULE', '학사 일정 알림', 'FIRST', 'APPROVED', null, @now - interval 70 day, @now - interval 70 day, null);

-- 5) 사용 기록 (관리자 사용 기록 화면: 성공·401·403·만료·공개 호출, 단계 필터)
--    앱이 실제로 남기는 조합만 넣는다. 키 인증 단계에서 막힌 401·403은 컨트롤러에 닿지 않아 route가 'UNMAPPED'이고,
--    access_level은 요청 경로의 분야 단계다. 학생 인증 봇의 403 두 건은 학생 조회(제한)와 동아리 조회(교내, 12/4 결정)다.
--    급식·시간표도 12/18부터 키 조회라 키로 부르면 project_id·key_prefix가 남고 단계는 PUBLIC이다. ADMIN 토큰으로 부르면 관리자 user_id만 남는다.
set @utc = utc_timestamp(6);
insert into api_usage_logs (occurred_at, http_method, route, http_status, duration_ms, project_id, user_id, key_prefix, error_code, access_level) values
    (@utc - interval 50 minute, 'GET', '/meals', 200, 12, @p1, @u1, 'xq_lVPO', null, 'PUBLIC'),
    (@utc - interval 45 minute, 'GET', '/schedules', 200, 18, @p1, @u1, 'xq_lVPO', null, 'SCHOOL'),
    (@utc - interval 40 minute, 'GET', '/schedules/{scheduleId}', 404, 9, @p1, @u1, 'xq_lVPO', 'SCHEDULE_NOT_FOUND', 'SCHOOL'),
    (@utc - interval 35 minute, 'GET', 'UNMAPPED', 403, 6, @p2, @u1, 'xq_gsHI', 'API_KEY_FIELD_FORBIDDEN', 'RESTRICTED'),
    (@utc - interval 30 minute, 'GET', 'UNMAPPED', 403, 5, @p2, @u1, 'xq_gsHI', 'API_KEY_FIELD_FORBIDDEN', 'SCHOOL'),
    (@utc - interval 25 minute, 'GET', '/study-supervisors/day', 200, 21, @p3, @u2, 'xq_Npb8', null, 'SCHOOL'),
    (@utc - interval 20 minute, 'GET', '/teachers', 200, 34, @p3, @u2, 'xq_Npb8', null, 'RESTRICTED'),
    (@utc - interval 15 minute, 'GET', '/teachers/{teacherId}', 200, 15, @p3, @u2, 'xq_Npb8', null, 'RESTRICTED'),
    (@utc - interval 10 minute, 'GET', 'UNMAPPED', 401, 4, @p5, @u4, 'xq_v0CL', 'API_KEY_EXPIRED', 'SCHOOL'),
    (@utc - interval 8 minute, 'POST', '/projects/{projectId}/fields', 201, 40, null, @u3, null, null, null),
    (@utc - interval 5 minute, 'POST', '/admin/api-applications/{applicationId}/approve', 200, 27, null, @admin, null, null, null),
    (@utc - interval 2 minute, 'GET', '/timetables', 200, 210, null, @admin, null, null, 'PUBLIC');

-- 대체 절차: #72 마이그레이션이 없는 DB에서 값만 바꿀 때 아래 주석을 풀어 실행한다(위 본문의 값과 같다).
-- update users set password = '$2a$10$o3GIoKyyaCzz0.QHGrGviO5F6vMXgu9a6UIbr4iLcjxN8c1IHW0Sq' where username = 'qa_admin';
-- update users set password = '$2a$10$TBEC9qd9XsS9xyy39sVaIuzGYPfdc7ym5az0uRwOB6w3nQU4oJ3li' where username = 'qa_user1';
-- update users set password = '$2a$10$E7JuRJbfVdUWAOwyaBy6I.IXIhhPsk3HPp7mZfE.1ZUBqBKp.IDS.' where username = 'qa_user2';
-- update users set password = '$2a$10$7cNBpSvcYsAUBkummO/mXe828J7X3hG5nh2T2zyAd8jyWepYPqee2' where username = 'qa_user3';
-- update users set password = '$2a$10$ofwDvtrHItUjcrvcFfK95uJtnwz/Gzh3mBouNZJfjXfDaIw9NZyAm' where username = 'qa_user4';
-- update api_projects set key_hash = 'ad0c3cb4113290580efa57126030c75c1d19fbac8a52cededc8a659864468ba0' where name = '급식 알리미' and user_id = (select id from users where username = 'qa_user1');
-- update api_projects set key_hash = '4e064abb73ff2ac42455b8f4b6ccb8a3a29ba10f7ed33921959bf4a96d3d7052' where name = '학생 인증 봇' and user_id = (select id from users where username = 'qa_user1');
-- update api_projects set key_hash = '42f18030ceec18dc9fb7d380209c2eaa9fdbad59dc1a7a6b11f478196ba957ac' where name = '시간표 위젯' and user_id = (select id from users where username = 'qa_user2');
-- update api_projects set key_hash = '3e8babfea13fb67b0787472f3ed754f7fa119f6924151239abc1536b6b89ba29' where name = '만료 테스트' and user_id = (select id from users where username = 'qa_user4');
-- 실행 뒤: select username, left(password, 12) from users where username like 'qa!_%' escape '!';
