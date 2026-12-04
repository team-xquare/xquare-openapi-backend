package app.xquare.xquareopenapi.config

import app.xquare.xquareopenapi.domain.apikey.ApiKeyAuthenticationFilter
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.tags.Tag
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.server.PathContainer
import org.springframework.web.util.pattern.PathPatternParser

// 대부분의 API가 액세스 토큰을 요구하므로, Swagger UI의 Authorize 버튼으로 토큰을 넣어 호출할 수 있게 한다.
// 조회 API는 API 키 체인이 받으므로 그 GET만 X-API-Key 헤더 또는 Bearer 토큰(ADMIN만 통과) 중 하나로 바꾼다.
@Configuration
class SwaggerConfig {

    @Bean
    fun openApi(): OpenAPI =
        OpenAPI()
            .info(
                Info()
                    .title("XQUARE Open API")
                    .version("0.1.0")
                    .description(
                        "XQUARE Open API 백엔드 명세입니다.\n\n" +
                            "인증 방식:\n" +
                            "- `security: []`: 인증 없이 호출할 수 있는 공개 API (`/auth/**`, `GET /meals`, `GET /meals/{mealId}`, `GET /timetables`, `GET /clubs/{clubId}/logo`)\n" +
                            "- `apiKeyAuth`: `X-API-Key: <apiKey>` 헤더가 필요한 조회 API (`GET /students/**`, `GET /teachers/**`, `GET /clubs`, `GET /clubs/{clubId}`, `GET /study-supervisors`, `GET /study-supervisors/day`, `GET /schedules/**`). 관리자 웹용으로 ADMIN 액세스 토큰(`bearerAuth`)도 분야와 상관없이 받고, SCHEDULE_MANAGER 토큰은 `GET /schedules/**`에서만 받습니다(USER 토큰과 다른 경로의 SCHEDULE_MANAGER 토큰은 `401 INVALID_API_KEY`, 둘 다 오면 유효한 ADMIN 토큰 우선). 이 경로에서 Bearer 토큰을 보냈는데 `401 INVALID_API_KEY`가 오면 토큰 만료로 보고 재발급(`POST /auth/reissue`)합니다. 승인되지 않은 분야면 `403 API_KEY_FIELD_FORBIDDEN`, 만료된 키면 `401 API_KEY_EXPIRED`입니다.\n" +
                            "- `bearerAuth`: `Authorization: Bearer <accessToken>` 헤더가 필요한 API. 필요한 권한(`USER`, `ADMIN`)은 각 API의 `x-required-role`을 참고하세요.",
                    ),
            )
            .tags(
                listOf(
                    Tag().name("인증/인가"),
                    Tag().name("API 키"),
                    Tag().name("사용자"),
                    Tag().name("학생"),
                    Tag().name("교직원"),
                    Tag().name("자습 감독"),
                    Tag().name("일정"),
                    Tag().name("시간표"),
                    Tag().name("급식"),
                    Tag().name("동아리"),
                    Tag().name("공지"),
                    Tag().name("API 사용 기록"),
                ),
            )
            .components(
                Components()
                    .addSecuritySchemes(
                        BEARER_AUTH,
                        SecurityScheme()
                            .type(SecurityScheme.Type.HTTP)
                            .scheme("bearer")
                            .bearerFormat("JWT"),
                    )
                    .addSecuritySchemes(
                        API_KEY_AUTH,
                        SecurityScheme()
                            .type(SecurityScheme.Type.APIKEY)
                            .`in`(SecurityScheme.In.HEADER)
                            .name(ApiKeyAuthenticationFilter.HEADER),
                    ),
            )
            .addSecurityItem(SecurityRequirement().addList(BEARER_AUTH))

    @Bean
    fun apiKeyReadOperationCustomizer(): OpenApiCustomizer = OpenApiCustomizer { openApi ->
        val patterns = SecurityConfig.API_KEY_READ_PATHS.keys.map { PathPatternParser.defaultInstance.parse(it) }
        openApi.paths.orEmpty().forEach { (path, item) ->
            // 문서의 경로 변수 {studentId}도 한 세그먼트라 "/students/*"에 맞는다.
            if (patterns.any { it.matches(PathContainer.parsePath(path)) }) {
                // 둘 중 하나만 맞으면 된다(OR). Bearer 토큰은 ADMIN만 통과한다.
                item.get?.security = listOf(SecurityRequirement().addList(API_KEY_AUTH), SecurityRequirement().addList(BEARER_AUTH))
            }
        }
    }

    companion object {
        private const val BEARER_AUTH = "bearerAuth"
        private const val API_KEY_AUTH = "apiKeyAuth"
    }
}
