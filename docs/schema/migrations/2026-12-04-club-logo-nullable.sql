-- 동아리 logo를 선택값으로 바꾼다. 로고 없이 등록·수정하면 null을 저장한다.
-- null 허용으로 푸는 변경이라 이전 앱도 그대로 뜬다. 배포 전에 먼저 적용한다(docs/deploy.md "스키마").
-- ddl-auto: validate는 nullable 여부를 보지 않아 빠뜨려도 앱은 뜨고, 로고 없이 저장할 때만 실패한다.
alter table clubs modify column logo varchar(255) null;
