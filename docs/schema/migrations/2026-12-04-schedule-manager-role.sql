-- users.role enum에 SCHEDULE_MANAGER(학생회·자치부, 일정 등록·수정·삭제만 가능)를 더한다.
--
-- 적용 순서: 1) 이 SQL을 적용한다. 2) 새 앱을 배포한다. 3) 권한을 준다(아래).
-- SQL을 먼저 적용하는 이유: 새 앱이 SCHEDULE_MANAGER를 저장할 때 enum에 값이 없으면 500이 난다.
-- 값만 더하므로 이전 앱에는 영향이 없다(이전 앱은 SCHEDULE_MANAGER를 쓰지 않는다).
-- 값을 목록 끝에 붙이므로 MySQL 8은 테이블을 다시 만들지 않고 메타데이터만 바꾼다(중간에 넣으면 테이블 복사가 일어난다).

alter table users modify column role enum ('ADMIN','USER','SCHEDULE_MANAGER') not null;

-- 확인: Type이 enum('ADMIN','USER','SCHEDULE_MANAGER')여야 한다.
show columns from users like 'role';

-- 권한 주기: 관리자 API(PATCH /admin/users/{userId}/role)를 쓰거나, DB에서 직접 바꾼다.
-- update users set role = 'SCHEDULE_MANAGER' where username = '<아이디>';
-- 바꾼 사용자의 이미 발급된 액세스 토큰은 만료(1시간)까지 이전 권한이다. 바로 적용하려면 다시 로그인하게 한다.

-- 롤백(앱을 이전 버전으로 되돌릴 때만): 이전 앱은 SCHEDULE_MANAGER를 읽지 못해(Role.valueOf 실패) 그 사용자의 로그인 등이 500이 된다.
-- 앱을 되돌리기 전에 먼저 USER로 바꾸고 enum을 되돌린다.
-- update users set role = 'USER' where role = 'SCHEDULE_MANAGER';
-- alter table users modify column role enum ('ADMIN','USER') not null;
