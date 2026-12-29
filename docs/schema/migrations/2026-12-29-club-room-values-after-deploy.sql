-- 저장된 교실 값을 ROOM_2_3에서 2-3으로 바꾼다(OPN-170).
-- 적용 시점: 새 앱이 뜬 것을 확인한 뒤. 배포 전에 실행하면 이전 앱이 2-3을 읽지 못해 동아리 조회가 500이 된다.
-- 2026-12-29-club-room-varchar.sql을 먼저 넣어야 한다. enum 컬럼이면 2-3을 담지 못해 실패한다.
-- 새 프론트가 배포되기 전까지는 이전 화면이 ROOM_2_3을 다시 저장할 수 있으니, 프론트 배포 뒤에 한 번 더 실행한다. 여러 번 실행해도 된다.
--
-- 되돌리기: 이 파일을 실행했거나 새 앱으로 교실을 저장한 뒤에는 이전 앱으로 되돌리면 동아리 조회가 500이 된다. 되돌리지 말고 고친 커밋을 배포한다.

-- 1. 겹치는 교실 확인. 행이 나오면 이미 2-3을 쓰는 동아리와 ROOM_2_3인 동아리가 따로 있는 것이다.
--    그대로 두면 2번이 unique 제약(uk_clubs_room)에 걸려 한 행도 바뀌지 않는다. 한쪽의 교실을 고친 뒤 진행한다.
select old_club.id, old_club.name, old_club.room, taken.id as taken_id, taken.name as taken_name
from clubs old_club
join clubs taken on taken.room = replace(substring(old_club.room, 6), '_', '-')
where old_club.room regexp '^ROOM_[1-5]_[1-9]$';

-- 2. 값 변환
update clubs set room = replace(substring(room, 6), '_', '-') where room regexp '^ROOM_[1-5]_[1-9]$';

-- 3. 확인. 0이어야 한다.
select count(*) from clubs where room regexp '^ROOM_[1-5]_[1-9]$';
