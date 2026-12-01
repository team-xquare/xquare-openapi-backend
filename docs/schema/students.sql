-- 학생 명부 테이블. 운영 DB(MySQL 8)는 ddl-auto: validate라 앱을 띄우기 전에 먼저 만들어야 한다.
-- 엔티티 domain/student/Student.kt 매핑 그대로다. Hibernate MySQLDialect가 만드는 DDL 모양에 맞췄고,
-- MySQL에서 직접 실행해 보지는 않았다(Docker가 없는 환경에서 정리했다). 새 DB에 적용하기 전에 스테이징에서 한 번 확인해 주세요.
-- 이미 운영 중인 DB는 `show create table students`로 아래와 비교해 제약 이름이 같은지만 확인하면 된다.
--
-- 순서: 이 파일 -> teachers.sql -> clubs.sql. 소속 동아리 컬럼 students.club_id와 FK fk_students_club은 clubs.sql이 더한다
-- (동아리 테이블이 먼저 있어야 해서 여기에는 넣지 않았다).
--
-- 계약:
-- - unique 제약 이름 uk_students_student_number는 동시 등록·수정으로 학번이 겹쳤을 때 409 STUDENT_NUMBER_ALREADY_EXISTS로
--   바꾸는 데 쓴다. 이름이 다르면 구분하지 못하고 500이 난다.
-- - student_number는 1000~3999(앞 1자리 학년, 다음 1자리 반, 마지막 2자리 번호)이고 범위는 앱이 검사한다.
-- - 학생을 JPQL로 지울 때 동아리 쪽 연관(clubs.manager_id)은 DB가 null로 바꾼다(clubs.sql의 fk_clubs_manager).

create table students (
    id             bigint       not null auto_increment,
    student_number integer      not null,
    name           varchar(10)  not null,
    birth_date     date         not null,
    email          varchar(255) not null,
    primary key (id),
    constraint uk_students_student_number unique (student_number)
) engine = InnoDB default charset = utf8mb4;
