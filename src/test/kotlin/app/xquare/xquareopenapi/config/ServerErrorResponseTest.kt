package app.xquare.xquareopenapi.config

import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealSearchRequest
import app.xquare.xquareopenapi.domain.meal.usecase.GetMealsUseCase
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doThrow
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// 처리기가 없는 예외는 /error 포워드로 응답한다. MockMvc는 이 포워드를 흉내 내지 않으므로 실제 서버를 띄워 확인한다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ServerErrorResponseTest @Autowired constructor(
    private val jwtProvider: JwtProvider,
) {

    @MockitoBean
    private lateinit var getMealsUseCase: GetMealsUseCase

    @LocalServerPort
    private var port: Int = 0

    @Test
    fun `처리기가 없는 예외의 500도 code와 message 형식이고 예외 내용은 담지 않는다`() {
        doThrow(IllegalStateException("secret-internal-detail")).`when`(getMealsUseCase)
            .execute(any(MealSearchRequest::class.java) ?: MealSearchRequest())

        // 급식 조회는 API 키 체인이 받으므로 분야와 상관없이 통과하는 ADMIN 토큰으로 부른다.
        val admin = "Bearer ${jwtProvider.generateAccessToken(1L, Role.ADMIN)}"
        val response = send(HttpRequest.newBuilder(uri("/meals?startDate=2026-12-01&finishDate=2026-12-02")).header("Authorization", admin).GET())

        assertEquals(500, response.statusCode())
        assertEquals(
            """{"code":"INTERNAL_SERVER_ERROR","message":"일시적인 서버 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."}""",
            response.body(),
        )
        assertFalse(response.body().contains("secret-internal-detail"))
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"))
    }

    @Test
    fun `405와 미매핑 404는 지금처럼 Spring 기본 본문이다`() {
        val admin = "Bearer ${jwtProvider.generateAccessToken(1L, Role.ADMIN)}"

        val notFound = send(HttpRequest.newBuilder(uri("/no-such-path")).header("Authorization", admin).GET())
        assertEquals(404, notFound.statusCode())
        assertTrue(notFound.body().contains("\"timestamp\""), notFound.body())
        assertFalse(notFound.body().contains("INTERNAL_SERVER_ERROR"))

        val notAllowed = send(HttpRequest.newBuilder(uri("/meals")).header("Authorization", admin).DELETE())
        assertEquals(405, notAllowed.statusCode())
        assertTrue(notAllowed.body().contains("\"timestamp\""), notAllowed.body())
        assertFalse(notAllowed.body().contains("INTERNAL_SERVER_ERROR"))
    }

    private fun uri(path: String) = URI("http://localhost:$port$path")

    private fun send(request: HttpRequest.Builder): HttpResponse<String> =
        HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString())
}
