# API 명세 검토 메모

`docs/openapi.yaml`을 노션 "xquare open API"의 API 명세서(38개)와 기능 명세서(31개)로 만들면서 확인한 것들입니다.

- **명세 충돌**: 두 명세서가 다른 곳입니다. 모두 API 명세서를 따랐고, 무엇을 골랐는지 함께 적었습니다.
- **빈 곳**: 두 명세서 어디에도 없어서 구현 전에 정해야 하는 것입니다. YAML에는 넣지 않았습니다.

공통으로 반복되는 빈 곳:
- 입력 검증 실패(필수값 누락, 형식 오류, 길이 초과)의 HTTP 상태와 에러 코드가 대부분 없습니다. 회원가입·로그인·재발급만 현재 구현에 맞춰 `400 INVALID_INPUT`을 넣었습니다.
- PATCH가 부분 수정인지 전체 교체인지, 생략한 필드와 `null`을 어떻게 처리하는지가 정해지지 않았습니다.
- 목록 조회의 정렬 기준과 `page`/`size` 범위 위반 시 응답이 없습니다.
- 에러 응답 `message` 문구는 정의돼 있지 않아서, 예시에는 노션의 에러 설명을 옮겨 적었습니다.
- 급식 조회는 공개(ALL) API인데 노션 에러 표에 `401 INVALID_TOKEN`이 있습니다. 401을 내지 않기로 정하고 YAML에서 뺐습니다(#21, 아래 급식 항목). 12/18부터는 급식도 API 키(MEAL) 조회라 `401 INVALID_API_KEY`·`403 API_KEY_FIELD_FORBIDDEN`을 냅니다.

# 인증/인가

### 명세 충돌
- 회원가입 기본 권한: 기능 명세서 `MEMBER` / API 명세서 `USER` / 채택: `USER`
- 오류 코드 표기: 기능 명세서 `OtpNotFound`, `OtpMismatch`, `EmailNotVerified`, `UsernameAlreadyExists` (PascalCase 예외명) / API 명세서 `OTP_NOT_FOUND`, `OTP_MISMATCH`, `EMAIL_NOT_VERIFIED`, `USERNAME_ALREADY_EXISTS` / 채택: API 명세서의 UPPER_SNAKE_CASE
- 기능명 표기: 기능 명세서 "토큰 재발급" / API 명세서 "access token 재발급" / 채택: summary는 기능 명세서의 "토큰 재발급", 경로·필드는 API 명세서 기준
- 기능 명세서(토큰 재발급)는 상세기능이 "토큰을 재발급한다" 한 줄뿐이고 나머지는 템플릿 문구; 충돌 없음, API 명세서 내용만 사용

### 빈 곳
- 회원가입 400 INVALID_INPUT: API 명세서에 없음. 현재 구현 기준으로만 추가함
- OTP 발송·검증 이메일은 앞뒤 공백을 지우고 소문자로 바꾼 뒤 `^[a-z0-9_-]+(\.[a-z0-9_-]+)*@dsm\.hs\.kr$`로 검사하며 빈 문자열도 `400 INVALID_EMAIL_FORMAT`으로 정함. 로컬 파트는 영문·숫자·`.`·`_`·`-`만 허용하고(허용 목록), 점은 앞뒤에 오거나 연달아 올 수 없음(#22, #31 리뷰). 메일 서버가 대소문자, `+태그`, 따옴표(`"victim"@`)·역슬래시·괄호 주석 같은 표기를 같은 메일함으로 배달할 수 있어, 그대로 두면 같은 메일함을 가리키는 다른 문자열로 이메일별 제한과 가입 중복 검사를 우회할 수 있기 때문. 소문자로 바꾼 값을 OTP·발송 제한 키와 이메일 인증 토큰에 쓰고, 회원가입도 같은 함수로 앞뒤 공백 제거·소문자화한 뒤 같은 허용 목록으로 검사하고(형식 오류는 `400 INVALID_INPUT`), 그 값으로 토큰의 이메일과 비교하고 저장함. 그래서 앞뒤 공백이 있는 값으로 OTP를 받았다면 같은 값으로 가입할 수 있음. 토큰에 저장된 이메일도 같은 방식으로 정규화해 비교하므로, 정규화 전 코드(#20)가 대소문자를 그대로 저장한 토큰(최대 600초)도 배포 직후 그대로 쓸 수 있음(#31 리뷰). 누락·null·깨진 JSON 및 빈 OTP는 `400 INVALID_INPUT`. 비어 있지 않은 OTP의 자리수·숫자 형식은 검사하지 않고 비교 결과에 따라 `OTP_MISMATCH` 또는 `OTP_NOT_FOUND`를 반환함.
- 로그인·재발급 필드 누락: 명세에 없어 회원가입과 같은 `400 INVALID_INPUT`으로 정함(#10)
- 로그인 계정 잠금(ACCOUNT_LOCKED)의 해제 조건 및 잠금 기간 미정(기능 명세서에도 "미정"으로 기재). 정해질 때까지 구현하지 않기로 함(#10)
- 로그인 실패 횟수 카운트 기준(누적/연속, 초기화 시점, 아이디 기준 여부) 미정
- 오류 응답의 message 문구: 두 명세서 모두 정의하지 않아 YAML의 message 예시는 설명을 한국어로 옮긴 임의 문구임
- OTP 재발송은 기존 값을 덮어쓰고 TTL 300초를 다시 설정함. 저장·발송 실패는 `500 EMAIL_SEND_FAILED`이며 저장값이 해당 발송의 OTP와 같을 때만 원자적으로 정리하고 원래 실패 원인과 정리 실패는 로그로 남김.
- OTP 발송 용도(`purpose`, 12/17 프론트 요청): 명세에 없어 정함. 선택값이고 `SIGNUP`이면 이미 가입된 이메일을 `409 EMAIL_ALREADY_EXISTS`, `PASSWORD_RESET`이면 가입되지 않은 이메일을 `404 USER_NOT_FOUND`로 발송 전에 알려 줌. 기존 오류 코드·메시지를 그대로 씀. 없으면 가입 여부를 보지 않아 API 키 신청 등 기존 호출은 그대로 동작함. 확인은 발송 제한을 세기 전에 하므로 거절된 요청은 쿨다운·발송 횟수를 쓰지 않음. 대신 이 API로 `@dsm.hs.kr` 이메일의 가입 여부를 발송 제한 없이 알 수 있음(가입 여부 노출을 감수하고 사용자 안내를 택함). 인증 토큰에는 용도를 저장하지 않으므로 용도 없이 받은 토큰으로도 가입·재설정은 기존처럼 됨.
- OTP 발송 제한·오입력 횟수(#22): 명세에 없어 정함. 값은 모두 `otp.*` 설정(환경변수)으로 바꿀 수 있음.
  - 같은 이메일 재발송 쿨다운 60초(`OTP_RESEND_COOLDOWN`). 걸리면 `429 OTP_RESEND_TOO_SOON`.
  - 발송 상한: 이메일당 1시간 5회(`OTP_MAX_SENDS_PER_EMAIL`), IP당 1시간 30회(`OTP_MAX_SENDS_PER_IP`, 창은 `OTP_SEND_WINDOW`). 둘 다 `429 OTP_SEND_LIMIT_EXCEEDED`(어느 쪽인지 구분하지 않음). IP 상한은 학교 NAT 뒤에서 한 반이 동시에 가입하는 경우를 생각해 넉넉하게 잡음.
  - 오입력: 코드가 아니라 이메일 기준으로 첫 오입력부터 1시간(`OTP_ATTEMPT_WINDOW`) 동안 5회(`OTP_MAX_ATTEMPTS`)까지. 재발송해도 초기화하지 않음. 5번째 오입력에서 코드를 폐기하고(5번째 OTP_MISMATCH, 이후 OTP_NOT_FOUND), 창이 끝날 때까지 발송을 `429 OTP_ATTEMPTS_EXCEEDED`로 막음. 검증 성공 시에만 횟수를 지움. 그래서 한 이메일에 대한 추측은 1시간에 5번으로 묶임. 대신 정상 사용자도 5번 틀리면 최대 1시간 기다려야 함.
  - 시간 창은 첫 발송(첫 오입력)부터 세는 고정 창. 거부된 요청은 횟수에 넣지 않음.
  - 429 응답에는 `Retry-After` 헤더(초, 올림)를 붙임. 여러 제한에 동시에 걸리면 오입력 → 이메일 상한 → IP 상한 → 쿨다운 순으로 먼저 걸린 제한의 남은 시간임. 브라우저가 읽을 수 있게 CORS `Access-Control-Expose-Headers`에도 추가함.
  - 발송 실패(500)여도 쿨다운과 발송 횟수는 되돌리지 않음. 타임아웃이면 메일이 실제로 나갔을 수 있고, 메일 서비스 장애 중에 재시도가 몰리는 것도 막기 위함. 사용자는 최대 60초 뒤 다시 요청하면 됨.
  - IP는 `request.remoteAddr` 기준이며 앱 코드는 `X-Forwarded-For`를 직접 읽지 않음. `server.forward-headers-strategy`(`SERVER_FORWARD_HEADERS_STRATEGY`) 기본값을 `native`로 둠(#22 리뷰). `none`이면 프록시(Ingress) 뒤에서 모든 요청이 프록시 IP 하나로 세져 IP 상한(30회)이 전체 사용자에게 걸리기 때문. `native`면 Tomcat RemoteIpValve가 직접 연결한 쪽이 내부망 대역(Spring Boot 4.1.1의 `server.tomcat.remoteip.internal-proxies` 기본값: 10/8, 172.16/12, 192.168/16, 169.254/16, 100.64/10, 127/8, fc00::/7, fe80::/10, ::1)일 때만 `X-Forwarded-For`를 반영하고, 그중 오른쪽부터 처음 나오는 내부망·신뢰 프록시가 아닌 IP를 remoteAddr로 씀. 공인 IP에서 직접 붙은 요청의 헤더는 무시됨. 앞에 Cloudflare 같은 외부 프록시가 더 있으면 그 대역을 `server.tomcat.remoteip.trusted-proxies`에 넣어야 함.
  - 신뢰 프록시 대역은 환경변수로 바꿀 수 있음(#31 리뷰): `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES`(`server.tomcat.remoteip.internal-proxies`, 쉼표로 구분한 CIDR, 기본값은 위 Spring Boot 기본값 그대로), `SERVER_TOMCAT_REMOTEIP_TRUSTED_PROXIES`(`server.tomcat.remoteip.trusted-proxies`, 기본값 없음). 기본값이면 동작은 이전과 같음.
  - 두 값은 CIDR만 받고 `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES`는 빈 값을 받지 않음(#31 리뷰). 어기면 앱이 뜨지 않음(`TrustedProxyRangesValidator`). 환경변수를 빈 문자열로 주면(Helm `value: ""` 등) 기본값이 아니라 빈 값이 들어오고, Tomcat은 빈 값이면 내부망 프록시를 믿지 않아 Ingress IP 하나가 모든 사용자의 remoteAddr가 됨. `/`가 없는 값(단일 IP 등)은 Tomcat이 CIDR이 아니라 정규식으로 읽음. 단일 IP는 `/32`(IPv6는 `/128`)를 붙임. 기본 대역을 쓰려면 변수를 아예 지움.
  - 운영 앞단(Ingress·LB) 요구사항(#31 리뷰, 실제 설정은 확인하지 못함). RemoteIpValve는 `X-Forwarded-For`를 오른쪽부터 읽으며 신뢰 프록시 대역을 건너뛰고, 전부 신뢰 대역이면 맨 왼쪽 값을 쓴다. 그래서 다음 두 가지가 지켜지지 않으면 IP 상한이 깨짐.
    1. Ingress가 실제 클라이언트 IP를 봐야 함. Ingress 앞에서 SNAT가 일어나면(k8s Service `externalTrafficPolicy: Cluster`, 내부 L4 LB 등) 모든 사용자가 노드 IP 몇 개로 세어져, 시간당 30회를 서비스 전체가 나눠 쓰게 되고 한 사람이 가입을 막을 수 있음. `externalTrafficPolicy: Local`로 두거나, LB와 Ingress 사이에 PROXY protocol을 켜서 원래 IP를 넘겨야 함.
    2. Ingress가 클라이언트가 보낸 `X-Forwarded-For`를 믿지 않아야 함. 받은 값을 그대로 이어 붙이면서 1번처럼 마지막 값이 내부망 IP가 되면 `임의값, 10.x` 꼴이 되어 앞의 임의값이 클라이언트 IP로 쓰이고, 값을 바꿔 가며 상한을 피할 수 있음. 클라이언트가 보낸 값을 버리고 실제 연결 IP로 덮어쓰게 설정해야 함(ingress-nginx라면 `use-forwarded-headers`, `compute-full-forwarded-for`를 켜지 않은 상태인지 확인).
    - 앞단이 이 조건을 못 지키면 `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES`를 Ingress 파드 대역만으로 좁혀도 1번은 해결되지 않음. 이때는 앞단 설정을 먼저 고쳐야 함.
  - IP 상한 키는 IPv4면 주소 그대로, IPv6면 /64 접두사로 묶음(#22 리뷰). IPv6는 보통 /64 하나를 한 사용자가 받아 주소를 바꿔 가며 상한을 우회할 수 있기 때문. IPv4-mapped IPv6(`::ffff:a.b.c.d`)는 IPv4로 보고, 압축 표기·대소문자 차이는 주소를 파싱해 없앰(IPv4 앞자리 0도 지움). IP로 해석되지 않는 값(프록시가 넘긴 `X-Forwarded-For` 값이 IP가 아닌 경우 등)은 값마다 따로 세지 않고 모두 `invalid` 키 하나로 모아 같은 상한을 함께 받게 함(#31 리뷰). 값을 바꿔 가며 상한을 피하지 못하게 하려는 것.
- 메일 시간 제한은 접속 5초, 응답 읽기 10초, 쓰기 10초로 정함(`spring.mail.properties`의 `mail.smtp.connectiontimeout`, `mail.smtp.timeout`, `mail.smtp.writetimeout`). 발송 전체가 아니라 단계마다 적용됨. 타임아웃도 `500 EMAIL_SEND_FAILED`로 처리함. 다만 로그인한 뒤 메일을 보내다가 응답을 받지 못한 경우(읽기 타임아웃, 연결 끊김)는 서버가 메일을 받아들였을 수 있어 OTP를 지우지 않음(#20 리뷰). 받은 메일의 코드로 검증할 수 있게 하려는 것. 접속·로그인 단계의 실패(연결 거부, 호스트 조회 실패, 접속 타임아웃, 로그인 거부)처럼 메일이 나가지 않은 게 확실한 경우와 서버의 거절 응답(4xx·5xx), 저장 실패는 OTP를 정리함. Resend를 쓸 때와 달리 접속 타임아웃도 구분되므로 OTP를 정리함. 서버가 메일을 접수(250)한 뒤 연결을 닫다가 난 오류는 메일이 나간 것이므로 성공(200)으로 처리함.
- 메일 제공자는 구글 SMTP(`smtp.gmail.com:587`, STARTTLS 필수, 앱 비밀번호 로그인)로 정함(Resend HTTP API에서 변경). 계정·앱 비밀번호·발신인(`MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`)이 비어 있어도 기동은 허용하고 발송 시 실패 처리함. 구글 계정에는 하루 발송 한도(개인 계정 500통)가 있고, 넘으면 발송이 `500 EMAIL_SEND_FAILED`가 됨. 인증 완료 토큰은 UUID, TTL 600초이며 기존 회원가입 계약을 사용함.
- 회원가입 시 학번 중복 처리 규칙 및 에러 코드 미정 (이메일 중복은 PR #3 리뷰에서 `409 EMAIL_ALREADY_EXISTS`로 정함)
- emailVerifiedToken 사용 후 삭제(1회용) 여부 미정
- 회원가입 name 길이: 명세에 없어 PR #3 리뷰에서 1~10자로 정함
- 회원가입 password 문자 종류: 명세에 없어 공백을 뺀 ASCII(`\x21-\x7E`)로 정함. BCrypt가 72바이트를 넘는 비밀번호를 거부하는데, 글자 수 제한만으로는 이모지 등 멀티바이트 문자를 막지 못하기 때문
- 토큰 만료 시간(access/refresh TTL), 토큰 형식(JWT 클레임) 미정. 구현은 access 1시간, refresh 14일(환경변수로 변경 가능), 클레임은 CLAUDE.md의 JWT 항목 참고
- 재발급 시 refreshToken 저장 방식과 동시 요청 처리: 명세에 없어 Redis `refresh_token:{userId}`에 사용자당 하나만 두고, 재발급은 저장값이 요청 토큰과 같을 때만 바꾸도록(compare-and-set) 정함(#10). 그래서 다른 기기에서 로그인하면 먼저 로그인한 기기는 재발급에 실패함(사용자가 정함)
- 서버 내부 오류 공통 처리: 명세에 없어 Redis·DB 장애(Spring `DataAccessException`)는 `500 INTERNAL_SERVER_ERROR` "일시적인 서버 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."로 정함(#20 리뷰). 그 밖에 처리기 없이 새어 나온 예외(컨트롤러·필터 단계 모두)도 `/error` 포워드에서 같은 `{ code, message }` 500으로 바꾼다(`ServerErrorController`). 예외 메시지와 스택은 본문에 넣지 않는다. 405·415·미매핑 404 같은 4xx는 Spring 기본 본문 그대로다. OTP 검증은 인증 토큰을 먼저 저장한 뒤 OTP를 소모하므로, 토큰 저장이 실패해도 OTP가 남아 같은 코드로 다시 검증할 수 있음. OTP가 틀렸거나 소모에 실패하면 미리 저장한 토큰을 지움
- 회원가입 password의 "특수문자" 허용 문자 집합 미정 (YAML에는 minLength/maxLength만 반영)
- 로그인 password 길이/형식 위반 시 INVALID_CREDENTIALS인지 검증 오류인지: 명세에 없어 빈 값만 `400 INVALID_INPUT`, 나머지는 `401 INVALID_CREDENTIALS`로 정함(#10). 형식 규칙이 바뀌어도 기존 계정이 로그인할 수 있게 하려는 것

### 구현하면서 정한 것 (비밀번호 재설정, OPN-70)
- 두 명세서에 API 정의가 없어 `POST /auth/password/reset`(비로그인)으로 정함. 요청은 `emailVerifiedToken`, `newPassword`. 이메일은 받지 않고 토큰에 저장된 값을 씀. 성공 응답은 `200 {"message": "비밀번호가 변경되었습니다."}`.
- 이메일 인증은 기존 OTP 발송·검증 API를 그대로 씀. 인증 토큰에 용도(가입/재설정)를 구분하지 않아 같은 토큰을 어느 쪽에나 쓸 수 있음. 토큰은 메일함 소유만 증명하고 둘 다 1회용이며, 이미 가입한 이메일은 가입에서 409로 막히므로 구분하지 않아도 넓어지는 권한이 없다고 봄.
- 새 비밀번호 규칙은 회원가입과 같음(`PASSWORD_PATTERN` 공유). 어기면 `400 INVALID_INPUT`. 이전 비밀번호와 같은 값도 막지 않음(명세에 없음).
- 토큰이 없거나 만료되면 회원가입과 같은 `403 EMAIL_NOT_VERIFIED`. 토큰의 이메일로 가입한 사용자가 없으면 새 코드 `404 USER_NOT_FOUND`("가입되지 않은 이메일입니다."). 메일함 주인에게만 보이는 응답이라 가입 여부 노출은 문제로 보지 않음(가입도 `EMAIL_ALREADY_EXISTS`로 알려 줌). 이때 토큰은 지우지 않아 회원가입에 쓸 수 있음.
- 성공하면 `refresh_token:{userId}`를 지워 기존 세션이 재발급하지 못하게 함. 커밋 전에 지우므로 Redis 장애면 비밀번호 변경도 롤백되고 `500 INTERNAL_SERVER_ERROR`. 이미 발급된 액세스 토큰은 상태를 저장하지 않으므로 만료(1시간)까지 유효함.
- 재설정이 리프레시 토큰을 지운 뒤, 그 전에 옛 비밀번호로 검증을 마친 로그인이 토큰을 저장하는 경합이 있음(PR #42 리뷰). 리프레시 토큰에 발급 근거가 된 비밀번호 해시의 HMAC(`pwd` 클레임, JWT 서명 키 사용)을 넣고, 재발급 때 DB의 지금 해시와 비교해 다르면 `401 INVALID_REFRESH_TOKEN`. 같은 컬럼에서 나온 값이라 DB 컬럼 추가가 없고, BCrypt salt 덕에 같은 비밀번호로 다시 바꿔도 값이 달라짐. `pwd`가 없는 예전 리프레시 토큰은 배포 뒤 재발급이 안 되어 한 번 다시 로그인해야 함. 이 경합에서 발급된 액세스 토큰은 다른 액세스 토큰처럼 만료(1시간)까지 유효함.
- 인증 토큰은 사용자를 찾은 뒤, 비밀번호를 바꾸기 전에 Redis `GETDEL`로 원자적으로 소비함. 같은 토큰으로 동시에 요청하면 하나만 지나가고 나머지는 `403 EMAIL_NOT_VERIFIED`. 소비한 뒤 리프레시 토큰 삭제·DB 커밋이 실패해 롤백돼도 토큰은 되살리지 않음(1회성 우선, OTP부터 다시). 회원가입처럼 커밋 뒤에 지우면 동시 요청 두 개가 모두 통과하고, 커밋 뒤 삭제 실패 시 토큰이 남아 재사용될 수 있어 바꿈(PR #42 리뷰).
- 사용자 조회는 토큰의 이메일과 `users.email`의 정확한 일치(`findByEmail`). 가입이 토큰 이메일과 요청 이메일의 일치를 요구하므로 저장된 값과 토큰 값의 형식이 같음.

### 구현하면서 정한 것 (로그아웃)
- 두 명세서에 API 정의가 없어 `POST /auth/logout`(액세스 토큰 필요, USER·ADMIN)으로 정함. 요청 본문은 없고 사용자 id는 액세스 토큰의 `sub`에서 꺼냄. 성공 응답은 `200 {"message": "로그아웃되었습니다."}`.
- Redis `refresh_token:{userId}`를 지워 재발급을 막음. 로그아웃 뒤 그 리프레시 토큰으로 재발급하면 기존과 같은 `401 INVALID_REFRESH_TOKEN`. 이미 지워졌거나 발급된 적이 없어도 `200`(멱등). 사용자당 리프레시 토큰이 하나라 다른 기기에서 로그인한 세션도 함께 재발급할 수 없게 됨.
- 한계: 액세스 토큰은 상태를 저장하지 않는 JWT라 로그아웃해도 이미 발급된 액세스 토큰은 만료(최대 1시간)까지 유효함. 블랙리스트(`jti` 저장)는 만들지 않았고, 필요하면 후속 작업으로 함.
- Redis 장애면 `500 INTERNAL_SERVER_ERROR`(다른 Redis 장애와 같음). 토큰이 없거나 유효하지 않으면 `401 INVALID_TOKEN`. API 사용 기록은 `auth` 경로라 다른 인증 API처럼 남음.

### 구현하면서 정한 것 (내 정보, OPN-66)
- 두 명세서에 API 정의가 없어 경로를 `GET /users/me`로 정함. 사용자 id는 요청으로 받지 않고 액세스 토큰의 `sub`에서 꺼냄. 권한은 USER·ADMIN·SCHEDULE_MANAGER 모두.
- 응답 필드는 `User`에 있는 값 중 비밀번호 해시를 뺀 `id`, `username`, `name`, `studentNumber`, `email`, `role`.
- 토큰은 유효하지만 사용자가 DB에 없으면(탈퇴 API가 없어 DB에서 직접 지운 경우뿐) 토큰의 주인이 없다고 보고 `401 INVALID_TOKEN`으로 응답함. 404용 에러 코드를 새로 만들지 않음.

# API 키

### 명세 없음
- 노션 API 명세서·기능 명세서 어디에도 API 키·활용신청 API가 없음. 백엔드 태스크 목록과 회의 결정으로 새로 정함

### 정한 것 (11/20 선생님 피드백, 명세 #57)
- API 키는 **프로젝트마다 하나**. 사용자는 프로젝트를 여러 개 만들 수 있다(최대 5개, 넘으면 `409 PROJECT_LIMIT_EXCEEDED`)
- 접근 단계: 공개(`PUBLIC`, 이메일 인증 없이 신청 즉시 승인, 조회는 그 키로) · 교내(`SCHOOL`, 신청 즉시 자동 승인) · 제한(`RESTRICTED`, 관리자 승인 후). 단계는 분야에 붙은 코드 상수(`ApiKeyField.level`)
  - 공개: 급식 `MEAL`(`/meals`, `/meals/{mealId}`), 시간표 `TIMETABLE`(`/timetables`, OPN-129). 12/18부터 조회도 `SecurityConfig.API_KEY_READ_PATHS`의 키 체인으로 연다(프론트 요청). 그 전에는 키 없이 열려 있어 신청 행만 남고 호출 기록에 프로젝트·키 접두사가 남지 않았다. 이제 키로 부른 호출은 프로젝트·신청자·키 접두사가 남는다
  - 시간표 분야 추가는 `api_project_fields.field` enum을 바꾸므로 `docs/schema/migrations/2026-12-01-timetable-field.sql`을 앱 배포 전에 스테이징·운영에 먼저 적용한다. `ddl-auto: validate`는 enum 값 목록을 비교하지 않아 빠뜨려도 앱은 기동하고 TIMETABLE 신청만 500이 되므로, 기동 성공으로 적용 여부를 판단하지 않는다. 롤백은 이전 앱으로 되돌리기 직전에 TIMETABLE 행을 백업 후 지운다(스크립트 주석 참고). 사용 기록의 분야 필터에서 `TIMETABLE`은 `/timetables` 템플릿이다
  - 교내: 일정 `SCHEDULE`, 동아리 `CLUB`, 자습 감독 `STUDY_SUPERVISOR` (디자인의 "중간")
  - 제한: 교직원 `TEACHER`, 학생 `STUDENT`
  - 동아리·자습 감독 단계는 11/30 성준이 Figma 디자인을 11/25 명세보다 우선하기로 해 바꿨다(OPN-158). 이전에는 동아리 제한, 자습 감독 교내였다
  - 12/1 남우현 결정으로 자습 감독은 다시 교내다(이메일 인증 후 즉시 승인).
  - 12/1 디자인 기준(Figma 175:1871)으로 #80에서 동아리를 제한으로 바꿨다가, 12/4 남우현 결정으로 다시 교내다(이메일 인증 후 즉시 승인). `docs/schema/migrations/2026-12-01-club-restricted.sql`은 적용하지 않는다. 12/1~12/4 사이 동아리 호출의 사용 기록은 `access_level`이 `RESTRICTED`로 남으므로 동아리 호출은 단계 필터가 아니라 분야=CLUB(경로 `/clubs`, `/clubs/{clubId}`)로 조회한다
- 분야 신청(`POST /projects/{id}/fields`)의 이메일 인증(OPN-158, 디자인 우선): 요청의 분야가 **모두 공개**(`MEAL`·`TIMETABLE`)면 `emailVerifiedToken` 없이 통과하고, 교내·제한 분야가 하나라도 있으면 필수다. 토큰이 필요한데 없으면 새 오류 코드를 만들지 않고 기존 `403 EMAIL_NOT_VERIFIED`를 쓴다(토큰이 틀렸을 때와 같은 코드라 클라이언트가 이미 처리한다). 공개 분야만 신청할 때 보낸 토큰은 쓰지도 지우지도 않는다. 보냈는데 공백뿐이면 `400 INVALID_INPUT`
- 같은 요청의 선택 필드 `serviceUrl`(OPN-158): 있으면 프로젝트의 서비스 URL을 바꾸고 없으면 기존 값을 둔다(지우려면 `PATCH /projects/{id}`). 형식·길이 검증은 `ProjectServiceUrl.kt`의 `@ServiceUrl`과 길이 상수를 프로젝트 생성·수정과 공유한다. 출력 가능한 ASCII만 받고 `java.net.URI`로 읽어 스킴 http·https, 호스트 필수, 사용자 정보 금지를 확인한다(#69 보안 리뷰: `https://xquare.app@다른-호스트`나 방향 전환 문자로 관리자가 보는 주소를 속이는 것을 막음). 신청이 실패하면(이미 신청한 분야 등) 같은 트랜잭션이라 URL도 바뀌지 않는다
- 공개 분야 신청도 사용 목적(`purpose`)은 필수로 둔다(OPN-158): 디자인의 공개 신청서에 "사용 내용" 칸이 있고, `api_project_fields.purpose`가 not null이며 관리자 신청 목록·내 프로젝트가 항상 목적을 보여 주기 때문이다
- 반려된 동아리 신청을 다시 신청하면 새 규칙(12/4부터 동아리는 교내)대로 바로 승인된다(OPN-158). 반려 사유·처리 기록은 지워지고 처리 시각은 재신청 시각이다
- 이미 있는 신청 행의 상태는 단계 변경으로 바꾸지 않는다(OPN-158). 승인된 자습 감독은 그대로 승인, 대기 중인 동아리는 그대로 대기이고 관리자가 처리한다. 단계는 코드 상수라 단계 변경 자체의 스키마 변경은 없다. 12/1 결정 뒤 대기 중인 자습 감독 신청도 그대로 대기라 관리자가 승인하거나 `update api_project_fields set status='APPROVED', decided_at = convert_tz(utc_timestamp(6), '+00:00', '+09:00') where field='STUDY_SUPERVISOR' and status='PENDING'`로 처리한다. 12/4 결정 뒤 대기 중인 동아리 신청도 같은 방식(`update api_project_fields set status='APPROVED', decided_at = convert_tz(utc_timestamp(6), '+00:00', '+09:00') where field='CLUB' and status='PENDING'`)으로 처리한다
- 키는 프로젝트의 **첫 분야 신청** 때 단계와 상관없이 발급하고 그 응답에 원문을 준다(11/27 태스크: "첫 분야 신청 때 키 발급, 제한 분야도 바로 발급, 승인 전 호출은 403"). 승인 전(대기·반려) 분야의 조회는 `403 API_KEY_FIELD_FORBIDDEN`
- 프로젝트는 이름만으로 만든다(11/27 태스크: "빈 프로젝트 만들기"). 분야·사용 목적·이메일 인증은 분야 신청에서 받는다
- 사용 목적은 분야마다 저장한다(`api_project_fields.purpose`). 예전에는 프로젝트당 1개(`api_projects.purpose`)였다
- 분야 신청 구분(`application_type`): 프로젝트에 신청 기록이 하나도 없을 때 들어온 요청의 분야는 `FIRST`, 그 뒤 요청의 분야는 `ADDITIONAL`. 신청할 때 정하고 반려 후 재신청해도 바꾸지 않는다(관리자 목록의 "첫 신청 / 분야 추가")
- 반려된 분야는 다시 신청할 수 있다(`REJECTED` → 처음 신청할 때와 같은 상태, 반려 사유·처리 기록 초기화, 사용 목적은 새 값)
- 기존 사용자당 키 1개 구조(`api_keys`, `api_key_applications`, `/api-keys`, `/api-key-applications`)는 새 구조로 대체하고 지웠다. 스테이징에도 데이터가 없어 이관하지 않는다
- 키 체인 조회 API(학생·교직원·동아리·자습 감독·일정 `GET`·`HEAD`)는 관리자 웹용으로 ADMIN 액세스 토큰(`Authorization: Bearer`)도 분야 승인과 상관없이 받는다(12/2). USER 토큰·잘못되거나 만료된 토큰만 보내면 키가 없는 것과 같게 `401 INVALID_API_KEY`(키 체인의 기존 응답 유지, 토큰이 유효한지 드러내지 않음). 유효한 ADMIN 토큰과 키가 함께 오면 토큰으로 인증하고 키는 보지 않으며, 사용 기록에는 관리자 user_id만 남고 프로젝트·키 접두사는 비고 단계는 경로대로다. 만료된 ADMIN 토큰도 이 경로에서는 `INVALID_TOKEN`이 아니라 `401 INVALID_API_KEY`이므로, 프론트는 이 경로에서 Bearer 토큰을 보냈는데 `401 INVALID_API_KEY`가 오면 토큰 만료로 보고 재발급(`POST /auth/reissue`)한다

### 구현하면서 정한 것
- 테이블: `api_projects`(프로젝트 = 키 1개, `key_hash`는 첫 분야 신청 전 null), `api_project_fields`(프로젝트의 분야별 사용 목적·구분·신청·승인 상태). 스키마는 `docs/schema/api_projects.sql`, 기존 DB 변경은 `docs/schema/migrations/2026-11-28-project-structure.sql`
- 프로젝트 이름·사용 목적·반려 사유의 문자 규칙: 길이는 글자(코드 포인트) 수로 센다(이모지 하나가 1자, DB는 utf8mb4 `varchar`라 같은 기준). 제어 문자(U+0000~U+001F, U+007F~U+009F)와 방향 전환 문자(U+202A~U+202E, U+2066~U+2069, U+200E, U+200F, U+061C)는 `400 INVALID_INPUT`. 줄·문단 구분자(U+2028, U+2029)는 세 값 모두 거절한다. 보이는 글자가 없는 값도 `400`이다(`@NotBlankText`): 유니코드 공백(NBSP U+00A0 등, Kotlin `trim()`과 같은 기준), 서식 문자(`Character.getType == FORMAT`: 폭 없는 문자·방향 표시·소프트 하이픈·태그 문자 등), 한글 채움(U+115F, U+1160, U+3164, U+FFA0), 점자 빈칸(U+2800)만 있는 값. 다른 글자가 하나라도 있으면 통과한다(사용 목적·반려 사유의 ZWJ 이모지 결합 등). 이름은 줄바꿈·탭과 폭 없는 문자(U+200B~U+200D, U+2060, U+FEFF)도 거절한다(ZWJ 이모지 결합 문자는 이름에서 못 쓴다). 사용 목적과 반려 사유는 여러 줄로 쓸 수 있어 줄바꿈(LF·CR)만 허용하고, 폭 없는 문자(이모지 결합 ZWJ 등)는 허용한다. 구현은 `@SafeText`·`@CodePointLength`·`@NotBlankText`, 문서의 길이 제한은 `@Schema(maxLength)`.
- 쓰기 응답의 시각(`createdAt`·`issuedAt`·`expiresAt`·`decidedAt`)은 칼럼 정밀도(`datetime(6)`)에 맞춰 마이크로초로 잘라 저장하고 응답한다. 뒤에 조회한 값과 문자열까지 같다.
- 수정·등록 API가 읽은 행을 동시에 지우면 행을 잠그고 읽는 쪽이 삭제 커밋을 기다렸다가 `404`로 응답한다(학생·교직원·일정 수정, 자습 감독 등록·수정의 배정 교직원). 예전에는 0행 UPDATE나 외래 키 위반으로 `500`이었다.
- `POST /projects`: 이름 1~30자(같은 사용자 안에서 unique)와 선택 입력인 서비스 URL(`serviceUrl`, http/https, 255자, 공백 불가)만 받는다. 이메일 인증 없음. 응답 `201`은 프로젝트 상세(`fields: []`, `keyIssued: false`). 토큰의 사용자가 지워졌으면 `401 INVALID_TOKEN`
- `POST /projects/{projectId}/fields`: 분야 신청. `{ fields: [{ field, purpose }], emailVerifiedToken }`, 사용 목적 1~200자(앞뒤 공백 제거). 같은 분야를 두 번 넣으면 `400 INVALID_INPUT`. 응답 `201 { projectId, apiKey, fields[{field, level, status, purpose}] }`. 대기·승인된 분야를 다시 넣으면 `409 FIELD_ALREADY_APPLIED`이고 함께 보낸 다른 분야도 신청되지 않는다(트랜잭션 롤백). 응답은 프로젝트의 모든 분야(처음 신청한 순서). 없거나 남의 프로젝트면 `404 PROJECT_NOT_FOUND`(남의 프로젝트 존재 여부를 드러내지 않음)
- `PATCH /projects/{projectId}`: 이름·서비스 URL 수정(11/27 태스크). 등록과 같은 DTO로 모든 값을 받아 통째로 바꾼다(`serviceUrl`을 빼면 지움). 이름을 그대로 두면 막지 않고, 내 다른 프로젝트와 겹치면 `409 PROJECT_NAME_DUPLICATED`. 프로젝트 행을 잠근다. 응답은 프로젝트 상세
- `DELETE /projects/{projectId}/fields/{field}`: 승인 대기(`PENDING`) 신청 취소(11/27 태스크). 신청 행을 지워 바로 다시 신청할 수 있다. 승인·반려된 신청은 `409 APPLICATION_NOT_PENDING`, 신청하지 않은 분야는 `404 APPLICATION_NOT_FOUND`, 응답 `200 {"message":"취소되었습니다."}`. 프로젝트 행을 잠가 관리자 승인과 한 줄로 세운다(`DecideApiApplicationConcurrencyScenarios`)
- `GET /projects`: 내 프로젝트를 만든 순서대로 `{ projectId, name, serviceUrl, keyIssued, keyPrefix, issuedAt, expiresAt, fields[{field, level, status, rejectReason}] }`. 키 원문·해시는 내려주지 않는다. `fields[]`에는 `purpose`와 `appliedAt`(신청 시각, +09:00. 반려 후 다시 신청하면 다시 신청한 시각)도 있다. `GET /projects/{projectId}`는 여기에 `createdAt`을 더한다
  - `keyPrefix`(12/18 프론트 요청): 지금 키 원문의 앞 11글자(`xq_` + 8글자, 사용 기록 `keyPrefix`와 같은 형식). 어떤 키인지 알아보는 용도다. 발급·재발급 때 `api_projects.key_prefix`에 저장하고 갱신(renew)은 키 값이 그대로라 바꾸지 않는다. 발급 전이거나 이 열이 생기기 전에 발급한 키는 null이다(원문을 저장하지 않아 해시에서 되살릴 수 없음, 재발급하면 채워짐). 사용 기록으로 채우는 백필은 하지 않는다. 같은 DTO를 쓰는 등록·수정 응답에도 나간다. 무작위 부분은 32바이트(256비트, base64url 43글자)이고 앞자리로 드러나는 것은 그중 8글자(48비트)라 남은 208비트는 추측할 수 없다. 사용 기록에도 이미 같은 값이 남는다. 기존 DB는 `docs/schema/migrations/2026-12-18-api-project-key-prefix.sql`을 배포 전에 적용해야 한다(`ddl-auto: validate`라 빠뜨리면 기동 실패)
- `POST /projects/{projectId}/api-key/reissue`: 이메일 인증 후 새 키 원문을 준다(`{ apiKey, issuedAt, expiresAt }`). 이전 키는 바로 `401 INVALID_API_KEY`. 아직 발급 전(분야 신청 전)이면 `409 API_KEY_NOT_ISSUED`
- `DELETE /projects/{projectId}`: 프로젝트·분야·키를 모두 지운다(하드 삭제). 이메일 인증은 요구하지 않는다(예전 키 삭제와 같음). 성공하면 `200 {"message":"삭제되었습니다."}`. 같은 프로젝트를 동시에 지우면 하나만 200이고 나머지는 404
- 남의 프로젝트(목록 제외 모든 프로젝트 API)는 `404 PROJECT_NOT_FOUND`
- 관리자(OPN-71 대체): `GET /admin/api-applications?status=&field=&level=&type=&keyword=&page=&size=`(PageResponse, 신청 시각 역순·같으면 id 역순, page 0~21474836·size 1~100), `GET /admin/api-applications/{applicationId}`, `POST .../approve`, `POST .../reject`(`{ "reason" }` 1~200자, 공백만이면 400). `applicationId`는 `api_project_fields.id`. ADMIN 액세스 토큰으로 열고 USER는 `403 FORBIDDEN`. 옛 `/api-key-applications`는 1단계에서 테이블과 함께 지웠다
  - 목록 항목에 `purpose`(상세와 같은 사용 목적)와 `rejectReason`(반려 사유, `status`가 `REJECTED`가 아니면 null)도 넣는다(12/18 프론트 요청). 처리일시는 기존 `decidedAt`이다
  - 목록 항목에 신청자 이름(`applicantName`, 사용자 행이 없으면 null)과 구분(`applicationType`)을 준다(11/27 태스크). 분야·단계 필터는 분야 목록 하나로 합쳐서 `in`으로 거르고, 서로 맞지 않으면 쿼리 없이 빈 페이지. `keyword`는 프로젝트 이름 또는 신청자 이름 부분 일치(`escapeLike`, 앞뒤 공백 제거, 빈 값이나 공백뿐이면 거르지 않음, 최대 30자). 신청자는 FK가 없어 `left join`이다
  - 상세: 신청 내용(구분 `applicationType`·사용 목적 `purpose`)·처리 기록(`decidedAt`, `decidedBy`, `rejectReason`) + 프로젝트(이름·키 발급 여부·분야 전체) + 신청자(`applicant`, 사용자 행이 없으면 null). 승인·반려 응답도 처리 뒤의 상세를 준다
  - `PENDING`이 아닌 신청을 승인·반려하면 `409 APPLICATION_ALREADY_DECIDED`, 없는 신청은 `404 APPLICATION_NOT_FOUND`
  - 처리 되돌리기 `POST /admin/api-applications/{applicationId}/revert`(12/18 프론트 요청): 관리자가 처리한(승인·반려, `decidedBy` 있음) 신청을 `PENDING`으로 되돌리고 `decidedAt`·`decidedBy`·`rejectReason`을 지운 뒤 상세를 준다. 신청 시각·목적·구분은 그대로다. 대기 중이면 `409 APPLICATION_NOT_DECIDED`, 자동 승인(공개·교내 분야, `decidedBy` null)이면 `409 APPLICATION_NOT_REVERTIBLE`. 승인·반려를 바로 뒤집는 API 대신 "대기로 되돌리기"를 둔 것은 Hermes 결정이다(두 번 눌러야 하지만 승인·반려 규칙과 `APPLICATION_ALREADY_DECIDED`를 그대로 쓴다). 잠금은 승인·반려와 같은 순서(프로젝트 id는 트랜잭션 밖에서 읽고 프로젝트 행을 먼저 잠금)다. 키 필터가 요청마다 승인된 분야를 읽으므로 승인을 되돌리면 다음 요청부터 그 분야는 `403 API_KEY_FIELD_FORBIDDEN`이고 키는 그대로다.
    - 처리 기록이 남는 곳(Argus 리뷰 반영): DB에서는 이전 처리 기록(`decided_by`·`decided_at`·`reject_reason`)이 지워지고 처리 이력 테이블은 없다(DDL 없이 가기로 한 팀 결정). 대신 되돌리기가 커밋된 뒤 서버 앱 로그에 INFO 한 줄을 남긴다: `API_APPLICATION_REVERTED applicationId=.. projectId=.. field=.. previousStatus=.. previousDecidedBy=.. previousDecidedAt=..(+09:00) revertedBy=..`(로거 `RevertApiApplicationUseCase`). 반려 사유·사용 목적 같은 자유 문자열은 넣지 않는다. 실패한 되돌리기(409·404·400)와 롤백된 되돌리기는 남기지 않는다. 롤백이면 DB에 처리 기록이 그대로라 잃는 것이 없고, 커밋 전에 남기면 일어나지 않은 되돌리기가 기록되기 때문이다. 커밋과 로그 호출 사이에 프로세스가 죽으면 그 한 줄은 빠질 수 있다.
    - 이 로그가 얼마나 남는지: 앱 로그는 표준 출력(Spring Boot 기본, INFO 이상)으로 나가고, `compose.yml`이 `app`의 로그 드라이버를 `journald`(태그 `xquare-openapi-backend-app`)로 정해 호스트 저널에 쌓인다. 그래서 배포로 앱 컨테이너를 다시 만들어도 이 줄이 남는다(예전 기본 `json-file`에서는 다음 배포 때 지워졌다). 보존 기간은 호스트 `journald.conf`(기본은 기간 제한 없이 디스크의 10%, 최대 4G까지)를 따르고, `/var/log/journal`이 없으면 재부팅 때 지워진다. 찾는 법은 `journalctl -t xquare-openapi-backend-app | grep API_APPLICATION_REVERTED`(저널 읽기 권한이 없으면 `sudo`. 권한이 없으면 권한 안내와 `-- No entries --`만 나와 기록이 없는 것처럼 보인다). 저널은 root와 `systemd-journal`·`adm`·`wheel` 그룹이 읽을 수 있고 앱 로그에는 이메일 등이 섞일 수 있다. Ubuntu 기본 설정(`ForwardToSyslog=yes`, rsyslog)이면 같은 줄이 `/var/log/syslog`(`syslog:adm`, 매주 돌려 4개 보관)에도 사본으로 남아 `journald.conf` 보존 설정과 journald 속도 제한을 받지 않는다(두 서버 설정은 확인하지 않음). journald 속도 제한(`docker.service` 단위)을 넘기면 그 구간의 줄이 저널에서 버려지므로, 아무나 받을 수 있는 키로 부르는 API(지금은 공개 분야 키로 부르는 `GET /timetables`의 나이스 실패 로그 등. 공개 분야는 신청 즉시 승인된다)로 한도를 넘겨 되돌리기 줄을 버리게 할 수 있다. 이 한계의 대책(속도 제한 조정, 공개 API 실패 로그 줄이기, 처리 이력 테이블)은 아직 하지 않았다. 자세한 내용은 `docs/deploy.md` "앱 로그 보존". 승인 기록을 정해진 기간 동안 DB에 남겨야 하면 처리 이력 테이블(DDL)을 따로 정한다.
    - 사용 기록(`api_usage_logs`)에는 되돌리기·승인 호출이 관리자 호출로 남지만 `route`가 경로 템플릿(`/admin/api-applications/{applicationId}/revert`)이고 JWT 호출이라 `projectId`도 비어, 어느 신청이었는지는 알 수 없다. 사용 기록은 큐가 차면 버리는 기록이기도 하다(`docs/api-usage-logs.md`). 누가 무엇을 되돌렸는지는 위 앱 로그로 본다.
    - 12/1~12/4에 제한 단계였던 동아리처럼 지금은 자동 승인되는 분야라도 관리자가 처리한 행이면 되돌릴 수 있고, 되돌린 뒤에는 관리자 승인을 기다린다
  - 키는 첫 분야 신청 때 발급되므로 승인은 상태만 바꾼다. 그 규칙 전에 만든 키 없는 프로젝트만 승인 때 키를 발급하고 해시만 저장한다(원문은 재발급 API로 받음)
  - 동시성: 승인·반려도 프로젝트 행을 잠근다. 잠글 프로젝트 id는 트랜잭션 밖에서 먼저 읽는다. 트랜잭션 안에서 잠금 전에 일반 조회를 하면 REPEATABLE READ 스냅샷이 잠금 전에 생겨, 두 관리자가 같은 신청을 동시에 처리할 때 늦은 쪽이 이미 처리된 상태를 못 보기 때문이다(`DecideApiApplicationMySqlConcurrencyTest`)
  - API 사용 기록: `/admin/api-applications/**`는 업무 호출로 기록한다(예전 `/api-key-applications`도 기록 대상이었음). 관리자 사용 기록 조회(`/admin/api-usage-logs`)는 여전히 기록하지 않는다. `ApiUsageLogCapture`는 첫 세그먼트가 `admin`이면 두 번째 세그먼트로 판단한다
- 동시성
  - 프로젝트 만들기는 사용자 행을 `SELECT ... FOR UPDATE`로 잠가 개수 상한·이름 중복 검사를 한 줄로 세운다. 이름이 unique 제약(`uk_api_projects_user_id_name`)에 걸려도 `409 PROJECT_NAME_DUPLICATED`
  - 분야 신청·승인·재발급·삭제는 프로젝트 행을 잠근다(`findByIdForUpdate`). 같은 분야가 unique 제약(`uk_api_project_fields_project_id_field`)에 걸려도 `409 FIELD_ALREADY_APPLIED`
  - 잠금 조회를 트랜잭션의 첫 조회로 둔다. MySQL REPEATABLE READ는 첫 일반 조회 때 스냅샷을 만들므로, 잠금을 얻은 뒤의 일반 조회가 앞 요청이 커밋한 행을 본다(예전 구조는 잠금 전에 일반 조회를 해서 중복이 unique 제약까지 갔다). `ProjectApplyMySqlConcurrencyTest`가 MySQL 8.4에서 확인한다
- 시각은 `Clock` 빈(Asia/Seoul)으로 정한다. 칼럼은 오프셋 없는 한국 시간 `datetime(6)`, 응답에는 `+09:00` 오프셋을 붙인 RFC 3339 형식
- 이메일 인증은 예전과 같다: `emailVerifiedToken`의 이메일이 로그인한 사용자 이메일과 같아야 하고(앞뒤 공백 제거·소문자화 후 비교), 아니면 `403 EMAIL_NOT_VERIFIED`. 커밋된 뒤에 토큰을 지운다
- 키 형식: `xq_` + 무작위 32바이트 URL-safe base64(46자). DB에는 SHA-256 해시만
- 조회 API 키 인증: `X-API-Key` 헤더의 키로 프로젝트를 찾고, 그 프로젝트에서 **승인(`APPROVED`)된 분야만** 권한을 준다. 대기·반려 분야 경로는 `403 API_KEY_FIELD_FORBIDDEN`, 키가 없거나 틀리면 `401 INVALID_API_KEY`. 키로는 등록·수정·삭제나 프로젝트 API를 쓸 수 없다(`401 INVALID_TOKEN`)
- 키 인증 대상 GET(같은 경로의 HEAD 포함)은 `SecurityConfig.API_KEY_READ_PATHS`에 경로→분야로 적는다
  - `/students`, `/students/*` → `STUDENT` / `/teachers`, `/teachers/*` → `TEACHER`
  - `/clubs`, `/clubs/*` → `CLUB` / `/study-supervisors`, `/study-supervisors/day` → `STUDY_SUPERVISOR` (#51)
  - `/schedules/**` → `SCHEDULE`. 일정 목록 등 조회 API가 더 생겨도 같은 분야로 열리게 하위 경로를 모두 잡는다. 등록·수정·삭제(POST·PATCH·DELETE)는 키 체인 대상이 아니라 그대로 ADMIN JWT
  - 동아리·자습 감독·일정 조회는 예전에 JWT(USER)로 열려 있었는데 키 체인으로 옮겼다. 이제 액세스 토큰만으로는 `401 INVALID_API_KEY`
  - `GET /study-supervisors/{id}`는 매핑이 없어 키 체인에 넣지 않았다(JWT 체인에서 405)
- 공개 단계: 급식(`/meals`, `/meals/*` → `MEAL`)과 시간표(`/timetables` → `TIMETABLE`)도 12/18부터 키 체인에 넣었다(프론트 요청: "공개 단계도 신청·키 있어야 쓰게"). 키가 없으면 `401 INVALID_API_KEY`, 분야가 승인되지 않았으면 `403 API_KEY_FIELD_FORBIDDEN`, ADMIN 토큰은 통과. 그 전에는 `permitAll`이었고, 시간표는 그보다 앞서 JWT(USER)였다. 키 체인 매처는 GET·HEAD만이라 급식 등록·수정·삭제는 그대로 JWT 체인의 ADMIN 규칙이다. 동아리 로고(`/clubs/*/logo`)만 `permitAll`로 남는다
- 60일 만료: 키를 발급(첫 분야 신청)·재발급하면 `expires_at = 그 시각 + 60일`. `POST /projects/{projectId}/api-key/renew`(이메일 인증)는 키 값과 `issued_at`은 그대로 두고 `expires_at = 지금 + 60일`로 늦춘다. 이미 만료된 키도 갱신하면 다시 쓴다. 응답 `{ issuedAt, expiresAt }`(원문 없음). 키가 아직 없으면 `409 API_KEY_NOT_ISSUED`
  - 만료 계산은 `Clock` 빈(서울)으로 한다. 테스트는 시각을 바꿀 수 있는 가짜 Clock(`MutableClockConfig`)으로 경계(만료 시각 직전·정각)를 확인한다
  - 만료 전 알림 메일은 이번 범위 밖(명세 6절 5번)
- 만료: `api_projects.expires_at`이 지금 시각(Clock 빈, 서울) 이하이면 만료로 보고 `401 API_KEY_EXPIRED`. 필터가 요청 속성에 만료 표시만 남기고 인증하지 않으면, 키 체인의 entry point가 그 표시를 보고 `INVALID_API_KEY` 대신 `API_KEY_EXPIRED`로 응답한다. `expires_at`이 null이면 만료되지 않는다

# 학생·교직원

### 명세 충돌
- 항목: 학생 등록/수정 입력 필드 `동아리` / 기능 명세서: UI 입력창에 동아리 포함 / API 명세서: 동아리는 이 API에서 다루지 않음(동아리 등록·수정의 `member`로만 변경) / 채택: API 명세서 (요청 body에 club 없음)
- 항목: 교직원 등록/수정 입력 필드 `담당 동아리` / 기능 명세서: 입력창에 포함, 누락 시 `담당 동아리을 선택해 주세요.` / API 명세서: 이 API에서 다루지 않음(동아리 등록·수정의 `teacher`로만 변경) / 채택: API 명세서
- 항목: 교직원 `담당 학급` 누락 예외 / 기능 명세서: 누락 시 `담당 학급을 입력해 주세요.` / API 명세서: `grade`, `classNum`은 담임이 아니면 null 허용 / 채택: API 명세서 (grade, classNum nullable, 등록 required에서 제외)
- 항목: 학생 조회 결과 없음 / 기능 명세서: `해당 학생은 없습니다.` 반환 / API 명세서: 404 `STUDENT_NOT_FOUND` (존재하지 않는 학생 id) / 채택: API 명세서
- 항목: 인증 누락 / 기능 명세서: `로그인이 필요한 서비스입니다.` / API 명세서: 401 `INVALID_TOKEN` / 채택: API 명세서
- 항목: 교직원 삭제 대상 없음 / 기능 명세서: `이미 삭제되었거나 존재하지 않는 정보니다.` / API 명세서: 404 `TEACHER_NOT_FOUND` / 채택: API 명세서
- 항목: 학생 삭제 대상 없음 / 기능 명세서: 이미 삭제된 학생 / API 명세서: 404 `STUDENT_NOT_FOUND` / 채택: API 명세서
- 항목: 항목 누락 예외(학생 등록/수정, 교직원 등록/수정) / 기능 명세서: 각 항목 누락을 예외로 명시 / API 명세서: 누락에 대한 에러 코드 없음 / 채택: 학생·교직원 등록 request의 필수 필드를 `required`로 표시(교직원은 grade/classNum 제외), 에러 응답은 추가하지 않음
- 항목: 필드 구성 / 기능 명세서: 학생 조회 응답 "학년/반/번호" 등 설명 / API 명세서: studentNumber + 파생값 grade/classNum/number / 채택: API 명세서

### 빈 곳
- 필드 누락·형식 오류(이름 공백, 잘못된 birthDate 형식, `@dsm.hs.kr` 아닌 이메일, 잘못된 enum 값, 범위 밖 grade/classNum 등)의 에러 코드와 HTTP status가 없음 (INVALID_STUDENT_NUMBER 외 400 코드 없음)
- 학생 수정/교직원 수정 PATCH의 부분 수정 여부 불명: 모든 필드 선택으로 표기했고, 미전송 필드 처리와 교직원 grade/classNum에 null 전송 시 "해제"인지 "미변경"인지 정의 없음
- 기능 명세서의 `수정된 내력이 없습니다.`(변경 없음) 처리 방식과 에러 코드 없음
- 교직원 등록/수정에서 name, office, 학생 name의 길이 제한·공백 규칙 없음
- 교직원 grade/classNum 허용 범위(1~3, 1~4)는 예시일 뿐 제약 여부 불명, 한쪽만 null인 경우 허용 여부 불명
- 학생 name, 교직원 name 조회 필터: 학생은 부분 일치로 명시, 교직원 name은 일치 방식 미명시 (grade/classNum/subject는 정확 일치로 추정). 교직원 name은 OPN-172에서 부분 일치로 정함(아래 교직원 항목)
- 목록 조회의 정렬 기준, page/size 범위 위반(size>100, page<0) 시 동작과 에러 코드 없음
- 목록 조회 필터를 여러 개 줬을 때 AND 결합인지 명시 없음 (AND 추정)
- 학생·교직원 삭제 시 소속 동아리 member/teacher 연관 처리, 소프트/하드 삭제 여부 없음
- 학생 등록 시 같은 이메일 중복 처리, 이메일·생일 유니크 여부 없음
- 학번-학년/반/번호 파생 규칙은 서술되어 있으나 번호(마지막 2자리) 범위(00 허용 여부) 불명
- 등록/삭제/수정 응답의 `message`는 고정 한국어 문자열(생성되었습니다./수정되었습니다./삭제되었습니다.)이며 별도 응답 DTO 규약 없음
- 학생 조회/전체조회의 403 여부: USER 권한이라 FORBIDDEN 미정의. 교직원 등록의 ADMIN 외 사용자 응답은 403으로 문서화
- 학생 등록 시 `Location` 외 생성된 id를 body로 돌려주는지 여부 (body는 message만)
- 교직원 조회 응답의 `club`, 학생 응답의 `club` 형식은 CLUB 타입(id, name, logo)으로만 기술되며 nullable 표기는 설명에서만 확인됨
- 인증 방식(Bearer JWT)과 role 판별 방식은 페이지에 없음 (공유 securityScheme 가정)

### 구현하면서 정한 것 (학생)
- 수정(PATCH)은 등록과 같은 모든 필드를 받아 통째로 바꾼다. 부분 수정은 하지 않는다. 명세 예시 body도 모든 필드를 담고 있다.
- 입력 검증 실패(필수 값 누락, 이름 공백·10자 초과, `@dsm.hs.kr`이 아닌 이메일, 날짜 형식 오류)는 `400 INVALID_INPUT`. 학번 범위만 `INVALID_STUDENT_NUMBER`.
- 학번은 명세대로 1000~3999 범위만 본다. 반이 0이거나 번호가 00인 학번(예: 2000)도 받는다.
- 목록은 학번 순. 조건은 AND로 묶는다. `page`가 0~21474836 밖이거나 `size`가 1~100 밖이면 `400 INVALID_INPUT`. `page` 상한은 offset(page × size)이 int를 넘지 않게 하려는 것이다.
- 검색 `grade`는 1~3, `classNum`은 0~9만 받고 벗어나면 `400 INVALID_INPUT`. 학번 1000~3999에서 나올 수 있는 값이다. 막지 않으면 큰 값에서 쿼리의 `grade * 1000`이 넘쳐 500이 났다.
- 이름 부분 일치 검색에서 `%`, `_`는 와일드카드가 아닌 글자 그대로 찾는다.
- 검색 `studentNumber`는 학번 앞자리(숫자 1~4자리)다. `2`는 2000~2999, `21`은 2100~2199, `2103`은 2103 하나로 찾는다. 숫자가 아니거나 5자리 이상이면 `400 INVALID_INPUT`. 프론트가 학년·반으로 나눠 검색하던 것을 학번 하나로 받으려고 더했다(12/17 요청).
- 이메일 중복은 막지 않는다. 명세에 에러 코드가 없다.
- 삭제는 실제로 지운다(하드 삭제). 같은 학생을 동시에 지우면 하나만 200이고 나머지는 `404 STUDENT_NOT_FOUND`.
- 동아리 팀장·구성원인 학생의 삭제가 그 동아리 수정과 겹치면 `409 CONCURRENT_UPDATE`가 날 수 있다(#25, 명세의 삭제 에러 표에 없음). 아래 동아리 항목 참고.
- 응답의 `club`은 소속 동아리(id, name, logo), 없으면 null(#25). 학생 수정으로는 바뀌지 않는다.
- 동아리 구성원인 학생을 지우면 구성원에서 빠지고, 팀장이면 그 동아리의 `manager`가 null이 된다(#25, 아래 동아리 항목).

### 구현하면서 정한 것 (교직원)
- 수정(PATCH)은 학생과 같이 모든 필드를 받아 통째로 바꾼다. 그래서 `grade`, `classNum`을 null로 보내면 담임에서 빠진다.
- `grade`와 `classNum`은 함께 보내거나 함께 비워야 한다. 범위는 학번 규칙에 맞춰 학년 1~3, 반 1~9. 어기면 `400 INVALID_INPUT`.
- 이름은 1~10자, 교무실은 1~30자. 어기면 `400 INVALID_INPUT`.
- 검색에서 이름과 교무실은 부분 일치. 이름은 처음에 명세대로 정확히 일치였는데, 명단 화면에서 일부만 쳐서 찾을 수 있게 OPN-172에서 학생 검색과 같은 부분 일치(`escapeLike`, `escape '!'`)로 바꿨다. 이름·교무실의 `%`, `_`, `!`는 글자 그대로 찾는다. 빈 값(`name=`)은 학생 검색처럼 거르지 않는다. 목록은 등록 순(id).
- 동아리 검색의 `teacher`(담당 선생님 이름)는 정확히 일치 그대로다. OPN-172 범위가 교직원 검색만이라 바꾸지 않았다.
- 같은 교직원을 동시에 지우면 하나만 200이고 나머지는 `404 TEACHER_NOT_FOUND`.
- 동아리 담당 교직원의 삭제가 그 동아리 수정과 겹치면 `409 CONCURRENT_UPDATE`가 날 수 있다(#25, 명세의 삭제 에러 표에 없음). 아래 동아리 항목 참고.
- 같은 학급의 담임이 여러 명이어도 막지 않는다. 명세에 에러 코드가 없다.
- 응답의 `club`은 담당 동아리(id, name, logo), 없으면 null(#25). 담당 교직원을 지우면 그 동아리의 `teacher`가 null이 된다.
- 자습 감독을 맡은 교직원을 지우면 그 배정만 지워지고 자습 감독 정보는 남는다. 그 층은 `teacher`가 null로 나온다(#27).

# 일정·자습 감독

### 명세 충돌
- 일정 등록/수정 입력 대상: 기능 명세서는 "컴시간 시간표 + 나이스 학사 일정 + 자습 감독"을 월/연도 단위로 입력받는다고 서술 / API 명세서는 학사 일정 1건(date, title, content)만 등록·수정 / 채택: API 명세서
- 일정 조회: 기능 명세서는 "학교 통합 일정 조회"(시간표+학사 일정+자습 감독, 월/연도 입력) / 최초 API 명세서는 단건 `GET /schedules/{scheduleId}`뿐이었음. OPN-68에서 학사 일정 목록만 추가하며 통합 조회는 만들지 않음.
- 자습 감독 분류: 기능 명세서는 페이지 구분 `교직원` / API 명세서는 구분 `자습 감독`, 경로 `/study-supervisors` / 채택: tag `자습 감독`
- 자습 감독 조회: 기능 명세서는 단일 "정보 조회"(날짜, 층, 담당 선생님 배열) / API 명세서는 기간 조회 `GET /study-supervisors`와 일별 조회 `GET /study-supervisors/day` 두 개 / 채택: API 명세서
- 에러 표시: 기능 명세서는 메시지 문구(`로그인이 필요한 서비스입니다.`, `이미 삭제되었거나 존재하지 않는 정보입니다.`, `수정된 내력이 없습니다.`) / API 명세서는 에러 코드 / 채택: 코드 기준, 메시지는 API 페이지의 한국어 설명 사용
- 기능 명세서에서 추가 반영한 내용: 일정 삭제의 NEIS 일정 삭제 불가 사유(다음 동기화 때 재생성). 그 외 기능 명세서는 API 명세서보다 정보가 적음

### 빈 곳
- 통합 일정 조회(시간표+학사 일정+자습 감독)는 별도 범위다.
- 일정 `content` 최대 길이, `date` 범위 제약 없음. 입력 검증 실패(제목 길이 초과, 날짜 형식 오류, 필수값 누락)용 400 에러 코드 없음
- 일정 PATCH가 부분 수정인지 전체 교체인지 불명확(예시 body는 전 필드 포함). date/title 필수, content 선택으로 가정함. content에 null/빈 문자열 전달 시 동작 불명확
- 일정 등록 응답 본문에 id 없음(Location 헤더로만 제공)
- NEIS 동기화 주기/방식, NEIS 일정과 동일 날짜·제목 중복 등록 규칙 없음
- 자습 감독 `floor` 허용 값(2,3,4는 예시), 중복 층, 빈 리스트, 일부 층만 지정 가능 여부 불명확
- 등록 응답 Location `/study-supervisors/{id}`가 가리키는 단건 조회 엔드포인트가 API 명세서에 없음
- 자습 감독 id의 의미(날짜당 1건 레코드로 보이나 명시 없음). 수정 시 date를 이미 정보가 있는 다른 날짜로 바꾸는 경우의 에러 코드 없음(SUPERVISION_ALREADY_EXISTS는 등록에만 기재)
- 기능 명세서의 `수정된 내력이 없습니다.`에 대응하는 에러 코드 없음
- 기간 조회 `startDate`/`finishDate` 필수 여부와 최대 기간 제한 미기재(필수로 가정). 날짜 형식 오류 시 에러 코드 없음
- 삭제가 소프트/하드 삭제인지, 자습 감독 삭제 시 층별 배정 처리 방식 불명확
- 성공 응답 `{message}` 스키마는 이 조각 안에서 ScheduleMessageResponse / StudySupervisorMessageResponse로 자체 정의함

### 구현하면서 정한 것 (일정, OPN-68)
- #43은 등록·단건 조회·수정·삭제를 구현했다. OPN-68의 후속 작업에서 `GET /schedules?startDate=2026-09-01&finishDate=2026-09-30`을 추가했다. 통합 일정 조회(시간표·자습 감독 포함)는 여전히 범위 밖이다.
- 프런트 PR [#84](https://github.com/team-xquare/xquare-openapi-frontend/pull/84)가 월별 조회에 보내는 두 날짜를 필수로 받는다. 응답은 프런트가 지원하는 두 형식 중 단건 응답과 같은 행(`id`, `date`, `title`, `content`, `source`)의 JSON 배열로 정했다. `content`가 없으면 null이고 결과가 없으면 `[]`다. 프런트의 학교 일정 필터와 달리 서버는 `NEIS`와 `SCHOOL`을 모두 반환한다.
- 날짜는 `yyyy-MM-dd`(1000-01-01~9999-12-31), 양 끝 포함 최대 92일이다. 누락·형식·날짜 범위 오류는 `400 INVALID_INPUT`, 역순·92일 초과는 `400 INVALID_DATE_RANGE`다. 날짜→id 오름차순으로 정렬한다. 501건까지만 읽고 500건을 넘으면 `400 SCHEDULE_LIST_LIMIT_EXCEEDED`를 반환한다. 프런트가 일부만 표시하지 않도록 무응답 잘림이나 페이지를 도입하지 않았다. 하루에 500건을 넘으면 현 계약으로 해당 날짜를 조회할 수 없으며, 그런 경우의 페이지 계약은 별도 결정이 필요하다.
- 목록과 단건은 같은 로그인 JWT(USER/ADMIN)를 사용한다. 익명 공개와 `SCHEDULE` 분야 API 키 전환은 별도 승인 사항으로 남긴다. 등록·수정·삭제 권한은 변경하지 않았다.
- 제목은 1~50자이고 공백만 있으면 안 된다. content는 생략·null 가능하고 1000자까지(명세에 없어 정함). 어기면 `400 INVALID_INPUT`. 날짜 범위는 제한하지 않는다.
- 수정(PATCH)은 학생·교직원·급식처럼 모든 필드를 받아 통째로 바꾼다. content를 생략하거나 null로 보내면 지운다. 빈 문자열은 빈 문자열로 저장한다.
- 같은 날짜·제목의 학교 일정을 여러 개 등록하거나, 나이스 일정과 같은 날짜·제목으로 등록해도 막지 않는다(명세에 에러 코드가 없다).
- 나이스 일정과 학교 일정은 한 테이블(`schedules`)에서 `source` 컬럼(`NEIS`/`SCHOOL`)으로 구분한다. 관리자가 등록한 일정은 항상 `SCHOOL`, 동기화가 만든 일정은 항상 `NEIS`이고 바뀌지 않는다.
  - 나이스 일정의 수정·삭제는 `409 NEIS_SCHEDULE_NOT_EDITABLE`. 삭제는 `SCHOOL` 조건을 건 한 번의 delete로 지우고, 지운 행이 없을 때만 남은 행이 있는지 보고 409와 404를 가른다.
  - 동기화는 `NEIS` 행만 읽고 바꾸고 지운다. 그래서 관리자 일정과 동기화가 같은 행을 두고 겹칠 일이 없어 잠그지 않는다.
- 나이스 연동: 학사일정(`SchoolSchedule`)을 매일 04:10(서울 시간, `NEIS_SCHEDULE_SYNC_CRON`)에 이번 달·다음 달 월 단위로 가져온다. 학교 코드·인증키·RestClient는 급식 동기화와 같은 설정(`neis.*`)을 쓴다.
  - 나이스는 행 id를 주지 않아 (날짜 `AA_YMD`, 행사명 `EVENT_NM`)이 같으면 같은 일정으로 본다. 같은 일정은 id를 유지하고 내용(`EVENT_CNTNT`)만 바꾼다. 내용이 빈 문자열이면 null로 저장한다. 행사명이 비어 있는 행은 버린다.
  - 그 달 응답에 없는 나이스 일정은 지운다(급식과 다름). 관리자가 나이스 일정을 지울 수 없어서, 남겨 두면 날짜가 바뀐 행사가 두 날짜에 계속 남기 때문이다. 데이터 없음(`INFO-200`)도 정상 응답이라 그 달 나이스 일정을 모두 지운다. 행사명이 바뀌면 다른 일정으로 보고 id가 바뀐다.
  - 같은 (날짜, 행사명)이 여러 행이면 하나만 남긴다(나이스 중복 행이나 동시 동기화로 생긴 중복 정리).
  - 결과 코드가 `INFO-000`·`INFO-200`이 아니거나, 형식이 다르거나, `list_total_count`가 없거나 정수가 아니거나 받은 행 수와 다르거나(키 없이 부른 샘플 응답 포함), 요청한 달 밖의 날짜가 하나라도 있으면 그 달은 아무것도 바꾸지 않고 경고 로그만 남긴다. 덜 받았거나 요청과 다른 목록으로 지우면 안 되기 때문이다(#43 리뷰). 빈 목록으로 그 달을 지우는 것은 `INFO-200`, 건수 0과 빈 `row`, 행사명이 모두 빈 행을 받았을 때뿐이다.
  - 행사명은 100자, 내용은 1000자를 넘으면 잘라서 저장한다(컬럼 길이). 나이스 행사명 길이 제한은 확인 못 함.
  - 주말 휴업일(`토요휴업일` 등)도 나이스가 주면 그대로 일정으로 저장한다. 걸러낼지는 정하지 않았다.

### 구현하면서 정한 것 (일정 종료일, OPN-171)
- 일정에 종료일 `endDate`를 더했다. `date`는 시작일이다. 등록·수정 요청의 `endDate`는 선택이고, 생략하거나 null이면 `date`와 같은 날(하루짜리)로 저장한다. 수정은 통째로 바꾸므로 `endDate`를 생략하면 기존 종료일을 남기지 않고 하루짜리가 된다.
- `endDate`가 `date`보다 이르면 `400 INVALID_INPUT`(`endDateNotBeforeDate: endDate는 date와 같거나 그 뒤여야 합니다.`), 기간이 `date`를 포함해 31일을 넘으면 `400 INVALID_INPUT`(`withinMaxSpan: 일정 기간은 date를 포함해 31일까지입니다.`). 기존 `INVALID_DATE_RANGE`는 메시지가 "조회 기간이 올바르지 않습니다."라 요청 본문 검증에 맞지 않아 쓰지 않고, 다른 본문 검증(교직원의 학년·반 짝 검사 등)과 같은 `INVALID_INPUT`으로 했다. 31일 상한은 `Schedule.MAX_SPAN_DAYS`다.
- 응답(목록·단건)에 `endDate`를 항상 넣는다. 하루짜리 일정과 나이스 일정은 `date`와 같다. 나이스 동기화는 하루짜리로 만들고, (날짜, 행사명)으로 같은 일정을 찾는 방식은 그대로다.
- 목록 조회는 조회 기간과 하루라도 겹치는 일정을 모두 준다(`date <= finishDate`이고 `endDate >= startDate`). 정렬은 시작일, 같은 시작일은 id 순. 조회 기간을 나눠 부르면 여러 날에 걸친 일정은 겹치는 기간마다 나온다. 500건 상한은 겹치는 일정 수 기준이다.
- 쿼리는 `schedule_date between (startDate - 30일) and finishDate and end_date >= startDate`다. 종료일이 시작일로부터 30일 안이라 그보다 먼저 시작한 일정은 겹칠 수 없어서, 시작일 하한을 걸어 읽는 범위를 조회 기간 + 30일로 묶었다. 하한은 1000-01-01 아래로 내리지 않는다.
- 인덱스: 기존 `idx_schedules_source_date (source, schedule_date)`는 `source`가 앞이라 출처 조건이 없는 목록 조회에 쓰이지 않는다(이 변경 전에도 같았다). 목록 조회용 `idx_schedules_date (schedule_date)`를 더했다. MySQL `EXPLAIN`은 이 서버에 MySQL이 없어 확인하지 못했다.
- DB: `end_date date not null default (schedule_date)`. 기존 DB는 `docs/schema/migrations/2026-12-04-schedule-end-date.sql`(컬럼 추가 → 기존 행 `end_date = schedule_date` → NOT NULL·기본값 → 인덱스)을 새 앱 배포 전에 적용한다. 기본값은 SQL 적용 뒤 새 앱으로 바뀌기 전까지 이전 앱이 `end_date` 없이 넣는 행(04:10 나이스 동기화, 관리자 등록)도 하루짜리로 저장되게 하려고 넣었다. 테스트 DB(H2, `create-drop`)는 엔티티에서 테이블을 만들어 이 SQL을 쓰지 않는다. 배포 DDL과 변경 스크립트는 `ScheduleSchemaMySqlTest`(Testcontainers, CI에서만)가 확인한다.

### 구현하면서 정한 것 (자습 감독, #27)
- 날짜 하나에 자습 감독 정보 하나다(`study_supervisors.supervision_date` unique `uk_study_supervisors_supervision_date`). id는 그 날짜 정보의 id이고, 층별 배정은 `study_supervisor_assignments`에 따로 둔다.
- `floor`는 명세 예시대로 2~4층만 받는다. 다른 값은 `400 INVALID_INPUT`. 실제 층이 정해지면 `StudySupervisor.FLOORS`와 `StudySupervisorAssignmentRequest`의 범위 상수만 고치면 된다.
- 일부 층만 보내도 된다. 같은 층을 두 번 보내면 `400 INVALID_INPUT`(응답의 층마다 `teacher`가 하나라서). 한 교직원이 여러 층을 맡는 것은 막지 않는다. 명세에 에러 코드가 없다.
- `supervisors` 빈 리스트는 `400 INVALID_INPUT`. 배정을 모두 없애려면 삭제를 쓴다. `date`·`supervisors`·`floor`·`teacherId`는 모두 필수, 목록에 null이 섞여도 `400 INVALID_INPUT`.
- 조회: 기간 안의 모든 날짜를 날짜 순으로 준다. 정보가 없는 날짜는 `supervisors`가 빈 배열, 정보가 있는 날짜는 2~4층을 모두 주고 배정이 없는 층은 `teacher`가 null이다.
- 조회 응답에 `id`(명세에 없음)를 넣었다. 정보가 없는 날짜는 null. 단건 조회가 없어서 이게 없으면 등록 때의 `Location` 말고는 수정·삭제할 id를 알 수 없다.
- `Location`은 명세대로 `/study-supervisors/{id}`를 주지만 단건 조회 API는 만들지 않았다(명세에 없음). 그 URI에 GET을 보내면 405다.
- 기간 조회 `startDate`/`finishDate`는 명세대로 필수다. 급식과 달리 기본값(이번 달)이 없어서 `Clock`은 쓰지 않는다. 빠지거나 날짜 형식이 틀리면 `400 INVALID_INPUT`. 기간은 급식 월간 조회와 같이 시작일·종료일을 포함해 최대 92일이고, `finishDate`가 `startDate`보다 이르거나 92일을 넘으면 `400 INVALID_DATE_RANGE`. 하루(같은 날짜)는 된다.
- 일별 조회 `date`도 필수. 빠지거나 형식이 틀리면 `400 INVALID_INPUT`.
- 같은 범위 검사를 급식(`GET /meals`의 `startDate`·`finishDate`, `POST`·`PATCH /meals`의 `date`), 일정 등록·수정 `date`, 학생 등록·수정 `birthDate`에도 건다. 급식 조회에는 `@Valid`가 빠져 있어 함께 붙였다. 범위 밖 값은 저장·조회 전에 `400 INVALID_INPUT`이다.
- 날짜(등록·수정 `date`, 기간 조회 `startDate`/`finishDate`, 일별 조회 `date`)는 MySQL DATE 범위인 1000-01-01~9999-12-31만 받는다. 벗어나면 `400 INVALID_INPUT`("date: 1000-01-01부터 9999-12-31까지의 날짜여야 합니다."). ISO 날짜는 `+999999999-12-31` 같은 확장 연도도 읽혀서(쿼리에서는 `%2B`로 보낼 때), 막지 않으면 조회의 다음 날 계산이 500, 범위 밖 날짜 저장이 MySQL에서 500이었다(#28 리뷰).
- 수정(PATCH)은 학생·교직원처럼 모든 필드를 받아 통째로 바꾼다. `supervisors`는 명세대로 전체 교체라서 빠진 층은 배정이 없어진다. 다른 정보가 있는 날짜로 옮기면 `409 SUPERVISION_ALREADY_EXISTS`(수정 에러 표에 없지만 등록과 같은 코드). 날짜를 그대로 두는 수정은 된다.
- 검사 순서: 입력 형식(400) → (수정) 정보 존재 `SUPERVISION_NOT_FOUND`(404) → 교직원 존재 `TEACHER_NOT_FOUND`(404) → 날짜 중복(409).
- 동시 등록·수정으로 중복 검사를 통과해도 unique 제약에 걸리면 같은 409로 바꾼다. 같은 정보를 동시에 수정하면 배정 교체가 섞이지 않게 행을 잠그고 읽는다.
- 수정은 `409 CONCURRENT_UPDATE`를 낼 수 있다(명세에 없음, 공통 응답이라 YAML에는 안 넣음). MySQL(REPEATABLE READ)에서 기존 배정을 지우는 delete가 `(study_supervisor_id, floor_number)` unique 인덱스에 gap lock을 잡아서, 배정이 0건인 정보 두 개를 동시에 수정하면 서로의 gap 때문에 insert가 막혀 데드락이 나고 한쪽이 되돌려진다. 다시 보내면 성공한다(#28 리뷰, H2로는 재현되지 않고 MySQL로도 확인 안 함).
- 삭제는 실제로 지운다(하드 삭제). 층별 배정은 DB가 함께 지우고(`ON DELETE CASCADE`) 교직원은 남는다. 같은 정보를 동시에 지우면 하나만 200, 나머지는 `404 SUPERVISION_NOT_FOUND`.
- 감독 교직원을 지우면 그 교직원의 배정만 DB가 지운다(`study_supervisor_assignments.teacher_id ON DELETE CASCADE`). 자습 감독 정보는 남고 그 층은 `teacher`가 null로 나온다. 모든 층의 교직원이 지워져도 정보는 남아 수정·삭제할 수 있다. 교직원 삭제 코드는 그대로다.
- 기능 명세서의 `수정된 내력이 없습니다.`는 에러 코드가 없어서 만들지 않았다. 같은 값으로 수정해도 200이다.

### 구현하면서 정한 것 (시간표, OPN-69)
- 노션 명세에 시간표 API가 없다(일정 API 설명이 "시간표는 컴시간 알리미"라고만 적음). 컴시간 알리미는 공식 API가 없어서, 공식 API인 나이스 고등학교시간표(`hisTimetable`)를 쓰는 `GET /timetables`를 새로 만들었다. YAML에 추가했다.
- 파라미터: `grade`(1~3), `classNum`(1~9) 필수, `date` 선택. `date`가 속한 주(월~일)를 준다. 생략하면 오늘(서울 시간). 범위는 학번 규칙과 같다. 어기거나 형식이 틀리면 `400 INVALID_INPUT`.
- `date`는 서울 시간 오늘의 1년 전부터 1년 뒤까지(양 끝 포함)만 받는다. 벗어나면 나이스를 부르기 전에 `400 INVALID_INPUT`(1000-01-01~9999-12-31 밖이면 "date: 1000-01-01부터 9999-12-31까지의 날짜여야 합니다."). 이전에는 범위가 없어서 `+10000-01-01` 같은 값이 나이스 호출 중 예외로 `502 TIMETABLE_UNAVAILABLE`이 됐고, 키 없는 공개 경로로 날짜를 바꿔 가며 나이스를 계속 부를 수 있었다. 1년으로 정한 이유: 학년도 하나를 넘겨 다음 학기 시간표까지 볼 수 있으면서, 서로 다른 캐시 키(학년 3 x 반 9 x 주 106개 = 2,862개)가 한 시점에 10분 캐시로 묶이므로, 순차 호출이라면 나이스 호출 수가 그 수를 넘지 않는다. 같은 키의 동시 요청과 나이스 실패 중의 재호출(실패는 캐시하지 않는다)은 묶이지 않는다. 키별 동시 조회 합치기와 나이스 동시 호출 제한은 후속이다. 나이스 실패는 `503`이다(아래, 12/4 전에는 `502`).
- 응답: `grade`, `classNum`, `startDate`(월), `finishDate`(일), `days`(수업 있는 날만 날짜 순, 각 날짜의 `periods`는 교시 순 `{period, subject}`). `subject`는 나이스 `ITRT_CNTNT`를 앞뒤 공백만 지워 그대로 준다.
- 권한: 공개(PUBLIC) 분야. 12/18부터 키 체인에서 `TIMETABLE` 분야가 승인된 `X-API-Key`(또는 ADMIN 토큰)로 연다. 처음에는 USER(로그인만), 12/1~12/18에는 `permitAll`로 토큰·키 없이 조회됐다. 일정은 교내 단계라 `X-API-Key`(SCHEDULE 승인)가 필요하고 JWT만으로는 `401 INVALID_API_KEY`다.
- 저장하지 않고 요청 때 나이스에서 가져와 같은 (학년, 반, 주)는 10분 동안 서버 메모리에 둔다. DB에 저장하면 테이블·동기화 범위·삭제 규칙이 생기는데 조회 전용이고 관리자가 고칠 일이 없어서다. 캐시는 4096개가 차면 만료된 것부터 지우고, 그래도 차 있으면 통째로 비운다(범위가 시간에 따라 밀려 지난 주 키가 남을 때만 닿는다). 인스턴스마다 따로이고 재시작하면 비워진다.
- 나이스 호출이 실패하면(오류 결과 코드, 형식 이상(`list_total_count`가 없거나 정수가 아님, 행의 날짜·교시·과목이 없거나 비었거나 읽을 수 없음), `list_total_count`보다 적게 받음, 네트워크 오류, `NEIS_API_KEY` 없음) `503 TIMETABLE_UNAVAILABLE`. 실패는 캐시하지 않는다. 데이터 없음(`INFO-200`)은 빈 `days`로 200.
- 상태 코드를 `502`에서 `503`으로 바꿨다(OPN-168). 스테이징에서 `GET /timetables`가 `502`에 `content-type: text/plain`, 본문 `error code: 502`로 왔다. 서버에 `NEIS_API_KEY`가 없어 앱이 `502 TIMETABLE_UNAVAILABLE` JSON을 냈고, 서버 앞의 Cloudflare가 origin의 502를 자기 오류 페이지로 바꿨다. Cloudflare는 origin의 502·504를 자기 페이지로 바꾸며(https://developers.cloudflare.com/support/troubleshooting/http-status-codes/cloudflare-5xx-errors/error-502-504/), 바꾸지 않는 설정(Origin Error Page Pass-thru)은 Enterprise 요금제 전용이다(https://developers.cloudflare.com/api/resources/zones/subresources/settings/). 503은 origin 응답이 그대로 간다(https://developers.cloudflare.com/support/troubleshooting/http-status-codes/cloudflare-5xx-errors/error-503/). 그래서 프론트가 `{code, message}`를 받도록 `503`으로 했다. 업무 코드·메시지는 그대로다. `Retry-After` 헤더는 넣지 않았다.
- 나이스 설정(`NeisProperties`, `NeisApiException`, `neisRestClient`)은 급식(#24)의 것을 그대로 쓴다.

# 급식·동아리·공지

### 명세 충돌
- 공지 목록 조회 페이지네이션 파라미터: 기능 명세서 `page`, `limit`, 기본값 page 0 / limit 10 | API 명세서 `page`, `size`, 기본값 page 0 / size 20, 최대 100 | 채택: API 명세서
- 공지 목록 조회 접근 권한: 기능 명세서 "백엔드 조회 API는 공개 조회 성격" (다만 기능 명세서 properties는 USER) | API 명세서 타겟 USER | 채택: USER (bearerAuth, x-required-role USER)
- 공지 등록/수정 입력 항목: 기능 명세서 UI에 `작성일` 입력창 존재 | API 명세서 요청 바디는 `title`, `content`만, 작성자는 토큰에서 자동 설정 | 채택: title, content만
- 월간 급식 조회 범위: 기능 명세서 "현재 월의 급식 조회", 응답은 날짜/조식/중식/석식 | API 명세서 `startDate`/`finishDate` 기간 조회, 응답에 `totalCount`, `id` 포함 | 채택: API 명세서
- 동아리 검색 조건: 기능 명세서 동아리 이름/구성원/사용실 검색 | API 명세서 `name`, `member`, `room`, `teacher`, `page`, `size` | 채택: API 명세서 (teacher 포함)
- 인증 누락 처리: 기능 명세서 메시지 "로그인이 필요한 서비스입니다." | API 명세서 `INVALID_TOKEN` 401 | 채택: INVALID_TOKEN 401 (message 문구는 API 명세서에 없어 YAML 예시에 "토큰이 없거나 유효하지 않음" 사용)
- 동아리 입력 항목: 기능 명세서 이름/로고/부장/구성원/사용실 (지도교사는 조회 설명에만) | API 명세서 `teacher` 추가, `manager`는 학생 id | 채택: API 명세서
- 공지 삭제 404 메시지: 기능 명세서 "이미 삭제되었거나 존재하지 않는 공지사항입니다." | API 명세서 "이미 삭제되었거나 존재하지 않는 공지 id" (공지 수정 페이지는 "존재하지 않는 공지 id") | 채택: API 명세서
- 공지 제목/본문 길이(100/4000자)와 필수 여부는 API 명세서에 없어 기능 명세서 값으로 보강(충돌 아님, 스키마 maxLength/required 및 description에 명시)

### 빈 곳
- 공지 등록/수정의 제목·본문 누락, 길이 초과(100/4000자) 시 HTTP status와 에러 코드 (API 명세서 에러 표에 없음) → `400 INVALID_INPUT`으로 정함(#29)
- 급식 등록/수정 요청 필드의 필수 여부, 메뉴 배열의 빈 배열 허용 여부, 항목 길이/개수 제한 (YAML에 required 미지정)
- 급식 수정 시 `date`를 다른 날짜로 바꿔 이미 존재하는 날짜와 겹치는 경우의 처리 (MEAL_ALREADY_EXISTS가 수정 에러 표에 없음), 수정이 부분 수정인지 전체 교체인지
- 급식 월간 조회 `startDate`/`finishDate`의 필수 여부, 형식 오류 시 응답, 최대 조회 기간 제한, 둘 다 생략 시 동작 (기능 명세서의 "현재 월" 기본값 여부)
- 급식 조회/월간 조회가 ALL(공개)인데 에러 표에 INVALID_TOKEN 401이 있음: 공개 API에서 토큰이 없을 때 401을 내는지 불명확 (YAML에는 표대로 401 정의, security는 [])
- 급식 월간 조회 응답의 정렬 순서
- 동아리 `room` ENUM의 전체 값 목록 (예시 ROOM_2_1, ROOM_2_2만 있음; 잘못된 값 입력 시 응답 코드도 없음)
- 동아리 등록 요청 필드의 필수 여부 (teacher만 "생략 가능"으로 명시, 나머지는 기능 명세서 "입력 값 누락"에서 필수로 추정하여 required 지정), 이름 중복 허용 여부, 이름/구성원 수 제한
- 동아리 수정이 부분 수정인지 전체 교체인지 (member만 "전체 교체"로 명시), 생략한 필드의 처리, teacher를 null로 해제하는 방법
- 동아리 수정 시 자기 자신이 쓰던 교실을 그대로 유지하는 경우 ROOM_ALREADY_IN_USE 제외 여부
- 한 학생이 여러 동아리에 속할 수 있는지, 이미 다른 동아리 소속인 학생을 member에 넣을 때의 처리
- 동아리 삭제 시 소속 학생·교직원의 소속 정보 처리, 동아리 변경 시즌 이후 기존 정보가 사라진다는 기능 명세서 문구의 구체적 동작
- 동아리 검색 `member` 복수 지정 시 AND/OR 의미, 검색 결과 정렬, 결과 0건일 때 응답(빈 content 추정)
- 동아리 검색/공지 목록의 page/size 범위 위반(음수, 100 초과) 시 응답 → 학생·교직원과 같이 `400 INVALID_INPUT`(#25, #29)
- 동아리 로고 이미지 키를 받는 파일 업로드 API 명세, logo 필수 여부와 키 유효성 검증 → 명세의 키 방식 대신 동아리별 로고 업로드 API(`PUT`·`GET`·`DELETE /clubs/{clubId}/logo`, #92)를 따로 두고 이미지는 `logoUrl`로 준다. `logo`는 이전 방식의 자유 문자열로 남는다
- 공지 상세 조회 응답의 `updatedAt`이 수정된 적 없을 때 null인지 (목록 페이지만 null 명시) → 상세도 null로 정함(#29)
- 공지 수정/삭제를 작성자 본인만 할 수 있는지 → ADMIN이면 누구나 가능으로 정함(#29)
- 공지 목록의 "최신순" 기준 → `createdAt` 내림차순, 같으면 `id` 내림차순으로 정함(#29)
- 공지 목록 `keyword`(12/18 프론트 요청) → 제목 또는 본문 부분 일치(`escapeLike` + `like ... escape '!'`, `%`·`_`·`!`는 글자 그대로), 최대 30자(관리자 신청 검색 `keyword`와 같은 `@Size`, UTF-16 단위), 앞뒤 공백을 지운 뒤 빈 값이면 거르지 않음(관리자 신청 검색과 같은 규칙). 순서·페이지·응답 모양은 목록과 같다. 본문(최대 4000자)은 인덱스 없이 훑는 부분 일치라 공지 수가 많아지면 전문 검색을 검토한다
- 공지 작성자 사용자가 지워졌을 때의 처리 → 공지는 남고 `author` null로 정함(#29)
- 성공 응답 `message` 문구는 각 API 표대로이며, 공통 ErrorResponse 외 성공 응답 공통 스키마 이름은 도메인별(MealMessageResponse, ClubMessageResponse, NoticeMessageResponse)로 정의함

### 구현하면서 정한 것 (급식, #21)
- 등록·수정 요청의 `date`, `breakfast`, `lunch`, `dinner`는 모두 필수. 급식이 없는 끼니는 빈 배열로 보낸다.
- '급식 없음' 표시(명세에 없음, 성준님 확인 필요): 명세에 급식 삭제가 없어서, 나이스가 만든 급식을 관리자가 없앨 방법으로 정했다(#24 리뷰).
  - 세 끼가 모두 빈 배열인 행이 '급식 없음' 표시다(`edited_by_admin = true`). 나이스 동기화는 관리자 행을 건너뛰므로 그 날짜를 다시 만들지 않는다.
  - 조회(OPN-172): 월간 조회와 단건 조회는 표시도 돌려주고 `noMeal: true`(세 끼 모두 빈 배열)로 구분한다. `totalCount`에도 센다. 다른 급식은 `noMeal: false`. 예전에는 표시를 조회에서 빼서 관리자 화면이 그날을 '급식 미등록'으로 보였다. 기존 필드의 의미는 그대로이고 필드만 늘었다.
  - 수정(PATCH)으로 세 끼를 모두 빈 배열로 보내면 그 급식이 표시로 바뀐다. 등록(POST)도 세 끼 모두 빈 배열을 받아, 나이스 급식이 들어오기 전에 그 날짜를 미리 막을 수 있다(201, `Location`의 id로 단건 조회하면 `noMeal: true`).
  - 표시 행도 그 id로 수정할 수 있다(OPN-172, 조회에 id가 나오므로). 메뉴를 넣으면 급식이 되고, 다른 날짜로 옮기면 원래 날짜에 새 표시가 남는다. 예전에는 `404 MEAL_NOT_FOUND`였다.
  - 등록과 날짜 이동은 표시된 날짜를 비어 있는 날짜로 본다. 표시된 날짜에 등록하면 409 대신 그 행을 새 메뉴로 바꾸고 201(`Location`은 그 행의 id). 표시된 날짜로 수정해 옮기면 표시를 지우고 옮긴다.
  - 수정은 자기 행을 `findByIdForUpdate`로 잠그고 읽는다. 삭제 API나 다른 수정(그 표시 날짜로 급식을 옮겨 와 표시를 지움)이 그 행을 지우는 중이면 커밋을 기다린 뒤 `404 MEAL_NOT_FOUND`(잠그지 않으면 지워진 행을 UPDATE해 500).
  - 수정으로 날짜를 옮기면 원래 날짜에 표시를 남긴다. 비워 두면 다음 동기화가 같은 나이스 급식을 원래 날짜에 다시 만들어, 같은 급식이 두 날짜에 생기기 때문이다. 대신 그 날짜는 이후 나이스에 급식이 올라와도 반영되지 않는다(관리자가 등록하면 된다).
- 급식 삭제 `DELETE /meals/{mealId}`(OPN-172, 명세에 없음): ADMIN, 성공은 본문 없는 `204`(다른 삭제 API는 `200` + `message`인데 OPN-172 계약대로 204), 없으면 `404 MEAL_NOT_FOUND`.
  - 행을 지울 뿐이라 나이스에 급식이 있는 날짜면 다음 동기화(이번 달·다음 달)가 그 급식을 다시 만든다. '급식 없음' 표시를 지우면 그 날짜는 나이스 급식으로 돌아간다. 그날을 비워 두려면 삭제가 아니라 세 끼를 모두 빈 배열로 저장한다. 동기화 범위 밖(지난달 이전) 날짜는 다시 만들어지지 않는다.
  - 교직원 삭제처럼 조회 없이 `deleteByIdReturningCount`로 한 번에 지우고 지운 행 수가 0이면 404. 같은 급식을 동시에 지우면 하나만 204이고 나머지는 404다.
- 메뉴는 끼니마다 20개까지, 하나에 1~50자. 공백만 있거나 줄바꿈 같은 제어 문자가 있으면 `400 INVALID_INPUT`. 메뉴 목록은 DB에 JSON 배열 문자열로 저장한다.
- 수정(PATCH)은 학생·교직원처럼 모든 필드를 받아 통째로 바꾼다. 다른 급식이 있는 날짜로 바꾸면 `409 MEAL_ALREADY_EXISTS`(수정 에러 표에 없지만 등록과 같은 코드). 날짜를 그대로 두는 수정은 된다.
- 월간 조회 `startDate`/`finishDate`는 선택. 둘 다 생략하면 이번 달 1일~말일(기능 명세서의 "현재 월", 서울 시간 기준). 하나만 주면 그 날짜가 속한 달의 1일 또는 말일로 채운다. 응답의 `startDate`/`finishDate`는 채운 실제 기간이다.
- 조회 기간은 시작일·종료일을 포함해 최대 92일. `finishDate`가 `startDate`보다 이르거나 92일을 넘으면 `400 INVALID_DATE_RANGE`. 같은 날짜(하루)는 된다. 날짜 형식 오류는 `400 INVALID_INPUT`.
- 월간 조회는 날짜 순. `totalCount`는 `meals` 개수('급식 없음' 표시 포함).
- 공개 API(월간 조회, 단건 조회)는 토큰이 없거나 유효하지 않아도 401 없이 조회한다. 공개 API에서 만료된 토큰 때문에 실패할 이유가 없어서다. YAML의 401 응답은 뺐다.
- 나이스 연동: 급식식단정보(`mealServiceDietInfo`)를 매일 04:00(서울 시간, `NEIS_MEAL_SYNC_CRON`)에 이번 달·다음 달 월 단위로 가져와 날짜별로 저장한다. 학교는 대덕소프트웨어마이스터고(교육청 `G10`, 학교 `7430310`, schoolInfo API로 확인).
  - `DDISH_NM`은 `<br/>`로 나누고 끝의 알레르기 번호 괄호(`배추김치 (9)`의 ` (9)`)는 지운다. 명세 예시가 메뉴 이름만 담고 있고 응답에 알레르기 필드가 없어서다. 메뉴 이름 안의 괄호(`깻잎찜(오븐)`)는 남긴다.
  - `MMEAL_SC_CODE` 1·2·3만 조식·중식·석식으로 쓰고 나머지는 버린다.
  - 관리자가 등록하거나 수정한 날짜는 동기화가 덮어쓰지 않는다. 관리자가 고치는 건 나이스 정보가 틀렸거나 없을 때라서, 다음 날 동기화가 되돌리면 안 되기 때문이다. 대신 그 날짜는 이후 나이스가 바뀌어도 반영되지 않는다.
  - 나이스에서 사라진 날짜의 급식은 지우지 않는다. 데이터가 없으면(`INFO-200`) 그 달은 건너뛴다.
  - 결과 코드가 `INFO-000`·`INFO-200`이 아니거나, 결과 코드도 급식 목록(`row`)도 없는 응답이면 그 달 동기화를 실패로 보고 경고 로그를 남긴다. 0건으로 성공 처리하지 않는다.
  - `NEIS_API_KEY`가 없으면 동기화를 건너뛰고 경고 로그만 남긴다(앱은 뜬다). 키 없이 부르면 나이스가 샘플 5건만 주기 때문이다.

### 구현하면서 정한 것 (동아리, #25)
- `room` 값: 명세에 예시(`ROOM_2_1`, `ROOM_2_2`)만 있어서 같은 형식 `ROOM_{층}_{실 번호}`로 1~5층, 1~9실(45개)을 뒀다. 목록에 없는 값은 `400 INVALID_INPUT`. DB `clubs.room` 컬럼은 MySQL enum이라(`docs/schema/clubs.sql`) 값을 더하거나 바꾸면 `ClubRoom`과 함께 `ALTER TABLE`로 컬럼 목록도 맞춰야 한다. 이미 저장된 값을 지우거나 이름을 바꾸면 그 행을 읽을 때 500이 나므로, 운영 데이터가 생기기 전에 실제 실 목록을 확정해야 한다.
- 등록·수정 요청의 `name`, `room`, `manager`, `member`는 필수이고 `logo`와 `teacher`는 생략·null 가능(수정에서 빼면 기존 값이 없어짐). `name`은 1~20자, `logo`는 보낼 때 1~255자(공백만은 불가), `member`는 최대 50개. 어기면 `400 INVALID_INPUT`. `member`에 null이 섞여도 `400 INVALID_INPUT`.
- 동아리 이름 중복은 막지 않는다. 명세에 에러 코드가 없다.
- `logo`는 자유 문자열로 받아 그대로 저장한다(키가 실제로 있는지 보지 않음). 로고 이미지는 별도 업로드 API(`PUT /clubs/{clubId}/logo`, #92)로 올리고 `logoUrl`로 받으며, 이 API는 `logo`를 쓰지도 바꾸지도 않는다.
- `member`에 같은 id가 여러 번 있으면 한 번으로 친다. 빈 목록은 팀장이 없으므로 `400 MANAGER_NOT_IN_MEMBER`.
- 한 학생은 한 동아리에만 속한다(학생 응답의 `club`이 객체 하나). 다른 동아리 소속 학생을 `member`에 넣으면 `409 STUDENT_ALREADY_IN_CLUB`(새 코드). 자동으로 옮기지 않는 것은, 옮기면 원래 동아리의 팀장이 구성원에서 빠질 수 있어서다.
- 한 교직원은 한 동아리만 담당한다(교직원 응답의 `club`이 객체 하나). 다른 동아리 담당 교직원을 넣으면 `409 TEACHER_ALREADY_IN_CLUB`(새 코드).
- 수정(PATCH)은 학생·교직원처럼 등록과 같은 필드를 모두 받아 통째로 바꾼다. `teacher`를 null로 보내거나 빼면 담당 선생님이 없어진다. `member`는 명세대로 전체 교체하고, 빠진 학생은 소속이 없어진다.
- `ROOM_ALREADY_IN_USE`·`STUDENT_ALREADY_IN_CLUB`·`TEACHER_ALREADY_IN_CLUB`는 다른 동아리와 겹칠 때만 낸다. 수정하면서 자기 교실·구성원·담당 선생님을 그대로 두는 것은 된다.
- 검사 순서: 입력 형식(400) → (수정) 동아리 존재(404) → 팀장 포함(400) → 학생·교직원 존재(404) → 교실(400) → 학생 소속(409) → 교직원 담당(409).
- 동시 등록·수정으로 교실·교직원 검사를 통과해도 unique 제약(`uk_clubs_room`, `uk_clubs_teacher`)에 걸리면 같은 에러 코드로 바꾼다. 같은 학생을 동시에 다른 동아리에 넣지 못하게 구성원 학생 행을 잠그고 읽는다. 수정은 빠질 기존 구성원도 새 구성원과 한 번에 id 순으로 잠가, 동아리 요청끼리 잠금 순서가 엇갈려 데드락이 나지 않게 한다(#26 리뷰).
  - 학생·교직원 삭제와는 잠금 순서가 반대다. 동아리 수정은 동아리 → 학생 → 교직원 순으로 잠그고, 학생·교직원 삭제는 그 행을 지운 뒤 `ON DELETE SET NULL`로 동아리 행을 잠근다. 그래서 동아리 수정과 그 동아리의 팀장·구성원·담당 교직원 삭제가 겹치면 MySQL에서 데드락이 나고, DB가 되돌린 쪽이 `409 CONCURRENT_UPDATE`를 받는다. 학생·교직원 삭제(`DELETE /students/{studentId}`, `DELETE /teachers/{teacherId}`)도 이 409를 낼 수 있다(#26 2차 리뷰, MySQL로 재현 안 함). 데이터는 안전하고 다시 보내면 처리된다. YAML에는 아래 공통 응답 규칙대로 API별로 넣지 않았다.
- 담당 교직원도 잠그고 읽는다. 잠그지 않으면 읽은 뒤 교직원 삭제가 먼저 커밋돼 동아리 저장이 외래 키(`fk_clubs_teacher`)에 걸리고 형식 없는 500이 났다(#26 2차 리뷰). 지금은 교직원 삭제가 동아리 등록·수정 커밋을 기다렸다가 지우고, 담당 교직원은 null이 된다. 그래도 외래 키에 걸리면 `fk_clubs_teacher`는 `404 TEACHER_NOT_FOUND`, `fk_clubs_manager`는 `404 STUDENT_NOT_FOUND`로 바꾼다. 그래서 두 FK 이름도 계약이다(`docs/schema/clubs.sql`).
- 잠금 충돌(데드락, 잠금 대기 시간 초과)로 DB가 트랜잭션을 되돌리면 `409 CONCURRENT_UPDATE`("동시에 수정되어 처리하지 못했습니다. 다시 시도해 주세요.", 새 코드, 명세에 없음). `GlobalExceptionHandler`가 `PessimisticLockingFailureException`(`CannotAcquireLockException` 포함)을 받아 모든 API에서 같은 형식으로 준다. 처리 안 하면 `{code, message}` 형식 없는 500이 나간다. 어느 API에서나 날 수 있는 공통 응답이라 YAML의 API별 에러 표에는 넣지 않았다.
- 삭제는 실제로 지운다(하드 삭제). 학생·교직원은 지우지 않고 소속·담당 동아리만 null이 된다. 기능 명세서의 "동아리 변경 시즌 이후 기존 정보가 사라진다"는 별도 기능(일괄 초기화)이 없어서, 관리자가 동아리를 지우거나 수정하는 것으로 처리한다.
- 학생·교직원을 지우면 동아리는 남는다. 구성원 학생은 구성원에서 빠지고, 팀장 학생이면 `manager`가 null(새 팀장은 수정으로 정한다), 담당 교직원이면 `teacher`가 null. DB의 외래 키 `ON DELETE SET NULL`로 처리해서 학생·교직원 삭제 코드는 그대로다. 그래서 상세·목록 응답의 `manager`는 nullable이다.
- 검색: 동아리명은 부분 일치, 구성원 이름은 부분 일치(명세 예시가 `성준`, `민수`처럼 이름만 있다), 선생님 이름은 정확히 일치(교직원 검색의 이름은 OPN-172부터 부분 일치라 서로 다르다). `member`를 여러 개 주면 모두 구성원에 있는 동아리만 찾는다(AND, 다른 조건과도 AND). `member`는 최대 10개. `%`, `_`는 글자 그대로 찾는다. 결과가 없으면 빈 `content`.
- 목록은 등록 순(id), 구성원(`member`)은 학번 순. page/size 범위는 학생·교직원과 같다.
- 학생·교직원 응답의 `club`을 이번에 채웠다. 목록 조회는 학생은 소속 동아리를 같이 읽고(fetch join), 교직원·동아리는 페이지의 id를 모아 한 번 더 읽어서 쿼리 수가 페이지 크기와 상관없다(`ClubTest`가 쿼리 수를 센다).

### 구현하면서 정한 것 (공지, #29)
- 등록·수정 요청은 `title`, `content`만 받는다. 둘 다 필수이고 `title`은 1~100자, `content`는 1~4000자. 빠지거나 null이거나 공백만 있거나 길이를 넘으면 `400 INVALID_INPUT`(명세 에러 표에 없음). body의 다른 필드(`author`, `createdAt` 등)는 무시한다.
- 작성자는 토큰의 사용자(`users`)다. 토큰은 유효한데 그 사용자가 지워졌으면 작성자를 정할 수 없어서 `401 INVALID_TOKEN`.
- 작성·수정일시는 `Clock` 빈(서울 시간)으로 초까지만 남긴다. 응답은 명세 예시처럼 시간대 표기 없는 `2026-09-01T09:00:00`.
- `updatedAt`은 수정된 적이 없으면 목록·상세 모두 null. 같은 값으로 수정해도 수정한 것으로 보고 `updatedAt`을 남긴다(기능 명세서의 `수정된 내력이 없습니다.`는 에러 코드가 없어서 만들지 않았다).
- 최신순은 `createdAt` 내림차순, 같은 시각이면 `id` 내림차순(나중에 등록한 것 먼저). 수정해도 순서는 바뀌지 않는다. page/size 범위는 학생·교직원과 같다(page 0~21474836, size 1~100, 어기면 `400 INVALID_INPUT`). 결과가 없으면 빈 `notices`.
- 목록 필드 이름은 명세대로 `notices`라서 공통 `PageResponse`(`content`) 대신 같은 모양의 `NoticeListResponse`를 쓴다. `page`·`size`·`totalCount`·`totalPage`는 같다.
- 수정·삭제는 작성자가 아니어도 ADMIN이면 누구나 할 수 있다. 수정해도 작성자는 처음 작성한 사람 그대로다.
- 수정은 두 필드를 모두 받아 통째로 바꾼다. 수정·삭제 모두 조회하지 않고 JPQL 한 번으로 처리하고, 바뀐 행이 0이면 `404 NOTICE_NOT_FOUND`. 그래서 동시 삭제나 삭제와 겹친 수정도 500 없이 404로 끝난다(`NoticeConcurrencyTest`). 행 하나만 잠그므로 데드락은 없고, 잠금 대기 시간을 넘기면 공통 처리대로 `409 CONCURRENT_UPDATE`(#26)다.
  - 수정의 "바뀐 행 0 → 404"는 MySQL Connector/J 기본값(`useAffectedRows=false`, UPDATE가 조건에 맞은 행 수를 돌려줌)에 기댄다. 운영 `DB_URL`에 `useAffectedRows=true`를 붙이면 값이 실제로 바뀐 행만 세서, 같은 초에 같은 값으로 두 번 고칠 때 두 번째가 404가 된다. 그래서 `DB_URL`에 이 옵션을 넣으면 안 된다(#30 리뷰). 삭제는 지운 행 수라 이 옵션과 상관없다.
- 삭제는 실제로 지운다(하드 삭제).
- 작성자 사용자를 지우면 공지는 남고 `author`가 null이 된다(`notices.author_id` 외래 키 `ON DELETE SET NULL`). 사용자 삭제 API는 아직 없지만 DB에서 지우는 경우를 위해서다. 그래서 응답의 `author`는 nullable이다.
- `NOTICE_NOT_FOUND` 메시지는 조회·수정·삭제 모두 `이미 삭제되었거나 존재하지 않는 공지입니다.` 하나다(명세는 수정만 `존재하지 않는 공지 id`).

### 구현하면서 정한 것 (API 사용 기록 상세)
- 기록 행에 `project_id`, `user_id`, `key_prefix`, `error_code`, `access_level`을 더했다. 모두 nullable이고 FK는 걸지 않는다. 프로젝트·사용자를 지워도 기록은 남고, 상세의 이름만 null이 된다.
- `user_id`: API 키 호출이면 프로젝트 주인(신청자), JWT 호출이면 토큰의 사용자. 공개 조회에 유효한 토큰을 같이 보내면 그 사용자도 남는다. 토큰만 보낸 키 조회는 키 체인에 JWT 필터가 없어 남지 않는다.
- `project_id`·`key_prefix`는 키로 프로젝트를 찾았을 때만 남긴다. 만료된 키(`401 API_KEY_EXPIRED`)와 분야 미승인(`403 API_KEY_FIELD_FORBIDDEN`)은 남기고, 맞지 않는 키(`401 INVALID_API_KEY`)는 임의 입력이라 앞부분도 남기지 않는다. `key_prefix`는 원문의 앞 11글자(`xq_` + 8글자)다.
- `error_code`: 응답 본문의 `code`. MVC가 쓰는 `ErrorResponse`는 `ApiUsageErrorCodeAdvice`(ResponseBodyAdvice)가, Security 필터의 401·403은 `SecurityErrorResponder`가 요청 속성으로 남긴다. `code`가 없는 Spring 기본 오류 응답(미매핑 404, 415 등)은 null이다.
- `access_level`: 요청 경로로 정한다(저장 템플릿이 아님). GET·HEAD이고 `/clubs/*/logo`면 `PUBLIC`, `SecurityConfig.API_KEY_READ_PATHS`에 맞으면 그 분야의 단계(급식·시간표는 `PUBLIC`, 그 밖은 `SCHOOL`/`RESTRICTED`), 그 밖(등록·수정·삭제, 공지 등)은 null. 인증에서 막혀 템플릿이 `UNMAPPED`인 키 조회도 단계로 찾을 수 있다. 단계 값은 `AccessLevel`이 아니라 기록 전용 `UsageAccessLevel`(PUBLIC/SCHOOL/RESTRICTED)이고 DB에는 이름 문자열로 둔다. `AccessLevel`에 `PUBLIC`이 생겨도 이름으로 옮기므로 그대로 동작한다.
- 목록 필터 `level`, `projectId`, `userId`, `errorCode`를 더했다. `level`·`errorCode`는 정의된 이름이 아니면(대소문자·공백 포함) `400 INVALID_INPUT`. 단계·프로젝트·사용자·오류 코드가 없는 행은 해당 필터를 지정하면 빠진다.
- 상세 `GET /admin/api-usage-logs/{logId}`: ADMIN 전용(USER `403 FORBIDDEN`), 없으면 `404 API_USAGE_LOG_NOT_FOUND`. 목록 필드에 `projectName`(api_projects.name), `applicantName`(users.name), `applicantUsername`(users.username)을 더한다. 이름은 조회 시점의 값이다. 상세 조회도 관리자 조회라 사용 기록에 남지 않는다.
- 인덱스는 프로젝트별 조회용 `(project_id, occurred_at)` 하나만 더했다. 단계는 값이 3개뿐이라 인덱스 효과가 적고, 사용자·오류 코드 필터는 기간 인덱스로 충분하다고 봤다.
- 기존 DB는 `docs/schema/migrations/2026-11-28-api-usage-logs-detail.sql`을 배포 전에 적용해야 한다(`ddl-auto=validate`).

### 구현하면서 정한 것 (API 사용 기록 목록 이름·상세 분야·상태 묶음, 12/18 프론트 요청)
- 목록 행에 `projectName`·`applicantName`을 더했다. 상세와 같은 의미(조회 시점 값, 없거나 지워졌으면 null)다. 페이지의 `projectId`·`userId`를 모아 `findAllById`(IN)로 한 번씩만 읽고, 페이지에 id가 없으면 읽지 않는다. 목록에는 아이디(`applicantUsername`)를 넣지 않았다(요청 범위 밖, 상세에 있음).
- 상세에 `field`·`applicationId`를 더했다. `field`는 목록의 `field` 필터와 같은 표(`UsageRouteField`)로 저장된 템플릿을 정확히 비교해 정한다. `applicationId`는 `(project_id, field)` unique 행의 id라 분야당 많아야 하나다. 프론트는 이 id로 `/admin/api-applications/{applicationId}`에 링크한다. 관리자 토큰으로 부른 키 조회처럼 `projectId`가 없는 기록은 분야만 있고 신청 id는 null이다.
- 목록 필터 `statusGroup`(`CLIENT_ERROR` 400~499, `SERVER_ERROR` 500~599, `ERROR` 400 이상)을 더했다. `status`와 AND다. 상태 열에는 인덱스를 더하지 않았다. 목록은 언제나 최대 31일 기간 조건이 있어 기간 인덱스 `(occurred_at, id)`로 행을 고른 뒤 상태를 거르며, 기존 `status` 필터와 같은 비용이다(MySQL `EXPLAIN`으로는 확인하지 못함, 코드와 스키마로 판단).

### 구현하면서 정한 것 (API 사용 기록 키 호출만 보기, 12/28 프론트 요청)
- 목록 필터 `keyOnly`(boolean, 기본 false)를 더했다. 최근 7일 800건 중 키 호출이 2건뿐이고 나머지가 사이트 화면의 JWT 호출(`GET /users/me` 등)이라, `projectId`로 한 프로젝트씩 고르는 것 말고 키 호출 전체를 고를 방법이 필요했다.
- `true`면 `project_id is not null`인 행만 돌려준다. `project_id`와 `key_prefix`는 `ApiKeyAuthenticationFilter`가 키로 프로젝트를 찾았을 때만 함께 남기므로 어느 열로 걸러도 결과가 같다. 인덱스 `(project_id, occurred_at)`가 있는 `project_id`를 골랐다. 키 호출이 드물어 이 인덱스로 그 행만 읽을 수 있다.
- 포함: 성공한 키 호출, 키는 맞지만 막힌 호출(만료 `401 API_KEY_EXPIRED`, 분야 미승인 `403 API_KEY_FIELD_FORBIDDEN`), 키로 인증된 뒤의 업무 오류(404 등).
- 제외: JWT 호출(ADMIN 토큰으로 키 조회 경로를 부른 것 포함. 토큰 필터가 먼저 인증해 키 필터가 키를 보지 않으므로 `project_id`가 없다), 키 없는 공개 조회(동아리 로고), 맞지 않는 키(`401 INVALID_API_KEY`). 맞지 않는 키는 임의 입력이라 프로젝트가 없으므로 키 호출로 세지 않았다. 이 행은 `errorCode=INVALID_API_KEY`로 따로 찾는다.
- 프로젝트를 지워도 기록의 `project_id`는 남으므로(FK 없음) 지운 프로젝트의 키 호출도 포함된다. 사용 기록 상세 열을 더하기(11/28) 전의 행은 `project_id`가 없어 빠진다.
- `false`이거나 생략하면 기존과 같다. 다른 필터와 AND로 적용한다. boolean으로 읽을 수 없는 값(예: `abc`)은 `400 INVALID_INPUT`이다.

### 구현하면서 정한 것 (권한 분리: 학생회·자치부는 일정만, 12/3)
- 새 권한 `SCHEDULE_MANAGER`. `GET /users/me`와 관리자 API의 `role`에 이 문자열 그대로 나간다. 이름은 프런트와 확인이 필요하다.
- 할 수 있는 것: 일정 등록·수정·삭제(`POST /schedules`, `PATCH /schedules/{id}`, `DELETE /schedules/{id}`) + USER가 할 수 있는 모든 것(프로젝트·키, 내 정보, 공지 조회 등). 나이스 일정 수정·삭제는 ADMIN과 같이 `409 NEIS_SCHEDULE_NOT_EDITABLE`.
- 할 수 없는 것: 학생·교직원·급식·동아리·자습 감독·공지 등록·수정·삭제, `/admin/api-applications/**`, `/admin/api-usage-logs/**`, `/admin/users/**` → `403 FORBIDDEN`. 일정 외 API 키 조회 체인(`/students`, `/teachers`, `/clubs`, `/study-supervisors`, `/meals`, `/timetables` GET·HEAD)도 토큰만으로는 열리지 않는다(`401 INVALID_API_KEY`). 이때 토큰은 없는 것과 같아서 같이 보낸 키로 인증된다(ADMIN 토큰처럼 키를 건너뛰지 않음).
- 일정 조회(`GET`·`HEAD /schedules`, `/schedules/{id}`)는 SCHEDULE_MANAGER 토큰만으로 된다(12/4, 학생회·자치부 웹 요청). #85의 키 체인 토큰 인증을 그대로 쓰고, `JwtAuthenticationFilter`의 `scopedRoles`로 이 권한을 `SCHEDULE` 분야 경로에서만 받는다. 권한 검사도 그 경로만 `hasAnyAuthority(분야, ROLE_ADMIN, ROLE_SCHEDULE_MANAGER)`다. 급식·시간표 조회도 12/18부터 키 체인이라 SCHEDULE_MANAGER 토큰만으로는 `401 INVALID_API_KEY`다.
- 권한 변경 `PATCH /admin/users/{userId}/role` `{ "role": "USER" | "ADMIN" | "SCHEDULE_MANAGER" }` → `200 { id, username, name, email, role }`. ADMIN 전용.
  - 정의되지 않은 값(대소문자 다름, 숫자 순번 포함)·누락·null은 `400 INVALID_INPUT`. Jackson 기본값은 숫자를 enum 순번으로 받아 `1`이 ADMIN이 되므로 `Role`의 `@JsonCreator`로 이름만 받는다.
  - 없는 사용자는 새 코드 `404 TARGET_USER_NOT_FOUND`("존재하지 않는 사용자입니다."). 기존 `USER_NOT_FOUND`는 메시지가 "가입되지 않은 이메일입니다."로 비밀번호 재설정용이라 재사용하지 않았다.
  - 자기 자신은 바꿀 수 없다(`400 CANNOT_CHANGE_OWN_ROLE`). 요청한 ADMIN은 항상 남으므로 마지막 관리자가 스스로 내려가 관리자가 0명이 되는 일이 없다.
  - 요청자와 대상 행을 id 순서로 잠그고 요청자의 DB 권한이 ADMIN인지 다시 본다(아니면 `403 FORBIDDEN`). 강등된 관리자의 토큰이 남은 1시간 동안 권한을 다시 바꾸는 것과, 두 관리자가 서로를 동시에 강등해 0명이 되는 것을 막는다.
  - 바뀐 사용자의 이미 발급된 액세스 토큰은 만료(1시간)까지 이전 권한이다. 재로그인·재발급하면 새 권한이 들어간다.
- 사용자 목록 `GET /admin/users?page=&size=`(PageResponse, id 오름차순, page 0~21474836, size 1~100). ADMIN 전용. 권한을 바꿀 대상을 찾는 용도라 검색 조건은 두지 않았다.
- 관리자 사용자 API는 `/admin/api-usage-logs`처럼 사용 기록에 남기지 않는다(`ApiUsageLogCapture`의 업무 관리자 경로에 넣지 않음).
- DB: `users.role`은 MySQL enum이라 `docs/schema/migrations/2026-12-04-schedule-manager-role.sql`을 배포 전에 적용한다.

### 구현하면서 정한 것 (일괄 등록: 학생·교직원·급식·자습 감독)
- 프런트 요청. 엑셀 등에서 옮긴 데이터를 한 번에 넣는 용도다. `POST /students/bulk`, `/teachers/bulk`, `/meals/bulk`, `/study-supervisors/bulk`. ADMIN 전용(`SecurityConfig`에 경로를 따로 적었다. 빠뜨리면 `anyRequest authenticated`로 떨어져 USER도 호출된다).
- 요청 `{ "items": [ 단건 등록 요청과 같은 객체, ... ] }`. `items`는 1~500개. 각 항목은 단건 등록과 같은 DTO·검증을 쓰고, 항목마다 단건 등록 UseCase를 그대로 호출한다(규칙을 복제하지 않음).
- 응답 `201 { "ids": [등록된 id, 요청 순서대로] }`. 단건 등록은 `Location` 헤더 하나를 주지만 여러 개는 헤더로 줄 수 없어 본문에 id 목록을 준다.
- 전부 아니면 전무: 트랜잭션 하나로 처리해 한 항목이라도 실패하면 앞에서 저장한 항목도 되돌린다.
- 에러 코드는 단건 등록과 같고, 메시지에 실패한 항목 순서(0부터)를 붙인다.
  - 검증 오류: `400 INVALID_INPUT`, `items[3].name: ...`(Bean Validation 필드 경로).
  - 그 밖의 에러(`INVALID_STUDENT_NUMBER`, `STUDENT_NUMBER_ALREADY_EXISTS`, `TEACHER_NOT_FOUND` 등): `items[3]: 이미 사용 중인 학번입니다.` 이를 위해 `XquareException`에 메시지를 둘 수 있게 했다(기본은 에러 코드 메시지라 기존 응답은 그대로).
  - JSON을 읽지 못한 경우(타입 오류, 필수 값 누락으로 Jackson이 실패)는 순서 없이 `요청 값이 올바르지 않습니다.`다.
- 중복: 학번(학생), 날짜(급식·자습 감독)가 DB나 요청 안의 다른 항목과 겹치면 단건 등록과 같은 409(`STUDENT_NUMBER_ALREADY_EXISTS`, `MEAL_ALREADY_EXISTS`, `SUPERVISION_ALREADY_EXISTS`). 요청 안의 중복은 DB에 쓰기 전에 검사하고 뒤에 나온 항목의 순서를 붙인다. 급식은 '급식 없음' 표시를 새 메뉴로 바꾸는 규칙 때문에, 이 검사가 없으면 같은 날짜가 두 번 올 때 앞 항목을 덮어쓴다. 교직원은 겹치면 안 되는 값이 없다.
- 급식의 DB '급식 없음' 표시는 단건 등록처럼 새 급식으로 바뀐다(그 행의 id가 `ids`에 들어간다).
