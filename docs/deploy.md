# 배포

스테이징과 운영은 같은 방식으로 배포한다. 서버 안의 self-hosted runner가 커밋을 받아 그 자리에서 이미지를 빌드하고 `docker compose`로 띄운다.

| | 스테이징 | 운영 |
|---|---|---|
| 서버 | LXC `XQUARE-openapi-server-stag` (10.0.1.20) | LXC `XQUARE-openapi-server` (10.0.1.19) |
| 워크플로 | `.github/workflows/deploy-stag.yml` | `.github/workflows/deploy-prod.yml` |
| 트리거 | `develop` push, 수동 실행 | `main` push, 수동 실행(`main`을 골랐을 때만 돈다) |
| runner (이름 / 라벨) | `xquare-openapi-stag` / `stag` | `xquare-openapi-prod` / `prod` |

두 서버 모두 배포 폴더는 `/srv/xquare-openapi-backend`이고, 앱은 호스트 8080 포트로 열린다. 외부 도메인에서 이 포트로 보내는 프록시는 이 레포 밖에서 관리한다.

## 배포 흐름

1. `ubuntu-latest`에서 `./gradlew test`.
2. 서버의 runner가 배포 폴더에서 `git fetch` 후 `$GITHUB_SHA`로 checkout.
3. `docker compose build app && docker compose up -d app`. MySQL·Redis 컨테이너는 건드리지 않는다.
4. `localhost:8080/`이 401을 돌려줄 때까지 기다린다(인증이 필요한 경로라 401이면 앱이 요청을 받고 있는 것이다).
5. 남은 이미지 정리(`docker image prune -f`).

운영(`deploy-prod.yml`)은 여기에 두 가지가 더 있다.

- `github.ref`가 `refs/heads/main`일 때만 돈다. 수동 실행에서 다른 브랜치를 고르면 두 잡 모두 건너뛴다.
- 2번의 checkout 전에 배포 폴더의 커밋을 남긴다(로그의 `previous deploy commit: <sha>` 줄). 3번 전에 지금 떠 있는 컨테이너의 이미지를 `xquare-openapi-backend-app:prev`로 태그해 둔다.
- 컨테이너를 바꾼 뒤 4번이 실패하거나 실행이 취소되면, 배포 폴더를 남겨 둔 이전 커밋으로 `git checkout --force --detach`하고 `:prev`를 `:latest`로 다시 태그한 뒤 `docker compose up -d --no-build --force-recreate app`으로 되돌리고 다시 401을 기다린다. 배포 폴더도 함께 돌리므로 이전 이미지가 이전 커밋의 `compose.yml`로 뜬다. 이미지 정리는 성공했을 때만 한다.
- 4번이나 되돌리기가 실패해도 앱 로그는 Actions 로그에 출력하지 않는다. 공개 저장소라 Actions 로그는 누구나 보고, 운영 앱 로그에는 요청의 이메일 같은 값이 섞일 수 있다. 원인은 운영 서버의 배포 폴더에서 `docker compose logs app`으로 본다.
- `:prev`의 이미지 이름은 `docker compose config --images app`에서 온다. 이 옵션은 운영 서버에서 아직 실행해 보지 않았으므로, 첫 `main` 배포 때 "Keep running image for rollback" 단계가 성공했는지 본다. 이 단계가 실패하면 빌드 전에 멈추므로 운영 앱은 그대로다. `compose.yml`의 `app`에 `image:`를 넣으면 이름이 바뀌므로 아래 명령의 이름도 함께 바꾼다.

### 운영 배포가 실패했을 때

- 워크플로가 되돌리기까지 실패했거나 직접 되돌려야 하면, 운영 서버의 배포 폴더에서 아래를 실행한다. `<이전 커밋>`은 실패한 실행의 "Checkout commit in deploy dir" 단계 로그에 찍힌 `previous deploy commit`이다(`git reflog`로도 찾을 수 있다). 이미지만 되돌리면 실패한 커밋의 `compose.yml`로 뜨고, 나중에 누가 배포 폴더에서 빌드하면 실패한 코드가 다시 올라가므로 커밋도 함께 돌린다.

  ```sh
  git checkout --force --detach <이전 커밋>
  docker tag xquare-openapi-backend-app:prev xquare-openapi-backend-app:latest
  docker compose up -d --no-build --force-recreate app
  ```

- 실행을 취소해도 되돌리기 단계는 돈다(`cancelled()` 조건). 다만 취소를 한 번 더 눌러 강제로 끝내거나 되돌리기 도중 끊기면 앱이 내려간 채 남을 수 있으니, 취소한 뒤에는 `localhost:8080/`이 401을 주는지 확인하고 아니면 위 명령으로 직접 되돌린다. 실제 취소로 이 동작을 시험하지는 않았다.
- 컬럼을 지우거나 타입을 바꾸는 DDL을 먼저 실행한 배포라면 이전 이미지는 `ddl-auto: validate`에서 막혀 되돌리기도 실패한다. 이때는 DDL을 되돌리거나 고친 커밋을 다시 배포한다.
- `:prev`는 배포 직전에 떠 있던 컨테이너의 이미지다. 직전 배포가 실패해 컨테이너가 재시작을 반복하던 상태였다면 `:prev`도 그 이미지이므로, 이때는 정상 커밋을 다시 배포한다.
- 실패한 배포의 이미지는 원인 확인용으로 남고 다음 성공 배포 때 지워진다. 실패가 이어지면 이미지가 배포마다 쌓이고 MySQL과 같은 디스크를 쓰므로 `docker system df`로 용량을 확인하고, 원인을 본 뒤 `docker image prune -f`로 지운다.

## 서버를 새로 준비할 때

워크플로는 이미 준비된 서버에 배포만 한다. 새 서버는 root로 아래를 한 번 해 둔다.

1. Docker 공식 apt 저장소로 `docker-ce`, `docker-ce-cli`, `containerd.io`, `docker-buildx-plugin`, `docker-compose-plugin` 설치.
2. `runner` 사용자를 만들고 `docker` 그룹에 넣는다.
3. `runner`로 `/srv/xquare-openapi-backend`에 레포를 clone한다(공개 레포라 인증 불필요).
4. 같은 폴더에 `.env`를 만든다. 소유자 `runner`, 권한 600. 키는 아래 "환경변수" 참고.
5. `docker compose up -d --wait mysql redis` 후 스키마를 만든다(아래 "스키마").
6. `docker compose build app && docker compose up -d app`.
7. 레포 설정에서 Actions의 fork PR 승인 정책을 "모든 외부 기여자 승인 필요"로 둔다. API 값은 `all_external_contributors`이고 `gh api repos/team-xquare/xquare-openapi-backend/actions/permissions/fork-pr-contributor-approval`로 확인한다. `pull_request` 워크플로는 PR 쪽 파일로 돌기 때문에, fork에서 `runs-on: [self-hosted, prod]`인 워크플로를 넣어 PR을 열면 이 레포 워크플로에 `pull_request` 트리거가 없어도 운영 runner가 그 잡을 받는다. runner를 등록하기 전에 이 설정을 먼저 확인한다.
   - 승인 정책은 승인 버튼을 누르기 전까지만 막는다. 승인하면 PR 쪽 워크플로 파일이 그대로 실행되고, runner 사용자는 `docker` 그룹이라 `.env`와 MySQL 볼륨까지 읽을 수 있다. 그래서 외부 PR의 워크플로 실행을 승인하기 전에 `.github/workflows/` 아래 변경과 `runs-on` 값을 먼저 확인하고, `self-hosted`(또는 `prod`·`stag`) 라벨이 들어 있으면 승인하지 않는다.
   - 이 설정 하나에 기대지 않으려면 레포 설정에서 할 일이 더 있다(아직 하지 않음, 조직 관리자 권한 필요): runner를 조직 runner group으로 옮겨 공개 저장소 허용을 끄거나 그룹의 허용 워크플로를 `team-xquare/xquare-openapi-backend/.github/workflows/deploy-prod.yml@refs/heads/main`(스테이징은 `deploy-stag.yml@refs/heads/develop`)으로 고정하고, `main`에 PR 필수 규칙을 건다. 지금은 `main` 보호 규칙과 rulesets가 없어 쓰기 권한자가 `main`에 직접 push하면 리뷰 없이 운영 배포가 된다.
8. GitHub Actions runner를 `runner` 사용자로 `~/actions-runner`에 설치하고 `./config.sh --labels <stag|prod> --name <이름>`으로 등록한 뒤, root로 `./svc.sh install runner && ./svc.sh start`해서 systemd 서비스로 돌린다. 등록 토큰은 `gh api -X POST repos/team-xquare/xquare-openapi-backend/actions/runners/registration-token --jq .token`(레포 admin 권한 필요).

compose의 모든 서비스가 `restart: unless-stopped`라 서버가 재부팅돼도 다시 뜬다.

## 환경변수 (`.env`)

`compose.yml`이 `app`에 `.env`를 통째로 넘기고, `DB_URL`·`REDIS_HOST`·`REDIS_PORT`는 compose가 직접 넣는다.

- `DB_USERNAME`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`: MySQL 컨테이너가 처음 뜰 때 이 값으로 계정을 만든다. 볼륨이 생긴 뒤에 바꾸면 반영되지 않는다.
- `JWT_SECRET`: 32바이트 이상. 서버마다 따로 만든다(`openssl rand -hex 32`). 그래서 스테이징 토큰은 운영에서 통하지 않는다.
- `JPA_DDL_AUTO=validate`
- `CORS_ALLOWED_ORIGINS`: 프론트엔드 origin. 비우면 브라우저의 다른 origin 요청이 모두 막힌다.
- 선택: `RESEND_API_KEY`, `MAIL_FROM`(없으면 OTP 메일 발송 실패), `NEIS_API_KEY`(없으면 급식·학사일정 동기화를 건너뜀). 그 밖의 키는 `src/main/resources/application.yaml` 참고.

`.env`는 커밋하지 않고 서버에만 둔다. 값을 바꾼 뒤에는 `docker compose up -d app`으로 컨테이너를 다시 만들어야 반영된다.

## 스키마

`ddl-auto: validate`라 앱이 뜨기 전에 테이블이 있어야 한다. 마이그레이션 도구는 없다.

- 운영은 스테이징 DB에서 `mysqldump --no-data`로 뽑은 스키마를 그대로 넣어 만들었다. 새 서버도 같은 방법이 가장 확실하다.
- 엔티티를 바꾸는 PR은 운영·스테이징 DB에 직접 DDL을 실행해야 한다. 배포만 하면 validate에서 막혀 앱이 뜨지 않는다. 순서는 **DDL 먼저, 그다음 `main` 병합**이다. 변경용 DDL은 `docs/schema/migrations/`에, 테이블별 전체 DDL은 `docs/schema/*.sql`에 있다.
