-- 동아리 로고 업로드(12/4). 업로드한 로고의 저장 파일 이름. 로고가 없으면 null(ddl-auto: validate).
-- nullable 컬럼 추가라 이전 앱도 그대로 뜬다. 배포 전에 먼저 적용한다(docs/deploy.md "스키마").
alter table clubs add column logo_file varchar(100) null after logo;
