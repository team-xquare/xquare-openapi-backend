package app.xquare.xquareopenapi.config

import app.xquare.xquareopenapi.domain.apikey.ApiKeyAuthenticationFilter
import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.cors.CorsProperties
import app.xquare.xquareopenapi.global.error.SecurityErrorResponder
import app.xquare.xquareopenapi.global.jwt.JwtAuthenticationFilter
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher
import org.springframework.security.web.util.matcher.OrRequestMatcher
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import java.time.Clock

@Configuration
class SecurityConfig {

    // 조회 API는 API 키나 ADMIN 액세스 토큰으로 인증한다(관리자 웹의 목록 조회용). USER 토큰은 키가 없는 것과 같아 401 INVALID_API_KEY다.
    // 키가 맞아도 경로의 분야(API_KEY_READ_PATHS)가 승인되지 않았으면 403 API_KEY_FIELD_FORBIDDEN이다. ADMIN 토큰은 분야와 상관없이 통과한다.
    // 유효한 ADMIN 토큰과 키가 함께 오면 토큰으로 인증하고 키는 보지 않는다.
    // SCHEDULE_MANAGER 토큰은 일정 조회(SCHEDULE 분야 경로)에서만 ADMIN 토큰처럼 받는다(JWT_READ_SCOPED_ROLES). 다른 경로에서는 USER 토큰과 같다.
    @Bean
    @Order(1)
    fun apiKeySecurityFilterChain(
        http: HttpSecurity,
        projectRepository: ApiProjectRepository,
        fieldRepository: ApiProjectFieldRepository,
        clock: Clock,
        jwtProvider: JwtProvider,
        securityErrorResponder: SecurityErrorResponder,
    ): SecurityFilterChain {
        http {
            securityMatcher(*API_KEY_READ_ENDPOINTS.map { it.first }.toTypedArray())
            csrf { disable() }
            cors { }
            formLogin { disable() }
            httpBasic { disable() }
            sessionManagement {
                sessionCreationPolicy = SessionCreationPolicy.STATELESS
            }
            authorizeHttpRequests {
                API_KEY_READ_ENDPOINTS.forEach { (matcher, field) ->
                    val scoped = JWT_READ_SCOPED_ROLES.filterValues { it == field }.keys.map { "ROLE_${it.name}" }
                    authorize(matcher, hasAnyAuthority(field.authority, ROLE_ADMIN, *scoped.toTypedArray()))
                }
            }
            exceptionHandling {
                authenticationEntryPoint = securityErrorResponder.invalidApiKey
                accessDeniedHandler = securityErrorResponder.apiKeyFieldForbidden
            }
            // 토큰 필터가 먼저 돌아 ADMIN 토큰(과 일정 조회의 SCHEDULE_MANAGER 토큰)이면 인증하고, 키 필터는 인증되지 않은 요청만 키로 인증한다.
            val scopedRoleMatchers = JWT_READ_SCOPED_ROLES.mapValues { (_, field) ->
                OrRequestMatcher(API_KEY_READ_ENDPOINTS.filter { it.second == field }.map { it.first })
            }
            addFilterBefore<UsernamePasswordAuthenticationFilter>(JwtAuthenticationFilter(jwtProvider, setOf(Role.ADMIN), scopedRoleMatchers))
            addFilterAfter<JwtAuthenticationFilter>(
                ApiKeyAuthenticationFilter(projectRepository, fieldRepository, clock),
            )
        }
        return http.build()
    }

    @Bean
    @Order(2)
    fun securityFilterChain(
        http: HttpSecurity,
        jwtProvider: JwtProvider,
        securityErrorResponder: SecurityErrorResponder,
    ): SecurityFilterChain {
        http {
            csrf { disable() }
            cors { }
            formLogin { disable() }
            httpBasic { disable() }
            sessionManagement {
                sessionCreationPolicy = SessionCreationPolicy.STATELESS
            }
            authorizeHttpRequests {
                authorize(HttpMethod.POST, "/auth/email/otp", permitAll)
                authorize(HttpMethod.POST, "/auth/email/otp/verify", permitAll)
                authorize(HttpMethod.POST, "/auth/signup", permitAll)
                authorize(HttpMethod.POST, "/auth/login", permitAll)
                authorize(HttpMethod.POST, "/auth/reissue", permitAll)
                authorize(HttpMethod.POST, "/auth/password/reset", permitAll)
                // Swagger UI와 API 문서(springdoc)
                authorize(HttpMethod.GET, "/swagger-ui.html", permitAll)
                authorize(HttpMethod.GET, "/swagger-ui/**", permitAll)
                authorize(HttpMethod.GET, "/v3/api-docs/**", permitAll)
                // 급식 조회는 공개(ALL)다. 토큰이 없거나 유효하지 않아도 401 없이 조회된다.
                authorize(HttpMethod.GET, "/meals", permitAll)
                authorize(HttpMethod.GET, "/meals/*", permitAll)
                // 시간표 조회도 공개(PUBLIC) 단계라 키·토큰 없이 연다.
                authorize(HttpMethod.GET, "/timetables", permitAll)
                // 동아리 로고 이미지는 <img src>로 불러야 해서 키·토큰 없이 연다. 키 체인의 "/clubs/*"는 한 세그먼트만 맞아서 이 경로를 가져가지 않는다.
                authorize(HttpMethod.GET, "/clubs/*/logo", permitAll)
                // Spring MVC가 GET 매핑에 자동으로 붙이는 HEAD도 공개 GET과 같이 연다.
                authorize(HttpMethod.HEAD, "/meals", permitAll)
                authorize(HttpMethod.HEAD, "/meals/*", permitAll)
                authorize(HttpMethod.HEAD, "/timetables", permitAll)
                authorize(HttpMethod.HEAD, "/clubs/*/logo", permitAll)
                // 처리되지 않은 오류는 /error로 포워드된다. 이걸 막으면 415·500 같은 원래 응답이 전부 401로 바뀐다.
                authorize(DispatcherTypeRequestMatcher(DispatcherType.ERROR), permitAll)
                authorize(HttpMethod.POST, "/students", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/students/bulk", hasRole(ADMIN))
                authorize(HttpMethod.PATCH, "/students/*", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/students/*", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/teachers", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/teachers/bulk", hasRole(ADMIN))
                authorize(HttpMethod.PATCH, "/teachers/*", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/teachers/*", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/meals", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/meals/bulk", hasRole(ADMIN))
                authorize(HttpMethod.PATCH, "/meals/*", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/meals/*", hasRole(ADMIN))
                // 일정 등록·수정·삭제는 학생회·자치부(SCHEDULE_MANAGER)도 할 수 있다. 다른 관리자 API는 ADMIN만이다.
                authorize(HttpMethod.POST, "/schedules", hasAnyRole(ADMIN, SCHEDULE_MANAGER))
                authorize(HttpMethod.PATCH, "/schedules/*", hasAnyRole(ADMIN, SCHEDULE_MANAGER))
                authorize(HttpMethod.DELETE, "/schedules/*", hasAnyRole(ADMIN, SCHEDULE_MANAGER))
                authorize(HttpMethod.POST, "/clubs", hasRole(ADMIN))
                authorize(HttpMethod.PATCH, "/clubs/*", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/clubs/*", hasRole(ADMIN))
                authorize(HttpMethod.PUT, "/clubs/*/logo", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/clubs/*/logo", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/study-supervisors", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/study-supervisors/bulk", hasRole(ADMIN))
                authorize(HttpMethod.PATCH, "/study-supervisors/*", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/study-supervisors/*", hasRole(ADMIN))
                authorize(HttpMethod.POST, "/notices", hasRole(ADMIN))
                authorize(HttpMethod.PATCH, "/notices/*", hasRole(ADMIN))
                authorize(HttpMethod.DELETE, "/notices/*", hasRole(ADMIN))
                // 메서드를 한정하지 않아 Spring MVC가 GET에 붙이는 HEAD도 관리자만 호출한다.
                authorize("/admin/api-usage-logs", hasRole(ADMIN))
                // 사용 기록 상세. 메서드를 한정하지 않아 HEAD도 관리자만 호출한다.
                authorize("/admin/api-usage-logs/*", hasRole(ADMIN))
                // 관리자 분야 신청 목록·상세·승인·반려
                authorize("/admin/api-applications/**", hasRole(ADMIN))
                // 사용자 목록·권한 변경. /admin/users/** 는 /admin/users 자체도 잡는다.
                authorize("/admin/users/**", hasRole(ADMIN))
                // 위에 따로 적지 않은 /admin 아래 API도 규칙 없이 USER에게 열리지 않도록 관리자만 호출한다.
                authorize("/admin/**", hasRole(ADMIN))
                // 나머지는 로그인만 하면 된다(USER, ADMIN, SCHEDULE_MANAGER). 조회 API는 위의 API 키 체인이 먼저 가져간다.
                authorize(anyRequest, authenticated)
            }
            exceptionHandling {
                authenticationEntryPoint = securityErrorResponder
                accessDeniedHandler = securityErrorResponder
            }
            // 빈으로 등록하면 Spring Boot가 서블릿 필터로도 등록해 Security 밖에서 한 번 더 실행되므로 직접 만들어 넣는다.
            addFilterBefore<UsernamePasswordAuthenticationFilter>(JwtAuthenticationFilter(jwtProvider))
        }
        return http.build()
    }

    // cors { }가 이 빈을 찾아 쓴다. preflight는 인증 검사보다 먼저 처리된다.
    @Bean
    fun corsConfigurationSource(corsProperties: CorsProperties): CorsConfigurationSource =
        UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/**", corsProperties.toCorsConfiguration())
        }

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    companion object {
        private val ADMIN = Role.ADMIN.name
        private val ROLE_ADMIN = "ROLE_$ADMIN"

        // API 키로만 여는 조회 경로와 그 경로를 열 수 있는 분야. SwaggerConfig도 이 목록으로 문서의 인증 방식을 정한다.
        // 조회 API가 새로 생기면 한 줄씩 넣는다. 공개 단계(급식·시간표)는 여기에 넣지 않고 아래 JWT 체인에서 permitAll로 연다.
        val API_KEY_READ_PATHS: Map<String, ApiKeyField> = linkedMapOf(
            "/students" to ApiKeyField.STUDENT,
            "/students/*" to ApiKeyField.STUDENT,
            "/teachers" to ApiKeyField.TEACHER,
            "/teachers/*" to ApiKeyField.TEACHER,
            "/clubs" to ApiKeyField.CLUB,
            "/clubs/*" to ApiKeyField.CLUB,
            "/study-supervisors" to ApiKeyField.STUDY_SUPERVISOR,
            "/study-supervisors/day" to ApiKeyField.STUDY_SUPERVISOR,
            // 일정 조회 API가 더 생겨도(목록 등) 같은 분야로 열리도록 하위 경로를 모두 잡는다.
            "/schedules/**" to ApiKeyField.SCHEDULE,
        )

        // Spring MVC는 GET 매핑에 HEAD도 자동으로 응답하므로 HEAD도 같이 잡는다. 빠지면 토큰만으로 존재 여부가 드러난다.
        private val API_KEY_READ_ENDPOINTS: List<Pair<RequestMatcher, ApiKeyField>> = API_KEY_READ_PATHS
            .flatMap { (path, field) ->
                listOf(HttpMethod.GET, HttpMethod.HEAD).map { PathPatternRequestMatcher.withDefaults().matcher(it, path) to field }
            }

        // PR #85의 companion 변경(ROLE_ADMIN 추가)과 줄이 겹치지 않게 끝에 둔다.
        private val SCHEDULE_MANAGER = Role.SCHEDULE_MANAGER.name

        // 키 체인에서 ADMIN 외에 토큰으로 받는 권한과 그 권한이 열 수 있는 분야. 학생회·자치부 웹이 키 없이 일정을 조회한다.
        private val JWT_READ_SCOPED_ROLES: Map<Role, ApiKeyField> = mapOf(Role.SCHEDULE_MANAGER to ApiKeyField.SCHEDULE)
    }
}
