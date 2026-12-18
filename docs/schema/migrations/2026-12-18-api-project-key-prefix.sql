-- 프로젝트 목록·상세의 keyPrefix(키 원문 앞 11글자)를 저장할 열을 더한다.
-- 앱 배포 전에 스테이징·운영 DB에 먼저 적용한다. ddl-auto: validate라 이 열이 없으면 새 앱이 기동하지 못한다.
-- 이전 앱은 이 열을 쓰지 않으므로 앱보다 먼저 적용해도 된다(nullable, 기본값 null).
-- 기존 행은 null로 남는다. 키 원문을 저장하지 않아 해시에서 앞자리를 되살릴 수 없고, 사용 기록으로 채우는 백필도 하지 않는다.
-- 사용자가 키를 재발급하면 그때 채워진다.
-- 되돌리기: 이전 앱으로 되돌린 뒤에 `alter table api_projects drop column key_prefix;`
alter table api_projects add column key_prefix varchar(11) null after key_hash;
