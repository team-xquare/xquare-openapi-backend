package app.xquare.xquareopenapi.domain.auth

import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.domain.user.User
import app.xquare.xquareopenapi.domain.user.UserRepository
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import com.jayway.jsonpath.JsonPath
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeAuthRepositories::class)
class LogoutTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val refreshTokens: FakeRefreshTokenRepository,
    private val jwtProvider: JwtProvider,
) {
    private var userId: Long = 0

    @BeforeEach
    fun setUp() {
        userId = userRepository.save(
            User("user1234", passwordEncoder.encode(PASSWORD)!!, 2345, "사용자", "user@dsm.hs.kr"),
        ).id!!
    }

    @AfterEach
    fun tearDown() {
        userRepository.deleteAll()
        refreshTokens.clear()
    }

    @Test
    fun `로그아웃하면 200과 메시지를 주고 저장된 리프레시 토큰을 지운다`() {
        val tokens = login("user1234")

        logout(tokens.accessToken).andExpect {
            status { isOk() }
            jsonPath("$.message") { value("로그아웃되었습니다.") }
        }

        assertFalse(refreshTokens.tokens.containsKey(userId))
    }

    @Test
    fun `로그아웃한 뒤 기존 리프레시 토큰으로 재발급하면 INVALID_REFRESH_TOKEN`() {
        val tokens = login("user1234")
        logout(tokens.accessToken).andExpect { status { isOk() } }

        mockMvc.post("/auth/reissue") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"refreshToken":"${tokens.refreshToken}"}"""
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_REFRESH_TOKEN") }
            jsonPath("$.message") { value("리프레시 토큰이 없거나 만료 또는 폐기되었습니다. 재로그인이 필요합니다.") }
        }
    }

    @Test
    fun `리프레시 토큰이 이미 없어도 200이다`() {
        val accessToken = jwtProvider.generateAccessToken(userId, Role.USER)

        repeat(2) {
            logout(accessToken).andExpect {
                status { isOk() }
                jsonPath("$.message") { value("로그아웃되었습니다.") }
            }
        }
        assertFalse(refreshTokens.tokens.containsKey(userId))
    }

    @Test
    fun `다른 사용자의 리프레시 토큰은 지우지 않는다`() {
        val otherId = userRepository.save(
            User("other1234", passwordEncoder.encode(PASSWORD)!!, 2346, "다른사용자", "other@dsm.hs.kr"),
        ).id!!
        val mine = login("user1234")
        val other = login("other1234")

        logout(mine.accessToken).andExpect { status { isOk() } }

        assertFalse(refreshTokens.tokens.containsKey(userId))
        assertEquals(other.refreshToken, refreshTokens.tokens[otherId])
    }

    @Test
    fun `ADMIN도 로그아웃할 수 있다`() {
        val adminId = userRepository.save(
            User("admin1234", passwordEncoder.encode(PASSWORD)!!, 9999, "관리자", "admin@dsm.hs.kr", Role.ADMIN),
        ).id!!
        refreshTokens.save(adminId, "admin-refresh-token", Duration.ofDays(14))

        logout(jwtProvider.generateAccessToken(adminId, Role.ADMIN)).andExpect {
            status { isOk() }
            jsonPath("$.message") { value("로그아웃되었습니다.") }
        }
        assertFalse(refreshTokens.tokens.containsKey(adminId))
    }

    @Test
    fun `액세스 토큰이 없거나 유효하지 않으면 401 INVALID_TOKEN이고 리프레시 토큰은 남는다`() {
        val tokens = login("user1234")

        mockMvc.post("/auth/logout").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        logout("not-a-jwt").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        // 리프레시 토큰을 액세스 토큰 자리에 넣어도 인증되지 않는다.
        logout(tokens.refreshToken).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        assertEquals(tokens.refreshToken, refreshTokens.tokens[userId])
    }

    @Test
    fun `Redis 장애로 지우지 못하면 500 INTERNAL_SERVER_ERROR`() {
        val tokens = login("user1234")
        refreshTokens.failOnDelete = true

        logout(tokens.accessToken).andExpect {
            status { isInternalServerError() }
            jsonPath("$.code") { value("INTERNAL_SERVER_ERROR") }
        }
    }

    // 한계 확인: 액세스 토큰은 상태를 저장하지 않아 로그아웃 뒤에도 만료 전까지 통한다(블랙리스트 없음).
    @Test
    fun `로그아웃해도 이미 발급된 액세스 토큰은 만료 전까지 유효하다`() {
        val tokens = login("user1234")
        logout(tokens.accessToken).andExpect { status { isOk() } }

        mockMvc.get("/users/me") {
            header("Authorization", "Bearer ${tokens.accessToken}")
        }.andExpect {
            status { isOk() }
            jsonPath("$.id") { value(userId) }
        }
    }

    private fun login(username: String): Tokens {
        val response = mockMvc.post("/auth/login") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"username":"$username","password":"$PASSWORD"}"""
        }.andExpect { status { isOk() } }.andReturn().response.contentAsString
        return Tokens(JsonPath.read(response, "$.accessToken"), JsonPath.read(response, "$.refreshToken"))
    }

    private fun logout(accessToken: String) =
        mockMvc.post("/auth/logout") {
            header("Authorization", "Bearer $accessToken")
        }

    private data class Tokens(val accessToken: String, val refreshToken: String)

    companion object {
        private const val PASSWORD = "Password1!"
    }
}
