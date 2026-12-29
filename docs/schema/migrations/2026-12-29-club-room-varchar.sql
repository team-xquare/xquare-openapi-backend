-- 동아리 교실(clubs.room)을 enum에서 문자열로 바꾼다(OPN-170). 정해진 목록 없이 "2-3", "세미나 2-3" 같은 이름을 1~20자로 받는다.
-- 적용 시점: 새 앱 배포 전. 스테이징은 develop 병합 직전, 운영은 main 병합 직전에 넣는다.
-- 이전 앱은 이 컬럼에서도 그대로 뜨고 읽고 쓴다(MySQL 8.4에서 확인). 저장된 ROOM_2_3 값과 unique 제약(uk_clubs_room)은 그대로 남는다.
-- 빠뜨려도 ddl-auto: validate는 통과해 새 앱이 뜨지만, enum 목록에 없는 이름을 저장할 때 500이 난다.
-- 여러 번 실행해도 된다.
--
-- 저장된 값(ROOM_2_3 -> 2-3)은 여기서 바꾸지 않는다. 이전 앱은 2-3을 읽지 못해 동아리 조회가 500이 된다.
-- 새 앱이 뜬 뒤에 2026-12-29-club-room-values-after-deploy.sql을 실행한다.
alter table clubs modify column room varchar(20) not null;
