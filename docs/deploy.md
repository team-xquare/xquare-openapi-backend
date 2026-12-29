# 배포

스테이징과 운영은 같은 방식으로 배포한다. 서버 안의 self-hosted runner가 커밋을 받아 그 자리에서 이미지를 빌드하고 `docker compose`로 띄운다.

| | 스테이징 | 운영 |
|---|---|---|
| 서버(실제 이름·주소는 공개 저장소에 적지 않고 비공개 문서에서 관리) | LXC `<스테이징 서버 이름>` (`<스테이징 내부 IP>`) | LXC `<운영 서버 이름>` (`<운영 내부 IP>`) |
| 워크플로 | `.github/workflows/deploy-stag.yml` | `.github/workflows/deploy-prod.yml` |
| 트리거 | `develop` push, 수동 실행 | `main` push, 수동 실행(`main`을 골랐을 때만 돈다) |
| runner (이름 / 라벨) | `xquare-openapi-stag` / `stag` | `xquare-openapi-prod` / `prod` |

두 서버 모두 배포 폴더는 `/srv/xquare-openapi-backend`이고, 앱은 호스트 8080 포트로 열린다. 외부 도메인에서 이 포트로 보내는 프록시는 이 레포 밖에서 관리한다.

앱 컨테이너는 root가 아니라 전용 사용자(`app`, uid 10001)로 실행된다(`Dockerfile`). 앱이 쓰는 파일은 동아리 로고뿐이고(아래 "동아리 로고 파일"), 그 밖에는 jar 읽기 권한만 있으면 된다. 이미지를 바꾼 뒤 `docker compose exec app id`가 `uid=10001(app)`인지 확인한다.

## 앞단 프록시와 포트 (서버에서 확인할 것)

프록시(Nginx Proxy Manager 등)는 레포 밖에 있어 코드로 정하지 않고, 서버에서 아래를 확인하고 적용한다. 적용한 뒤에는 반드시 마지막의 확인 절차를 한다.

### 8080을 프록시만 쓰게 막기

기본 `compose.yml`은 8080을 호스트의 모든 인터페이스에 연다. 프록시 외에 같은 내부망의 다른 호스트가 직접 붙을 수 있으면 아래 중 하나로 막는다.

- `ufw`는 쓰지 않는다. Docker는 `ports`로 연 포트를 iptables의 nat·FORWARD 체인에서 처리하므로 ufw 규칙(INPUT)이 걸러 내지 못한다. `ufw status`에는 막힌 것으로 보여도 실제로는 열려 있다.
- 방법 A, 프록시가 같은 서버에서 돌 때: 서버의 `.env`에 `APP_BIND_ADDR=127.0.0.1`을 넣고 `docker compose up -d app`으로 컨테이너를 다시 만든다. 포트가 루프백에만 열려 다른 호스트는 직접 붙을 수 없다. 프록시는 `localhost:8080`으로 붙어야 한다. `compose.yml`은 `"${APP_BIND_ADDR:-0.0.0.0}:8080:8080"`이라 값이 없으면 IPv4의 모든 인터페이스에 열린다(예전 `8080:8080`은 IPv6에도 열렸다. 프록시가 IPv6로 붙는 서버가 있으면 이 점을 확인한다). `.env`는 추적되지 않아 배포의 `git checkout --force`에 지워지지 않고 서버마다 값을 따로 둘 수 있다. 워크플로의 헬스체크는 `docker compose port app 8080`이 알려 주는 실제 주소로 보내므로 이 값을 써도 배포가 실패하지 않는다. 이 변경이 들어가기 전 커밋으로 되돌리면(운영 되돌리기 포함) 옛 `compose.yml`이 `APP_BIND_ADDR`를 무시해 다시 모든 인터페이스에 열리고, 다음 정상 배포에서 원래대로 돌아온다.
- 프록시가 다른 호스트이면 바인딩 주소로는 출발지를 거를 수 없다. `APP_BIND_ADDR`에 서버의 내부 IP를 넣어도 같은 내부망의 다른 호스트가 그 주소로 그대로 붙는다(서버에 외부용 인터페이스가 따로 있을 때 그쪽만 닫는 효과뿐이다). 이 경우는 방법 B나 호스트 방화벽을 쓴다.
- 방법 B, `DOCKER-USER` 체인(프록시가 다른 호스트일 때): 프록시 외 출발지를 버린다.

  ```sh
  iptables -I DOCKER-USER -p tcp -m conntrack --ctorigdstport 8080 ! --ctorigsrc <프록시 IP> -j DROP
  ```

  출발지는 `-s`가 아니라 `--ctorigsrc`(연결의 원래 출발지)로 지정한다. `-s`를 쓰면 프록시 연결의 응답 패킷(출발지가 컨테이너 주소)까지 걸려 프록시의 모든 요청이 끊긴다. 규칙을 넣은 직후 프록시 도메인으로 요청이 되는지 먼저 확인하고, 안 되면 바로 같은 줄의 `-I`를 `-D`로 바꿔 실행해 되돌린다(`iptables -D DOCKER-USER -p tcp -m conntrack --ctorigdstport 8080 ! --ctorigsrc <프록시 IP> -j DROP`). 재부팅 뒤에도 남도록 `iptables-persistent` 등으로 저장한다. 서버가 LXC라 Docker의 iptables 구성이 다를 수 있어 호스트(Proxmox) 방화벽에서 막아도 된다.

### X-Forwarded-For 신뢰 범위 좁히기

`application.yaml`의 `internal-proxies` 기본값은 사설 대역 전체라, 직접 붙은 내부망 호스트가 보낸 `X-Forwarded-For`가 그대로 클라이언트 IP가 된다. 그러면 OTP 발송의 IP별 상한(시간당 30회)이 무력해진다. `.env`에 프록시 주소만 넣어 좁히고 `docker compose up -d app`으로 컨테이너를 다시 만든다.

```
SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES=<프록시 주소>/32
```

- 값은 앱 컨테이너가 보는 프록시의 출발지 주소여야 한다. 프록시가 다른 호스트면 보통 그 호스트의 내부 IP이지만, 프록시가 같은 서버에서 돌거나 중간에 주소 변환이 있으면 Docker 브리지 주소(172.x)가 보일 수 있다.
- 잘못 넣으면 프록시가 신뢰 목록에서 빠져 `X-Forwarded-For`를 아무도 인정받지 못하고, 모든 사용자의 요청이 프록시 주소 하나로 세어진다. 시간당 30회를 전체 사용자가 나눠 쓰므로 한 시간에 31번째 OTP 발송부터 모두 429를 받는다. 시작할 때는 걸러지지 않으니 좁힌 직후 아래 확인을 한다.
- 프록시가 클라이언트가 보낸 `X-Forwarded-For`를 덮어쓰는지(또는 실제 접속 IP를 맨 오른쪽에 붙이는지)도 확인한다. 그렇지 않으면 인터넷에서도 같은 우회가 된다.

### 확인 절차

앱은 요청 IP를 로그에 남기지 않는다. 대신 OTP 발송 IP 상한이 Redis에 `email_otp_ip_send_count:<IP>` 키로 쌓이므로 이 키로 앱이 센 IP를 본다(IPv6는 /64 접두사로 묶여 보인다).

1. 프록시 도메인으로 OTP 발송을 한 번 요청하되 위조 헤더를 붙인다: `curl -H 'X-Forwarded-For: 198.51.100.7' -X POST https://<도메인>/auth/email/otp ...`. 요청 본문은 `docs/openapi.yaml`을 따른다. 스테이징에서, 실제 학교 메일이 아닌 테스트 주소로 한다.
2. 서버의 배포 폴더에서 `docker compose exec redis redis-cli --scan --pattern 'email_otp_ip_send_count:*'`를 실행한다. 새로 생긴 키가 `198.51.100.7`이면 위조가 통하는 것이고, 실제 접속 IP면 정상이고, 프록시 주소(또는 172.x) 하나면 `INTERNAL_PROXIES`를 잘못 좁힌 것이다.
3. 서로 다른 두 곳에서 요청해 서로 다른 키가 생기는지 본다.
4. 프록시 도메인으로 요청이 계속 되는지 본 뒤, 8080을 막았다면 내부망의 다른 호스트에서 `curl <서버 IP>:8080/`이 연결되지 않아야 한다. 방법 A, B, 방화벽 어느 쪽이든 적용한 뒤에도 이 확인을 건너뛰지 않는다.

## 배포 흐름

1. `ubuntu-latest`에서 `./gradlew test`.
2. 서버의 runner가 배포 폴더에서 `git fetch` 후 `$GITHUB_SHA`로 checkout.
3. `docker compose build app && docker compose up -d app`. MySQL·Redis 컨테이너는 건드리지 않는다.
4. 앱 포트(`docker compose port app 8080`이 알려 주는 주소, 기본은 `localhost:8080`)가 401을 돌려줄 때까지 기다린다(인증이 필요한 경로라 401이면 앱이 요청을 받고 있는 것이다).
5. 남은 이미지 정리(`docker image prune -f`).

4번이 끝내 실패해도 앱 로그는 두 워크플로 모두 Actions 로그에 출력하지 않는다. 공개 저장소라 Actions 로그는 누구나 보고, 앱 로그에는 요청의 이메일 같은 값이 섞일 수 있다. 원인은 서버의 배포 폴더에서 `docker compose logs app`으로 본다. non-root 전환 직후 실패라면 로그에서 `Permission denied`나 `AccessDeniedException`을 먼저 찾는다. 스테이징은 로그 대신 마지막 HTTP 코드와 컨테이너 상태(종료 코드, 재시작 횟수, OOM 여부)만 Actions 로그에 남긴다.

스테이징에는 운영 같은 자동 되돌리기가 없다. 실패하면 앱이 내려간 채 남고, 고친 커밋을 `develop`에 올리면 다시 배포된다. DDL이 필요한 PR을 스테이징 DB에 DDL을 넣기 전에 `develop`에 병합해도 이렇게 내려간 채 남는다(아래 "스키마" 절). 스테이징은 QA용이라 이전 이미지를 유지하는 비용(`:prev` 태그, 배포 폴더 되돌리기)보다 단순함을 택했다. 필요해지면 `deploy-prod.yml`의 되돌리기 단계를 그대로 옮기면 된다.

워크플로의 외부 액션(`actions/checkout`, `actions/setup-java`, `gradle/actions/setup-gradle`)은 태그가 아니라 커밋 SHA로 고정하고 옆에 정확한 버전(예: `# v7.0.1`)을 주석으로 둔다. 레포에 Dependabot 설정은 아직 없어 올리기 전까지는 그대로이니 보안 수정이 나오면 직접 올린다. 버전을 올릴 때는 `gh api repos/<owner>/<repo>/git/ref/tags/<tag>`로 SHA를 찾고, `object.type`이 `tag`(annotated tag)이면 `gh api repos/<owner>/<repo>/git/tags/<sha>`로 한 번 더 따라가 커밋 SHA를 쓴다.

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

- 실행을 취소해도 되돌리기 단계는 돈다(`cancelled()` 조건). 다만 취소를 한 번 더 눌러 강제로 끝내거나 되돌리기 도중 끊기면 앱이 내려간 채 남을 수 있으니, 취소한 뒤에는 앱 포트가 401을 주는지 확인하고 아니면 위 명령으로 직접 되돌린다. 실제 취소로 이 동작을 시험하지는 않았다.
- 컬럼을 지우거나 타입을 바꾸는 DDL을 먼저 실행한 배포라면 이전 이미지는 `ddl-auto: validate`에서 막혀 되돌리기도 실패한다. 이때는 DDL을 되돌리거나 고친 커밋을 다시 배포한다.
- 컬럼을 더한 배포(예: 일정 `end_date`)는 이전 이미지로 되돌려도 뜨지만, 되돌린 동안 이전 앱이 행을 고치면 새 컬럼이 옛 값으로 남는다(일정 날짜를 고치면 `end_date`가 그대로). 다시 새 앱을 올릴 때는 진짜 여러 날 일정이 이미 있으므로 변경용 DDL 머리말의 재동기화 쿼리를 쓰지 않는다. `end_date < schedule_date`인 행만 확실히 어긋난 것이고, 날짜를 앞당긴 행은 여러 날 일정과 구분되지 않으니 되돌린 동안 고친 일정을 관리자에게 확인해 고친다.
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
- 선택: `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`(하나라도 없으면 OTP 메일 발송 실패. 아래 "메일 발송 계정" 참고), `NEIS_API_KEY`(없으면 급식·학사일정 동기화를 건너뜀). 그 밖의 키는 `src/main/resources/application.yaml` 참고.
- `CLUB_LOGO_STORAGE_PATH`는 `.env`가 아니라 `compose.yml`이 넣는다(볼륨 경로와 맞아야 하므로). 위 "동아리 로고 파일" 참고.

`.env`는 커밋하지 않고 서버에만 둔다. 값을 바꾼 뒤에는 `docker compose up -d app`으로 컨테이너를 다시 만들어야 반영된다.

### 메일 발송 계정 (구글 SMTP)

OTP 메일은 구글 계정으로 `smtp.gmail.com:587`에 로그인해 보낸다.

1. 보낼 구글 계정에 2단계 인증을 켜고 [앱 비밀번호](https://support.google.com/accounts/answer/185833)를 만든다. 학교·회사 계정은 관리자 설정에 따라 만들 수 없을 수 있다.
2. `.env`에 넣는다. 앱 비밀번호 16자리는 공백 없이 적는다.
   - `MAIL_USERNAME`: 구글 계정 주소
   - `MAIL_PASSWORD`: 앱 비밀번호(계정 비밀번호가 아님)
   - `MAIL_FROM`: 발신인. 예: `XQUARE <계정 주소>`. 주소는 `MAIL_USERNAME`과 같거나 그 계정의 "다른 주소에서 메일 보내기"에 등록한 별칭이어야 한다.
3. 서버에서 바깥으로 나가는 TCP 587이 열려 있는지 확인한다: `nc -vz -w 5 smtp.gmail.com 587`

구글 계정 비밀번호를 바꾸면 앱 비밀번호가 모두 폐기되므로 새로 만들어 넣어야 한다. 개인 계정은 [하루 500통](https://support.google.com/mail/answer/22839)까지 보낼 수 있다.

Resend를 쓰던 서버는 이 버전을 배포하기 **전에** 위 값을 넣는다. 넣지 않으면 앱은 뜨지만 OTP 메일이 모두 실패한다. `RESEND_API_KEY`는 더 이상 읽지 않으므로 배포를 확인한 뒤 지운다.

## 동아리 로고 파일

동아리 로고 업로드(`PUT /clubs/{clubId}/logo`)는 이미지를 DB가 아니라 앱 컨테이너의 디스크에 쓴다. 경로는 `club-logo.storage-path`(환경변수 `CLUB_LOGO_STORAGE_PATH`, 기본 `./data/club-logos`)다.

- `compose.yml`이 `CLUB_LOGO_STORAGE_PATH=/app/data/club-logos`를 넣고 그 경로에 이름 있는 볼륨 `club-logo-data`(실제 이름 `xquare-openapi-backend_club-logo-data`)를 붙인다. 볼륨이 없으면 배포로 컨테이너를 다시 만들 때마다 로고 파일이 사라지고, DB의 `clubs.logo_file`만 남아 로고 조회가 404가 된다.
- 앱은 uid 10001로 돈다. `Dockerfile`이 `/app/data/club-logos`를 `app` 소유로 만들어 두므로, Docker가 빈 볼륨을 처음 붙일 때 이 소유자를 볼륨에 복사해 쓰기가 된다. 볼륨을 직접 만들었거나 호스트 디렉터리(bind mount)로 바꿨다면 소유자를 10001로 맞춘다(`chown -R 10001:10001 <경로>`). 첫 배포 뒤 `docker compose exec app touch /app/data/club-logos/.write-test && docker compose exec app rm /app/data/club-logos/.write-test`로 쓰기를 확인한다. 실패하면 업로드가 500이다.
- 백업 대상이다. DB(`clubs.logo_file`)와 볼륨이 짝이므로 MySQL 백업과 같은 시점에 볼륨도 백업한다(예: `docker run --rm -v xquare-openapi-backend_club-logo-data:/data -v "$PWD":/backup alpine tar czf /backup/club-logos.tgz -C /data .`).
- 앞단 프록시의 요청 본문 상한도 확인한다. nginx 기본 `client_max_body_size`는 1MB라, 그대로면 1MB~2MB 로고가 앱에 닿기 전에 프록시의 413(HTML)으로 막힌다. 3MB 이상으로 둔다(앱의 multipart 요청 상한이 3MB). 지금 프록시 설정 값은 확인하지 못했다.
- 앱 인스턴스가 하나라는 전제다. 인스턴스를 늘리면 로컬 디스크를 공유하지 않으므로 공유 볼륨이나 오브젝트 스토리지로 옮겨야 한다.

## 앱 로그 보존

앱 로그는 표준 출력으로만 나간다(로그 설정이 없어 Spring Boot 기본 콘솔 로그, INFO 이상). 파일로 쓰지 않는다. `compose.yml`이 `app`의 로그 드라이버를 `journald`로 정해(태그 `xquare-openapi-backend-app`), 앱 로그는 호스트의 systemd 저널로 간다. MySQL·Redis는 서버 Docker 기본 드라이버 그대로다.

- 왜: Docker 기본 드라이버 `json-file`(그리고 `local`)은 로그를 컨테이너마다 저장해 컨테이너를 지우면 함께 지운다. 배포 3번(`docker compose up -d app`)은 새 이미지가 생기면 앱 컨테이너를 다시 만들고 운영 되돌리기(`--force-recreate`)도 다시 만들므로, 그대로면 앱 로그가 다음 배포까지만 남았다. 이 로그에는 관리자 신청 되돌리기의 처리 기록(`API_APPLICATION_REVERTED` 줄, `docs/api-spec-notes.md`)이 있고 DB에서는 그 기록이 지워지므로, 배포를 넘어 남겨야 한다.
- 저널은 컨테이너 밖(호스트)에 있어 컨테이너를 지우거나 다시 만들어도 줄이 남는다. 얼마나 남는지는 호스트 `/etc/systemd/journald.conf`가 정한다. 기본은 기간 제한이 없고(`MaxRetentionSec=0`) 디스크 사용량으로만 지운다(`SystemMaxUse`, 기본은 파일 시스템의 10%, 최대 4G). 이 디스크는 MySQL과 같으므로 필요하면 `SystemMaxUse`나 `MaxRetentionSec`를 정해 둔다. 아래 `/var/log/syslog` 사본이 있으면 그 사본이 쓰는 디스크는 이 설정으로 줄지 않는다.
- 저널이 디스크에 남으려면 `/var/log/journal`이 있어야 한다. 없으면(`Storage=auto`에서 메모리의 `/run/log/journal`만 쓰는 경우) 서버를 재부팅할 때 지워진다. `ls -d /var/log/journal`로 폴더가 있는지 본다.
- 보는 법:
  - 지금 떠 있는 컨테이너: 배포 폴더에서 `docker compose logs app`(journald 드라이버도 `docker logs`로 읽힌다). 지금 컨테이너의 줄만 나온다.
  - 이전 컨테이너까지: `journalctl -t xquare-openapi-backend-app`(태그는 `SYSLOG_IDENTIFIER`·`CONTAINER_TAG`로 들어간다). 시간 범위는 `--since '2026-12-18 09:00'`, 되돌리기 줄만은 `journalctl -t xquare-openapi-backend-app | grep API_APPLICATION_REVERTED`. 저널 읽기 권한이 없으면 `sudo`를 붙인다. 권한이 없는 계정(`docker` 그룹만 있는 `runner` 등)으로 치면 오류 대신 권한 안내 한 줄과 `-- No entries --`만 나와 기록이 없는 것처럼 보인다.
- 저널을 읽을 수 있는 사용자는 root와 `systemd-journal`·`adm`·`wheel` 그룹이다. 앱 로그에는 요청의 이메일 같은 값이 섞일 수 있고 저널에는 호스트의 다른 로그도 있으므로, 이 그룹에 사람을 넣을 때 주의한다. `runner` 사용자는 넣을 필요가 없다(`docker` 그룹이라 `docker compose logs app`으로 지금 컨테이너 로그는 읽는다).
- `/var/log/syslog` 사본: Ubuntu 기본 설정이면 journald가 받은 줄을 rsyslog로도 넘긴다(`/usr/lib/systemd/journald.conf.d/syslog.conf`의 `ForwardToSyslog=yes`). rsyslog 기본 규칙(`/etc/rsyslog.d/50-default.conf`의 `*.*;auth,authpriv.none -/var/log/syslog`)이 그 줄을 `/var/log/syslog`(`syslog:adm`, `0640`)에 쓰고, logrotate(`/etc/logrotate.d/rsyslog`)가 매주 돌려 4개를 남긴다(Ubuntu 24.04 기준, 크기 제한 없음. 다른 버전은 주기가 다를 수 있으니 서버의 그 파일로 확인한다). 그래서 되돌리기 줄을 포함한 앱 로그 전체가 저널과 별도로 4~5주 남고, 위의 `journald.conf` 보존 설정을 줄여도 이 사본은 줄지 않는다. 읽을 수 있는 쪽은 `adm` 그룹과 `syslog` 사용자다.
  - 두 서버의 실제 설정은 확인하지 않았다. 서버에서 `systemctl is-active rsyslog`와 `systemd-analyze cat-config systemd/journald.conf | grep -i ForwardToSyslog`로 본다(`active`이고 `ForwardToSyslog=yes`면 사본이 남는다). 이 설정을 배포한 뒤에는 `sudo grep -c xquare-openapi-backend-app /var/log/syslog`로 실제로 쌓이는지 본다.
  - 사본을 원치 않으면 서버의 `/etc/rsyslog.d/`에 기본 규칙보다 앞 번호 파일(예: `10-xquare-openapi-backend.conf`)로 `:programname, isequal, "xquare-openapi-backend-app" stop`을 두고 rsyslog를 다시 시작한다. 사본은 두되 크기를 묶으려면 `/etc/logrotate.d/rsyslog`에 `maxsize`를 둔다. 서버 설정이라 배포 담당이 정하고, 두 방법 모두 돌려 보지 않았다.
- 속도 제한: journald는 서비스마다 일정 시간에 받을 줄 수를 제한하고(`RateLimitIntervalSec`·`RateLimitBurst`, 기본 30초에 10000줄이며 남은 디스크 공간에 따라 몇 배로 늘어난다), 넘으면 그 구간의 나머지 줄을 버린다. journald 드라이버를 쓰는 컨테이너(이 저장소에서는 앱)의 로그는 dockerd가 저널로 보내므로 `docker.service` 하나의 한도로 센다(서버의 다른 컨테이너가 journald 드라이버를 쓰면 그것도 같은 한도에 든다). 평소 앱 로그 양은 측정하지 않았다.
  - `/var/log/syslog` 사본은 journald가 이 제한을 보기 전에 rsyslog로 넘기므로 제한을 받지 않는다(systemd v255 `journald-native.c` 소스로 판단, 돌려 보지 않음). 그래서 저널에서 버려진 줄이 `/var/log/syslog*`에는 남아 있을 수 있지만, rsyslog가 따라가지 못하면 거기서도 빠질 수 있어 보장은 없다. 같은 이유로 사본 쪽은 아래 흐름에서도 크기 상한 없이 커진다.
  - 한계: 아무나 받을 수 있는 키로 부르는 API의 실패 로그로 이 한도를 넘기면 그 구간에 커밋된 되돌리기의 `API_APPLICATION_REVERTED` 줄도 저널에서 버려진다. 예를 들어 `GET /timetables`는 시간표(공개) 분야 키로 부르고(12/18부터 키가 필요하고, 공개 분야는 신청 즉시 승인되므로 가입만 하면 키를 받는다), 나이스가 실패하는 동안에는 실패를 캐시하지 않고 요청마다 예외 스택 전체를 WARN으로 남겨(`GetTimetableUseCase`) 요청 하나가 여러 줄이 된다. 같은 흐름이 오래 이어지면 저널 상한(`SystemMaxUse`)을 채워 오래된 되돌리기 줄이 먼저 지워질 수도 있다. 대책(서버의 `RateLimitIntervalSec`·`RateLimitBurst` 조정, 공개 API 실패 로그를 한 줄로 줄이고 실패도 잠깐 캐시하기, 되돌리기 기록을 DB 처리 이력 테이블로 남기기)은 이 설정 변경의 범위 밖이다. 줄 수와 요청 수는 측정하지 않았다.
- 호스트에서 저널을 쓸 수 없으면 앱 컨테이너가 뜨지 못한다(Docker가 `journald is not enabled on this host`로 거부). `docker info --format '{{.Plugins.Log}}'`의 목록은 Linux dockerd면 늘 `journald`를 보여 주므로 이 확인이 되지 않는다. 새 서버를 준비하거나 이 설정을 처음 배포하기 전에, 서버에 이미 있는 이미지로 같은 드라이버를 한 번 띄워 본다. 둘 중 하나라도 실패하면 이 설정을 배포하지 않는다.
  1. `docker run --rm --log-driver journald --log-opt tag=xq-journald-check redis:7-alpine echo ok`가 `ok`를 출력하고 끝나는지.
  2. `journalctl -t xq-journald-check -n 1 --no-pager`(저널 읽기 권한이 없으면 `sudo`)에 `ok` 줄이 보이는지.
- 운영 되돌리기는 이전 커밋의 `compose.yml`로 컨테이너를 다시 만드므로, 이 설정이 들어오기 전 커밋으로 되돌리면 그동안은 다시 서버 기본 드라이버로 남는다.

## 스키마

`ddl-auto: validate`라 앱이 뜨기 전에 테이블이 있어야 한다. 마이그레이션 도구는 없다.

- 운영은 스테이징 DB에서 `mysqldump --no-data`로 뽑은 스키마를 그대로 넣어 만들었다. 새 서버도 같은 방법이 가장 확실하다.
- 엔티티를 바꾸는 PR은 운영·스테이징 DB에 직접 DDL을 실행해야 한다. 배포만 하면 validate에서 막혀 앱이 뜨지 않는다. 순서는 **DDL 먼저, 그다음 병합**이다. 스테이징은 `develop` push로 배포되므로 스테이징 DB에는 `develop` 병합 직전에, 운영 DB에는 `main` 병합 직전에 넣는다. 스테이징은 자동 되돌리기가 없어서, DDL 없이 `develop`에 병합하면 새 컨테이너가 validate에서 실패해 재시작을 반복하고 DDL을 넣을 때까지 내려간 채 남는다. 변경용 DDL 파일 머리말에 적용 시점이나 배포 직전에 한 번 더 할 일(예: `2026-12-04-schedule-end-date.sql`의 재동기화)이 있으면 그대로 따른다. 변경용 DDL은 `docs/schema/migrations/`에, 테이블별 전체 DDL은 `docs/schema/*.sql`에 있다.
