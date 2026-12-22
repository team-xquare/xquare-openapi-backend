# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 사용자 지침

- 테스트 기법에 관한 내용입니다. 
  - 기능당 테스트 필수.
  - 테스트에 대한 뮤테이션 테스트도 진행 필수.
  - 뮤테이션 생존시 그것에 대한 보고 후 해결 작업 진행
  - 기능 테스트는 루프를 이용하여 최대 5회 최소 3회 시행해주세요.
  - 뮤테이션 테스트(pitest)는 전체 대상으로 기능당 1회만 시행해주세요. 생존 뮤턴트는 보고하고, 아래 "명령어"의 등가 뮤턴트 목록에 해당하면(`javap`로 확인) 근거를 적고 끝냅니다. 아니면 테스트를 보강한 뒤 보강한 클래스만 대상으로 pitest를 다시 돌려(`-PpitTargets=...`) KILLED를 확인합니다.
- /docs을 기반으로 작업해주세요.   
API 스펙이 있습니다.



## 소통 

- 대화와 코드 주석은 한국어, 커밋 메시지는 영어로 쓴다. 
-  결론을 먼저 말하고, 이유와 상세 설명은 그 뒤에 쓴다. 
- 설계 판단(패턴 선택, 구조, 트레이드오프)이 들어간 작업은 왜 그렇게 했는지, 검토한 대안과 비교해 설명한다. 단순 수정은 짧게 보고한다. 
- 모르는 것은 "모른다", 확인하지 못한 것은 "확인 못 함"이라고 쓴다. 추측을 사실처럼 쓰지 않는다. 
- 라이브러리 API, 설정 키, 버전별 동작은 추측하지 않고 공식 문서나 소스 코드(의존성 소스 포함)로 확인한다.
- 작업 내용 마지막 정리 할때 두괄식 사용해주세요.



## 명령어

- 전체 테스트: `./gradlew test`
- 테스트 하나: `./gradlew test --tests 'app.xquare.xquareopenapi.domain.auth.SignupTest'`
  - 메서드 이름이 한글 백틱 이름이라 메서드 단위는 와일드카드로 고른다: `--tests '*SignupTest.가입하면*'`
- Gradle이 테스트 결과를 캐시한다. 코드 변경 없이 환경만 바뀌었으면(예: Docker를 켬) `--rerun`을 붙여야 다시 실행된다.
- 뮤테이션 테스트: `./gradlew pitest` → 리포트는 `build/reports/pitest/index.html`
  - 일부 클래스만: `./gradlew pitest -PpitTargets='app.xquare.xquareopenapi.domain.meal.*'` (쉼표로 여러 개). 기본값은 `domain.*`, `global.*` 전체.
  - 동시 실행 수: `-PpitThreads=2` (기본 4). 미니언 JVM 하나가 수백 MB를 쓰므로 메모리가 작은 머신에서는 줄인다.
  - `avoidCallsTo = kotlin.jvm.internal, org.slf4j`: Kotlin 컴파일러가 넣는 null 체크와 로그 호출을 지우는 뮤턴트는 동작이 바뀌지 않으므로 제외한다. 이 값을 지정하면 PIT의 기본 제외 목록(로깅 라이브러리)이 덮어써지므로, 로깅 라이브러리도 직접 넣어야 한다.
  - `mutators = ALL, -EXPERIMENTAL_MEMBER_VARIABLE`: 가장 넓은 뮤테이터 그룹을 쓰되 생성자 필드 대입 제거만 뺀다. Spring 빈은 캐시된 컨텍스트에서 한 번만 생성되므로 바뀐 생성자가 실행되지 않아 가짜 생존자만 생긴다.
  - Kotlin 컴파일러가 만든 바이트코드에서 나오는 등가 뮤턴트(테스트로 죽일 수 없음):
    - 인라인 함수(`apply`, `firstOrNull` 등)의 마커 변수(`$i$f$...`, `$i$a$...`)를 0→1로 바꾸는 뮤턴트
    - 기본 인자 비트마스크를 +1 하는 뮤턴트. 기본값이 없는 첫 번째 인자의 비트가 켜질 뿐이다.
    - null이 될 수 없는 프로퍼티에 `a?.b ?: c`를 쓸 때 생기는 두 번째 null 검사를 바꾸는 뮤턴트
    - vararg 배열 크기를 +1 하는 뮤턴트(`redisTemplate.execute(script, keys, *args)`). 끝에 null 칸이 하나 생길 뿐이고, Lua 스크립트는 정해진 `KEYS`/`ARGV` 인덱스만 읽는다.
    - Lua가 항상 정수를 돌려주는데 `execute(...) == 1L`의 nullable `Long` null 검사를 바꾸는 뮤턴트(`RedisRefreshTokenRepository.replace`)
    - 생존자로 나오면 `javap -c -l -p`로 해당 줄의 바이트코드를 보고 위 경우인지 확인한다. 핵심 로직에서는 `if (a != null) a.b else c`처럼 써서 피했다(`LoginUseCase`, `SignupUseCase.save`).
  - `timeoutConstInMillis = 30000`: Testcontainers 테스트가 뮤턴트를 처음 돌릴 때 컨테이너를 띄우느라 기본 제한 시간을 넘겨 TIMED_OUT이 난다. 30초로 늘려도 가끔 남는다. TIMED_OUT·RUN_ERROR가 나오면 해당 클래스만 대상으로 다시 돌려(`-PpitTargets=...`) KILLED로 나오면 환경 문제로 본다.
  - `config` 패키지는 대상에서 뺐다. Spring 컨텍스트가 뜰 때 한 번만 실행되고 PIT은 캐시된 컨텍스트를 재사용해서, 바뀐 코드가 실행되지 않아 가짜 생존자만 생긴다. 생성자에서 한 번만 도는 코드도 같은 이유로 Spring 테스트로는 못 잡으니 단위 테스트(`JwtProviderTest`처럼)로 검증한다.
- `RedisAuthRepositoriesTest`와 `ReissueConcurrencyTest`는 Redis를, `UserUniqueConstraintMySqlTest`, `StudentRepositoryMySqlTest`, `ApiProjectRepositoryMySqlTest`, `ApiProjectFieldSchemaMySqlTest`, `ProjectApplyMySqlConcurrencyTest`, `ProjectManageMySqlConcurrencyTest`, `DecideApiApplicationMySqlConcurrencyTest`, `ApiUsageLogMySqlTest`는 MySQL을 Testcontainers로 띄운다(총 10개). Docker가 꺼져 있으면 실패하지 않고 건너뛰므로 Docker가 없는 로컬에서는 돌지 않고, CI에서만 실제로 돈다.
- `ReissueConcurrencyTest`는 실제 HTTP 서버에 같은 리프레시 토큰으로 8개 요청을 동시에 보내는 검증을 3회 반복한다. 성공 1개·401 응답 7개, Redis에 저장된 토큰과 성공 응답의 일치, 새 토큰의 재발급과 이전 토큰 재사용 거부를 확인한다. 테스트 종료 시 컨텍스트를 닫으므로 H2 DB 이름도 다른 테스트와 분리한다.
- `@MockitoSpyBean`으로 감싼 Spring Data 저장소는 JDK 프록시라 진짜 스파이가 아니라 위임 목이다. `doAnswer` 안에서 `callRealMethod()`는 실패하므로 `mockingDetails(목).mockCreationSettings.defaultAnswer.answer(invocation)`로 실제 동작을 부른다.

## 로컬 실행에 필요한 환경변수

`MAIL_USERNAME`(메일을 보낼 구글 계정 주소), `MAIL_PASSWORD`(그 계정의 앱 비밀번호. 계정 비밀번호가 아님), `MAIL_FROM`(예: `XQUARE <계정 주소>`. 주소는 `MAIL_USERNAME`과 같거나 그 계정에 등록한 별칭). 셋 중 하나라도 비어 있으면 기동은 가능하나 메일 발송 실패.
`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `JWT_SECRET`(32바이트 이상이어야 하고, 짧으면 앱이 뜨지 않음).
`CORS_ALLOWED_ORIGINS`는 쉼표로 구분한 허용 origin 목록이다(예: `http://localhost:3000,https://example.com`). 비워 두면 브라우저의 다른 origin 요청이 모두 막힌다.
`CLUB_LOGO_STORAGE_PATH`는 동아리 로고 파일 디렉터리다(기본 `./data/club-logos`, 컨테이너에서는 `compose.yml`의 볼륨 경로). 테스트는 임시 디렉터리를 쓴다.
`JPA_DDL_AUTO`는 기본값이 `validate`다. 마이그레이션 도구가 없으므로 빈 DB에서는 테이블이 먼저 있어야 한다.
나이스 급식 동기화: `NEIS_API_KEY`(없으면 동기화를 건너뛰고 경고 로그만 남김), `NEIS_OFFICE_CODE`(기본 `G10`), `NEIS_SCHOOL_CODE`(기본 `7430310`, 대덕소프트웨어마이스터고), `NEIS_MEAL_SYNC_CRON`(기본 `0 0 4 * * *`, 서울 시간, `-`이면 끔). 학사일정 동기화는 같은 키·학교 코드를 쓰고 `NEIS_SCHEDULE_SYNC_CRON`(기본 `0 10 4 * * *`)만 따로 둔다.

`src/test/resources/application.yaml`은 main 설정을 덮는 게 아니라 통째로 대신한다(H2, 테스트용 JWT secret). 새 설정 키를 추가하면 두 파일 모두에 넣는다.

## 명세

요구사항은 노션 "xquare open API" 페이지에 있다. 그 안에 "기능 명세서"와 "API 명세서" 두 데이터베이스가 있다. 둘이 다를 때는 **API 명세서**를 따른다. 예를 들어 회원가입은 `/api/v1/auth/register`가 아니라 `/auth/signup`이고, 기본 권한은 `MEMBER`가 아니라 `USER`다.

## 구조와 규칙

- 패키지 구성: 기능별 `domain/<기능>/{presentation, usecase, repository}`, 공통 기능은 `global/{error, jwt}`, Spring 설정은 `config/`.
  - 비즈니스 로직은 API 하나당 UseCase 클래스 하나(`SignupUseCase.execute`)로 나눈다. OpenAPI 특성상 기능이 계속 늘어나서 서비스 하나에 몰리지 않게 하려는 것이다(PR #3 리뷰).
- 에러 처리: `XquareException(ErrorCode.X)`를 던지면 `GlobalExceptionHandler`가 `{ "code", "message" }` 응답으로 바꾼다. 새 에러는 명세의 에러 코드 이름 그대로 `ErrorCode`에 추가한다. 일반 입력 검증 실패와 JSON 파싱 실패는 `400 INVALID_INPUT`이다. OTP 발송·검증의 이메일 형식 오류(빈 문자열 포함)는 `400 INVALID_EMAIL_FORMAT`이다. Redis·DB 장애(`DataAccessException`)는 `500 INTERNAL_SERVER_ERROR`로 응답한다. 어느 제약인지 구분하지 못한 무결성 위반도 여기에 걸려 같은 500이 된다.
- 보안: `SecurityConfig`는 `POST /auth/signup`, `/auth/login`, `/auth/reissue`, `/auth/password/reset`, `/auth/email/otp`, `/auth/email/otp/verify`, 공개 조회 `GET`·`HEAD` `/clubs/*/logo`와 Swagger 경로(`GET /swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**`) 외의 모든 요청에 인증을 요구한다. 공개 엔드포인트를 새로 만들면 여기에 `permitAll`을 추가해야 하고, 빠뜨리면 토큰 없는 요청이 `401 INVALID_TOKEN`이 된다. `ERROR` 디스패치(`/error` 포워드)도 허용해 둬야 한다. 막으면 415·500 같은 원래 응답이 모두 401로 바뀐다. MockMvc는 이 포워드를 흉내 내지 않으므로 `ErrorDispatchTest`처럼 실제 서버로 확인한다. `PasswordEncoder`(BCrypt) 빈도 여기서 만든다.
- 인증: `JwtAuthenticationFilter`가 `Authorization: Bearer {accessToken}`을 검증해 principal=userId, 권한=`ROLE_{Role}`로 인증한다. 토큰이 없거나 유효하지 않으면 인증하지 않고 넘기고, 인증이 필요한 경로면 `SecurityErrorResponder`가 `401 INVALID_TOKEN`, 권한이 부족하면 `403 FORBIDDEN`으로 응답한다. 이 둘은 Security 필터에서 막히므로 `GlobalExceptionHandler`를 거치지 않는다. 필터는 빈으로 등록하지 않는다(Spring Boot가 서블릿 필터로도 등록해 두 번 실행된다).
- API 키 인증: 조회 API(`SecurityConfig.API_KEY_READ_PATHS` 전체: `/students`, `/students/*`, `/teachers`, `/teachers/*`, `/clubs`, `/clubs/*`, `/study-supervisors`, `/study-supervisors/day`, `/schedules/**`, `/meals`, `/meals/*`, `/timetables`의 `GET`·`HEAD`)는 `SecurityConfig.apiKeySecurityFilterChain`(`@Order(1)`)이 먼저 가져가 `X-API-Key`나 ADMIN 액세스 토큰(관리자 웹용, 분야와 상관없이 통과)으로 인증한다. 이 체인의 `JwtAuthenticationFilter`는 `setOf(Role.ADMIN)`으로 만들어 ADMIN 토큰만 인증하고(예외: `SecurityConfig.JWT_READ_SCOPED_ROLES`의 `SCHEDULE_MANAGER`는 `scopedRoles`로 `SCHEDULE` 분야 경로(`/schedules/**`)에서만 인증, 다른 경로에서는 토큰이 없는 것과 같아 같이 보낸 키로 인증됨), USER·잘못된 토큰만 보내면 키가 없는 것과 같은 `401 INVALID_API_KEY`다. 토큰 필터가 키 필터보다 먼저 돌고, 이미 인증됐으면 키 필터는 키를 보지 않는다(ADMIN 토큰 우선, 사용 기록엔 관리자 user_id만 남음). 반대로 JWT 체인에는 키 필터가 없어서 키로는 등록·수정·삭제를 못 한다. 필터는 키가 신청한 분야마다 `ApiKeyField.authority`(`API_KEY_FIELD_STUDENT` 등) 권한을 주고, 체인이 경로별로 그 권한을 검사해 없으면 `403 API_KEY_FIELD_FORBIDDEN`이다. 조회 API를 새로 만들면 `SecurityConfig.API_KEY_READ_PATHS`에 `경로 to 분야`를 한 줄 넣는다. 빠뜨리면 JWT 체인으로 가서 토큰으로 조회된다. `ApiKeyReadEndpointCoverageTest`가 GET 매핑을 전부 훑어서, 이 목록에도 예외 목록(`/error`, Swagger 등)에도 없는 경로가 있으면 실패한다. 키 없이 여는 GET(예: 동아리 로고)은 그 테스트의 예외 목록에 넣는다. 매처가 GET·HEAD만 잡으므로 같은 경로의 등록·수정·삭제(`POST /meals`, `PATCH`·`DELETE /meals/*` 등)는 JWT 체인의 ADMIN 규칙으로 간다. Swagger 문서도 이 목록을 읽어 해당 GET에만 `X-API-Key` 인증(`apiKeyAuth`)을 붙인다. Spring MVC는 GET 매핑에 HEAD도 자동으로 응답하므로 매처는 GET과 HEAD를 함께 만든다.
- CORS: `SecurityConfig`의 `cors { }`가 `corsConfigurationSource` 빈을 쓴다. 설정 값은 `global/cors/CorsProperties`에 있고, 허용 메서드는 GET/HEAD/POST/PUT/PATCH/DELETE, 허용 헤더는 `Authorization`/`Content-Type`/`X-API-Key`다. 토큰을 헤더로 주고받으므로 credentials(쿠키)는 허용하지 않는다. preflight는 인증 검사보다 먼저 처리돼서 토큰 없이 통과한다.
- 공개(ALL) API: `GET`·`HEAD` `/clubs/*/logo`(동아리 로고 이미지, `<img src>`가 헤더를 못 보내서)만 `permitAll`이다. 공개(`PUBLIC`) 단계 분야인 급식(`MEAL`)·시간표(`TIMETABLE`) 조회도 12/18부터 다른 조회처럼 그 분야가 승인된 키(또는 ADMIN 토큰)로만 연다(신청은 이메일 인증 없이 즉시 승인). 키 체인의 `/clubs/*`는 한 세그먼트만 맞으므로 `/clubs/{id}/logo`를 가져가지 않는다. 공개 조회를 새로 열면 `ApiUsageLogConfig.PUBLIC_READ_PATHS`에도 넣는다. 유효하지 않은 토큰을 보내도 필터가 인증 없이 넘기므로 401 없이 200이다.
- 권한: `/students`, `/teachers` 등록·수정·삭제, 일괄 등록(`POST /students/bulk`, `/teachers/bulk`, `/meals/bulk`, `/study-supervisors/bulk`. `/*` 패턴이 POST를 덮지 않으므로 경로를 따로 적는다)과 관리자 활용신청 목록·상세(`/admin/api-applications/**`, `/admin/api-usage-logs`, `/admin/api-usage-logs/*`, 메서드 없이 걸어 HEAD도 막음)처럼 ADMIN 전용 API는 `SecurityConfig`에 `hasRole(ADMIN)`으로 메서드와 경로를 적는다. 나머지는 `authenticated`라서 USER·SCHEDULE_MANAGER·ADMIN 모두 통과한다(조회 API는 위의 API 키 체인이 먼저 가져간다). 첫 ADMIN은 DB에서 `users.role`을 직접 바꾸고, 그 뒤로는 `PATCH /admin/users/{userId}/role`(ADMIN 전용, 자기 권한은 못 바꿈)로 바꾼다.
  - `SCHEDULE_MANAGER`(학생회·자치부)는 일정 등록·수정·삭제(`POST /schedules`, `PATCH`·`DELETE /schedules/*`, `hasAnyRole(ADMIN, SCHEDULE_MANAGER)`)만 ADMIN과 같고 나머지는 USER와 같다. 새 ADMIN 전용 API는 `hasRole(ADMIN)`으로 적으면 이 권한은 자동으로 403이다. Role 값을 더하면 `users.role` MySQL enum도 ALTER로 맞춘다(`docs/schema/users.sql`).
  - 권한은 액세스 토큰의 `role`로 판단하므로 권한을 바꿔도 이미 발급된 액세스 토큰은 만료(1시간)까지 이전 권한이다. 권한 변경 API만 요청자의 DB 권한을 잠금과 함께 다시 확인한다(`ChangeUserRoleUseCase`).
- 수정 API(PATCH)는 등록과 같은 요청 DTO로 모든 필드를 받아 통째로 바꾼다(`StudentRequest`, `TeacherRequest`). 그래서 교직원의 nullable 필드(`grade`, `classNum`)를 null로 보내면 값을 지운다.
- 목록 조회는 `@ModelAttribute` 검색 DTO로 받는다. `page`(0 이상)·`size`(1~100)는 Bean Validation으로 검사하고, 응답은 `global/dto/PageResponse`. 쿼리 값의 타입이 틀리면 `GlobalExceptionHandler`가 `형식이 올바르지 않습니다.`로 바꿔 400을 준다.
  - 부분 일치 검색은 `like concat('%', :x, '%') escape '!'`로 쓰고, 값은 `escapeLike()`(`global/jpa`)를 거쳐 넘긴다. 그래야 입력의 `%`·`_`가 글자 그대로 찾아진다. MySQL은 문자열 안의 `\`를 이스케이프로 읽으므로 이스케이프 문자로 쓰지 않는다.
  - 쿼리에서 산술에 쓰는 검색 값(학생 `grade * 1000` 등)은 DTO에서 범위를 막는다. 막지 않으면 큰 값에서 넘쳐 500이 난다.
- 삭제는 조회 후 `delete(entity)`가 아니라 `@Modifying` JPQL delete로 지우고, 지운 행 수가 0이면 404를 던진다. 조회 후 삭제하면 동시 삭제 때 늦은 쪽이 커밋하며 0행 삭제로 500이 난다(`DeleteStudentConcurrencyTest`).
- `meals`의 unique 제약 이름 `uk_meals_meal_date`도 같은 방식으로 409(`MEAL_ALREADY_EXISTS`)로 바꾸는 데 쓴다.
- `students`의 unique 제약 이름 `uk_students_student_number`도 계약이다. 동시 등록·수정으로 중복 검사를 통과한 요청이 제약에 걸리면 이 이름으로 구분해 409로 바꾼다(`DataIntegrityViolationException.violates`).
- 나이스 급식 동기화(`domain/meal/neis`): `NeisMealSyncScheduler`가 cron마다 이번 달·다음 달을 `NeisMealClient`(RestClient, `config/NeisConfig`의 `neisRestClient`)로 가져와 `SyncNeisMealsUseCase`로 저장한다. `Meal.editedByAdmin`이 true(관리자가 등록·수정)인 날짜는 덮어쓰지 않는다. 동기화는 `findAllByDateIn`으로 행을 잠그고 읽어 관리자 수정과 겹쳐도 관리자 수정을 지우지 않는다.
- 급식 '급식 없음' 표시: 급식 삭제 API가 없어서 세 끼가 모두 빈 행(`Meal.isNoMeal`, `editedByAdmin = true`)을 '급식 없음' 표시로 쓴다. 조회 API에서 빼고(단건 404), 등록·날짜 이동에서는 없는 급식으로 본다. 수정으로 날짜를 옮기면 원래 날짜에 표시를 남긴다. 급식 조회 쿼리를 새로 만들면 표시를 빼야 한다. 등록이 표시를 새 메뉴로 고치거나 날짜 이동이 표시를 지울 때는 `findIdByDate`로 id만 읽고 `findByIdForUpdate`로 잠근 뒤 다시 읽는다. 잠그지 않으면 같은 날짜의 등록·수정이 겹칠 때 먼저 쓴 급식이 에러 없이 사라진다(`CreateMealConcurrencyTest`, `UpdateMealConcurrencyTest`).
  - 테스트는 실제 나이스를 부르지 않는다. `MockRestServiceServer.bindTo(RestClient.builder())`로 만든 RestClient를 넣어 클라이언트·스케줄러를 직접 만든다(`NeisMealClientTest`, `NeisMealSyncTest`). 테스트 설정은 `neis.meal-sync-cron: "-"`로 스케줄을 끈다.
  - "이번 달" 같은 날짜 계산은 `Clock` 빈(`config/ClockConfig`, Asia/Seoul)을 주입받아 한다. 테스트는 `Clock.fixed`를 넣는다.
- 일정(`domain/schedule`): 나이스 일정과 학교 일정을 `schedules` 한 테이블에 두고 `source`(`NEIS`/`SCHOOL`)로 구분한다. 나이스 일정의 수정·삭제는 `409 NEIS_SCHEDULE_NOT_EDITABLE`. `NeisScheduleSyncScheduler`가 이번 달·다음 달 학사일정을 가져와 `SyncNeisSchedulesUseCase`가 (날짜, 제목)으로 맞춘다. `NEIS` 행만 만들고 바꾸고 지우며(응답에 없는 행은 삭제), `SCHOOL` 행은 읽지 않는다. 나이스 공통 설정(`NeisProperties`, `NeisApiException`, `neisRestClient`)은 `domain/meal/neis`·`config/NeisConfig`의 것을 그대로 쓴다.
- 시간표(`domain/timetable`): `GET /timetables`는 DB 없이 `NeisTimetableClient`로 나이스 `hisTimetable`을 가져와 `GetTimetableUseCase`가 (학년, 반, 주)별로 10분 메모리 캐시한다. 나이스 실패는 `502 TIMETABLE_UNAVAILABLE`이고 캐시하지 않는다. 캐시가 스프링 빈에 남으므로 MockMvc 테스트(`TimetableTest`)는 테스트마다 다른 학급·주를 쓴다.
- Redis 저장소는 인터페이스(`EmailVerifiedTokenRepository`, `RefreshTokenRepository`) 뒤에 둔다. 인증 API 테스트(`SignupTest`, `LoginTest`, `ReissueTest`)는 `FakeAuthRepositories`를 `@Import`해 `@Primary` 가짜 구현으로 바꿔 끼워서 Redis 없이 돈다. 저장소 인터페이스에 메서드를 추가하면 가짜 구현에도 넣는다.
- Redis 키 형식은 다른 기능과 맞춰야 하는 계약이다:
  - `email_otp:{email}` → 6자리 OTP. TTL 300초이며 재발송은 덮어쓴다. 검증은 Lua 스크립트로 비교·삭제를 원자적으로 수행한다. 발송 실패 시 저장값이 해당 발송의 OTP와 같을 때만 Lua(`DELETE_SCRIPT`)로 OTP 키만 삭제하고 삭제 실패는 로그만 남긴다. 쿨다운·발송 횟수·오입력 횟수는 되돌리지 않는다.
  - `email_otp_attempts:{email}` → OTP 불일치 횟수. 검증 Lua에서 증가시키며 TTL은 OTP의 남은 PTTL이 아니라 `attemptWindow`(기본 1시간) 고정 창이고 첫 오입력부터 센다. 재발송해도 지우지 않는다. 5회 불일치하면 OTP만 폐기하고(5번째는 OTP_MISMATCH, 이후는 OTP_NOT_FOUND), 창이 끝날 때까지 발송을 `429 OTP_ATTEMPTS_EXCEEDED`로 막는다. 성공하면 OTP와 횟수 키를 함께 지운다.
  - `email_otp_cooldown:{email}`(60초), `email_otp_send_count:{email}`(1시간 5회), `email_otp_ip_send_count:{ip}`(1시간 30회) → 발송 제한. 제한에 걸리면 429 + Retry-After다. 제한 확인·증가·저장은 `SAVE_SCRIPT` 한 번으로 원자적으로 처리한다.
  - `email_verified_token:{token}` → 이메일. 이메일 OTP 인증 API가 TTL 600초로 저장하고, 회원가입과 API 키 활용신청·재발급은 읽고 커밋 뒤에 지우고, 비밀번호 재설정은 `consume`(GETDEL)으로 커밋 전에 원자적으로 소비한다(용도 구분 없음).
  - `refresh_token:{userId}` → 리프레시 토큰. TTL은 `jwt.refresh-expiration`. 사용자당 하나라 다시 로그인하면 이전 토큰은 폐기된다(사용자가 정함). 재발급은 저장값이 요청 토큰과 같을 때만 Lua 스크립트로 한 번에 바꾼다(`replace`). GET과 SET을 따로 하면 동시 재발급이나 그 사이의 재로그인 때 폐기된 토큰이 새 토큰을 덮어쓴다. 비밀번호 재설정은 커밋 전에 이 키를 지운다. 로그아웃(`POST /auth/logout`)도 이 키만 지우며(없어도 200), 액세스 토큰은 블랙리스트가 없어 만료까지 유효하다.
- API 사용 기록(`domain/apiusage`, `global/apiusage`): `ApiUsageLogCapture`가 업무 경로의 요청 완료 시 한 행을 비동기로 남긴다. 프로젝트·사용자·키 앞 11글자·오류 코드는 요청 속성(`ApiUsageAttributes`)으로 받는다. `ApiKeyAuthenticationFilter`(프로젝트를 찾은 키만)·`JwtAuthenticationFilter`가 프로젝트·사용자·키 접두사를, `ApiUsageErrorCodeAdvice`(MVC의 `ErrorResponse` 본문)와 `SecurityErrorResponder`가 오류 코드를 남긴다. 단계(`UsageAccessLevel`)는 GET·HEAD 요청 경로로 정한다: `ApiUsageLogConfig`의 공개 경로(동아리 로고 `/clubs/*/logo`)는 `PUBLIC`, `API_KEY_READ_PATHS`는 분야 단계(급식·시간표는 `PUBLIC`). 공개 조회를 새로 열면 `ApiUsageLogConfig.PUBLIC_READ_PATHS`에도 넣는다. 열을 더하면 `docs/schema/api_usage_logs.sql`과 `docs/schema/migrations/`의 변경 스크립트를 함께 만든다(마이그레이션 도구 없음). 관리자 목록·상세(`/admin/api-usage-logs`, `/admin/api-usage-logs/*`)는 기록하지 않는다.
- API 키: 프로젝트 하나에 키 하나다(`api_projects`, 사용자당 최대 5개). 프로젝트는 이름만으로 만들고(`POST /projects`, 이메일 인증 없음), 분야별 사용 목적·구분(`FIRST`/`ADDITIONAL`)·승인 상태는 `api_project_fields`에 둔다. 키는 첫 분야 신청(`POST /projects/{id}/fields`, 이메일 인증) 때 단계와 상관없이 발급하고, 공개(`MEAL`·`TIMETABLE`, 이메일 인증 없이 신청 가능)·교내 분야는 바로 승인, 제한 분야는 관리자 승인 대기다. 승인 전 분야의 조회는 `403 API_KEY_FIELD_FORBIDDEN`. 원문은 `ApiKeySecret.generate()`로 만들어 발급·재발급 응답에서만 내려주고 DB에는 `ApiKeySecret.hash()`(SHA-256 16진수)만 저장한다. 프로젝트 만들기는 사용자 행을, 분야 신청·승인·재발급·삭제는 프로젝트 행을 `findByIdForUpdate`로 먼저 잠근다. unique 제약 이름 `uk_api_projects_user_id_name`, `uk_api_project_fields_project_id_field`도 409로 바꾸는 데 쓰는 계약이다. 테스트는 `ProjectFixtures`(`saveProject`, `saveField`, `saveApiKey`)로 프로젝트와 분야를 바로 만든다. 스키마를 바꾸면 `docs/schema/*.sql`과 함께 기존 DB용 ALTER를 `docs/schema/migrations/`에 둔다(마이그레이션 도구 없음).
- `users`의 unique 제약 이름(`uk_users_username`, `uk_users_email`)도 계약이다. 동시 가입으로 중복 검사를 통과한 요청이 제약에 걸리면, `UserUniqueConstraint`가 이 이름으로 어떤 값이 겹쳤는지 구분해 409로 바꾼다. 운영 DB의 제약 이름이 다르면 구분하지 못하고 500이 난다.
- JWT: `sub`=userId, `type`=`access`/`refresh`, 액세스 토큰에만 `role`을 넣는다. 모든 토큰에 `jti`(UUID)를 넣는다. 빼면 같은 초에 발급한 토큰이 똑같아져, 재발급 직후에도 폐기한 토큰이 통한다. `generateRefreshToken`은 토큰과 TTL을 함께 돌려주며, Redis에 저장할 때 이 TTL을 그대로 쓴다. `parseRefreshToken`은 서명 오류·만료·액세스 토큰이면 예외 대신 null을 돌려준다. 리프레시 토큰에는 발급 근거가 된 비밀번호 해시의 HMAC(`pwd`)을 넣고, 재발급은 DB의 지금 해시 지문과 다르면 거절한다(비밀번호 재설정과 동시에 진행된 로그인 차단). 그래서 `TokenIssuer.issue`에는 비밀번호를 검증할 때 읽은 `User`를 넘겨야 한다.

- 메일: `OtpMailSender` 뒤의 `SmtpOtpMailSender`가 Thymeleaf `email/otp` 템플릿을 렌더링해 구글 SMTP(`smtp.gmail.com:587`, STARTTLS 필수)로 보낸다. 접속 설정은 Spring Boot의 `spring.mail.*`, 발신인은 `mail.from`이다. 시간 제한은 접속 5초(`mail.smtp.connectiontimeout`), 응답 읽기·쓰기 각 10초(`mail.smtp.timeout`, `mail.smtp.writetimeout`)이고 단계마다 따로 적용된다. 실패는 모두 EMAIL_SEND_FAILED지만 OTP 처리는 갈린다: 접속·로그인 실패와 서버의 거절 응답은 OTP를 지우고, 메일을 보내기 시작한 뒤 응답을 못 받으면(타임아웃, 연결 끊김) 발송 여부를 알 수 없어 지우지 않는다. 서버가 접수한 뒤 연결을 닫다가 난 오류는 성공으로 본다. 테스트는 실제 메일 서버 대신 `FakeSmtpServer`(루프백)를 쓴다.

## 버전별 주의점

- Spring Boot 4이고 Jackson 3를 쓴다(`tools.jackson.*` 패키지). 테스트용 자동 설정 패키지도 옮겨졌다. 예: `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`, `org.springframework.boot.data.redis.test.autoconfigure.DataRedisTest`.
- Kotlin DTO의 Bean Validation 어노테이션은 `@field:`를 붙여야 검증이 적용된다.
- 목록 요소 검증(`List<@NotBlank String>`)은 컴파일 옵션 `-Xemit-jvm-type-annotations`가 있어야 바이트코드에 남아 동작한다(`build.gradle.kts`). 빼면 요소 검증이 조용히 사라진다(`MealTest`가 잡는다).
- Kotlin에서 non-null 파라미터로 선언한 저장소 메서드(`findIdByDate(LocalDate)`)를 Mockito로 스텁할 때 `any()`는 null을 돌려줘 NPE가 난다. `any(LocalDate::class.java) ?: LocalDate.MIN`처럼 매처 등록 후 아무 값이나 넘긴다.
- JPA 엔티티는 `build.gradle.kts`의 `allOpen` 설정으로 자동 open 처리된다. Hibernate 지연 로딩 프록시 때문에 필요하다.

## 협업

- 커밋과 PR 제목은 `feat:`/`fix:`/`chore:` 형식의 영어로 쓰고, PR 본문은 한국어로 쓴다.
- 앞 PR이 아직 머지되지 않았으면 그 브랜치 위에 쌓아서 PR을 올리고, 본문에 "#N 위에 쌓인 PR입니다"라고 적는다.
- PR은 직접 머지하지 않는다. 내가 올린 PR이 아닌 다른 PR이 있다면 서브 에이전트를 이용하여 리뷰 진행한다.
