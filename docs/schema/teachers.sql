-- 교직원 테이블. 운영 DB(MySQL 8)는 ddl-auto: validate라 앱을 띄우기 전에 먼저 만들어야 한다.
-- 엔티티 domain/teacher/Teacher.kt 매핑 그대로다. Hibernate MySQLDialect가 만드는 DDL 모양에 맞췄고,
-- MySQL에서 직접 실행해 보지는 않았다(Docker가 없는 환경에서 정리했다). 새 DB에 적용하기 전에 스테이징에서 한 번 확인해 주세요.
-- 이미 운영 중인 DB는 `show create table teachers`로 아래와 비교해 컬럼과 enum 값이 같은지 확인하면 된다.
--
-- 순서: students.sql -> 이 파일 -> clubs.sql(clubs.teacher_id가 이 테이블을 가리킨다).
--
-- 계약:
-- - grade, class_num은 담임이 아니면 둘 다 null이다(앱이 한쪽만 있는 입력을 400으로 막는다).
-- - subject, position은 Hibernate가 MySQL에서 만드는 그대로 enum이다. TeacherSubject·TeacherPosition 값을 더하면 이 목록도
--   ALTER로 맞춘다. ddl-auto: validate는 enum 값 목록을 비교하지 않아 빠뜨려도 앱은 뜨고 그 값을 저장할 때만 500이 난다.
-- - 교직원을 JPQL로 지울 때 clubs.teacher_id는 DB가 null로, study_supervisor_assignments.teacher_id 행은 DB가 지운다
--   (각각 clubs.sql, study_supervisors.sql의 FK).

create table teachers (
    id         bigint      not null auto_increment,
    name       varchar(10) not null,
    grade      integer,
    class_num  integer,
    subject    enum ('ALGEBRA','ENGLISH','JAVA','MATH','MUSIC') not null,
    office     varchar(30) not null,
    is_manager bit         not null,
    position   enum ('ACADEMIC_AFFAIRS','INDUSTRY_COOPERATION','MEISTER') not null,
    primary key (id)
) engine = InnoDB default charset = utf8mb4;
