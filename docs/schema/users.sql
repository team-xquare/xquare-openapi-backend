-- 사용자(회원가입) 테이블. 운영 DB(MySQL 8)는 ddl-auto: validate라 앱을 띄우기 전에 먼저 만들어야 한다.
-- 엔티티 domain/user/User.kt 매핑 그대로다. Hibernate MySQLDialect가 만드는 DDL 모양에 맞췄고,
-- MySQL에서 직접 실행해 보지는 않았다(Docker가 없는 환경에서 정리했다). 새 DB에 적용하기 전에 스테이징에서 한 번 확인해 주세요.
-- 이미 운영 중인 DB는 `show create table users`로 아래와 비교해 제약 이름이 같은지만 확인하면 된다.
--
-- 계약:
-- - unique 제약 이름 uk_users_username, uk_users_email은 동시 가입으로 중복 검사를 통과한 요청이 제약에 걸렸을 때
--   UserUniqueConstraint가 어떤 값이 겹쳤는지 구분해 409로 바꾸는 데 쓴다. 이름이 다르면 구분하지 못하고 500이 난다.
-- - role은 Hibernate가 MySQL에서 만드는 그대로 enum이다. Role 값을 더하면 이 목록도 ALTER로 맞춘다.
--   SCHEDULE_MANAGER는 2026-12-04에 목록 끝에 더했다(migrations/2026-12-04-schedule-manager-role.sql). 끝에 붙여야 ALTER가 테이블을 복사하지 않는다.
--   ddl-auto: validate는 enum 값 목록을 비교하지 않아 빠뜨려도 앱은 뜨고 그 값을 저장할 때만 500이 난다.
-- - password는 BCrypt 해시(60자)만 담는다. ADMIN 계정을 만드는 API는 없다. 첫 ADMIN은 DB에서 role을 직접 바꾸고, 그 뒤로는 PATCH /admin/users/{userId}/role로 바꾼다.
-- - student_number는 학번(1000~3999)이지만 users에서는 범위를 DB가 검사하지 않는다(앱이 검사). 학생 명부(students)와 따로 저장한다.

create table users (
    id             bigint       not null auto_increment,
    username       varchar(15)  not null,
    password       varchar(60)  not null,
    student_number integer      not null,
    name           varchar(10)  not null,
    email          varchar(255) not null,
    role           enum ('ADMIN','USER','SCHEDULE_MANAGER') not null,
    primary key (id),
    constraint uk_users_username unique (username),
    constraint uk_users_email unique (email)
) engine = InnoDB default charset = utf8mb4;
