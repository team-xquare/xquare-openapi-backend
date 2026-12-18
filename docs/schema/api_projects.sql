-- API 키 프로젝트 단위 구조(명세 #57). 앱 기동 전에 적용한다(ddl-auto: validate).
-- - api_projects는 프로젝트 하나에 키 하나다. 이름만으로 만들고, 키 원문 대신 SHA-256 16진수 해시만 두며, 첫 분야 신청 전에는 key_hash가 null이다.
--   issued_at은 키 발급·재발급 시각, expires_at은 만료 시각이다(모두 Asia/Seoul, null이면 아직 발급 전 또는 만료 없음).
--   key_prefix는 지금 키 원문의 앞 11글자("xq_" + 8글자, api_usage_logs.key_prefix와 같은 형식)다. 발급 전이거나
--   이 열이 생기기 전에 발급한 키는 null이다(해시에서 되살릴 수 없음, 재발급하면 채워짐). 기존 DB는 migrations/2026-12-18-api-project-key-prefix.sql.
-- - api_project_fields는 프로젝트의 분야별 사용 목적·신청 구분(FIRST/ADDITIONAL)·승인 상태다. 관리자 API의 applicationId가 이 테이블의 id다.
-- - 기존 DB는 migrations/2026-11-28-project-structure.sql, migrations/2026-11-28-project-service-url.sql,
--   migrations/2026-12-01-timetable-field.sql, 순서로 바꾼다. migrations/2026-12-01-club-restricted.sql은 12/4 결정(동아리 교내)으로 적용하지 않는다.
--   decided_by는 처리한 관리자의 userId이고 자동 승인이면 null이다. 프로젝트를 지울 때 앱이 함께 지운다.
-- - unique 제약 이름(uk_api_projects_user_id_name, uk_api_project_fields_project_id_field)은
--   앱이 동시 요청 충돌을 409로 바꾸는 데 쓰는 계약이라 바꾸지 않는다.
-- - 엔티티가 FK를 두지 않아 FK 없이 만든다(Hibernate create 결과와 같음).
-- - 이 구조는 사용자당 키 1개였던 api_keys, api_key_applications(#35~#48)를 대체한다. 옮길 데이터가 없으면 먼저 지운다.
--   drop table if exists api_key_applications;
--   drop table if exists api_keys;
create table api_projects (
    id         bigint       not null auto_increment,
    user_id    bigint       not null,
    name       varchar(30)  not null,
    service_url varchar(255),
    key_hash   varchar(64),
    key_prefix varchar(11),
    issued_at  datetime(6),
    expires_at datetime(6),
    created_at datetime(6)  not null,
    primary key (id),
    unique key uk_api_projects_user_id_name (user_id, name),
    unique key uk_api_projects_key_hash (key_hash)
) engine = InnoDB default charset = utf8mb4;

create table api_project_fields (
    id            bigint       not null auto_increment,
    project_id    bigint       not null,
    field         enum ('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER','TIMETABLE') not null,
    purpose       varchar(200) not null,
    application_type enum ('ADDITIONAL','FIRST') not null,
    status        enum ('APPROVED','PENDING','REJECTED') not null,
    reject_reason varchar(200),
    applied_at    datetime(6)  not null,
    decided_at    datetime(6),
    decided_by    bigint,
    primary key (id),
    unique key uk_api_project_fields_project_id_field (project_id, field),
    -- 관리자 신청 목록(상태로 거르고 applied_at, id 역순)을 정렬 없이 읽기 위한 인덱스
    index ix_api_project_fields_status_applied (status, applied_at, id)
) engine = InnoDB default charset = utf8mb4;
