package app.xquare.xquareopenapi.domain.timetable

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apikey.ApplicationStatus
import app.xquare.xquareopenapi.domain.apikey.saveApiKey
import app.xquare.xquareopenapi.domain.apikey.saveField
import app.xquare.xquareopenapi.domain.apikey.saveProject
import app.xquare.xquareopenapi.domain.meal.neis.NeisApiException
import app.xquare.xquareopenapi.domain.timetable.neis.NeisTimetable
import app.xquare.xquareopenapi.domain.timetable.neis.NeisTimetableClient
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.head
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

// 시간표 캐시는 컨텍스트에 남으므로 테스트마다 다른 학급·주를 쓴다.
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = ["neis.api-key=test-key"])
@Import(TimetableTest.FixedClockConfig::class)
class TimetableTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val apiProjectRepository: ApiProjectRepository,
    private val apiProjectFieldRepository: ApiProjectFieldRepository,
    jwtProvider: JwtProvider,
) {
    @MockitoBean
    private lateinit var neisTimetableClient: NeisTimetableClient

    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)

    // 시간표 조회 API는 TIMETABLE 분야가 승인된 API 키(또는 ADMIN 토큰)로만 인증한다. 시계를 고정했으므로 키도 그 시각에 발급한다.
    @BeforeEach
    fun setUp() {
        saveApiKey(apiProjectRepository, apiProjectFieldRepository, 2L, RAW_API_KEY, ApiKeyField.TIMETABLE, issuedAt = NOW)
    }

    @AfterEach
    fun tearDown() {
        apiProjectFieldRepository.deleteAll()
        apiProjectRepository.deleteAll()
    }

    @Test
    fun `학급의 한 주 시간표를 조회한다`() {
        val monday = LocalDate.of(2026, 11, 16)
        `when`(neisTimetableClient.fetch(1, 2, monday, monday.plusDays(6))).thenReturn(
            listOf(NeisTimetable(monday, 1, "국어"), NeisTimetable(monday, 2, "수학"), NeisTimetable(monday.plusDays(1), 1, "영어")),
        )

        mockMvc.get("/timetables?grade=1&classNum=2&date=2026-11-18") {
            apiKey()
        }.andExpect {
            status { isOk() }
            jsonPath("$.grade") { value(1) }
            jsonPath("$.classNum") { value(2) }
            jsonPath("$.startDate") { value("2026-11-16") }
            jsonPath("$.finishDate") { value("2026-11-22") }
            jsonPath("$.days.length()") { value(2) }
            jsonPath("$.days[0].date") { value("2026-11-16") }
            jsonPath("$.days[0].periods[0].period") { value(1) }
            jsonPath("$.days[0].periods[0].subject") { value("국어") }
            jsonPath("$.days[0].periods[1].period") { value(2) }
            jsonPath("$.days[0].periods[1].subject") { value("수학") }
            jsonPath("$.days[1].date") { value("2026-11-17") }
            jsonPath("$.days[1].periods[0].subject") { value("영어") }
        }
    }

    @Test
    fun `수업이 없는 주는 빈 days를 준다`() {
        val monday = LocalDate.of(2027, 1, 4)
        `when`(neisTimetableClient.fetch(3, 9, monday, monday.plusDays(6))).thenReturn(emptyList())

        mockMvc.get("/timetables?grade=3&classNum=9&date=2027-01-04") {
            apiKey()
        }.andExpect {
            status { isOk() }
            jsonPath("$.days.length()") { value(0) }
        }
    }

    @Test
    // 502가 아니라 503이다. 서버 앞의 Cloudflare가 origin의 502를 자기 오류 페이지로 바꿔 이 JSON이 프론트에 가지 않는다(OPN-168).
    fun `나이스에서 가져오지 못하면 503 TIMETABLE_UNAVAILABLE`() {
        val monday = LocalDate.of(2027, 2, 1)
        `when`(neisTimetableClient.fetch(1, 1, monday, monday.plusDays(6))).thenThrow(NeisApiException("ERROR-500", "서버 오류"))

        mockMvc.get("/timetables?grade=1&classNum=1&date=2027-02-01") {
            apiKey()
        }.andExpect {
            status { isServiceUnavailable() }
            content { contentTypeCompatibleWith(MediaType.APPLICATION_JSON) }
            jsonPath("$.code") { value("TIMETABLE_UNAVAILABLE") }
            jsonPath("$.message") { value("나이스에서 시간표를 가져오지 못했습니다. 잠시 후 다시 시도해 주세요.") }
        }
    }

    @Test
    fun `학년, 반이 없거나 범위를 벗어나거나 형식이 틀리면 INVALID_INPUT`() {
        listOf(
            "classNum=1" to "grade",
            "grade=1" to "classNum",
            "grade=0&classNum=1" to "grade",
            "grade=4&classNum=1" to "grade",
            "grade=1&classNum=0" to "classNum",
            "grade=1&classNum=10" to "classNum",
            "grade=a&classNum=1" to "grade: 형식이 올바르지 않습니다.",
            "grade=1&classNum=1&date=2026-13-01" to "date: 형식이 올바르지 않습니다.",
        ).forEach { (query, expectedMessage) ->
            mockMvc.get("/timetables?$query") {
                apiKey()
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString(expectedMessage)) }
            }
        }
        verifyNoInteractions(neisTimetableClient)
    }

    // 쿼리 값의 +는 URL에서 공백이 되므로 param()으로 넣는다. 시계는 2026-12-01(서울)로 고정이라 허용 범위는 2025-12-01~2027-12-01이다.
    @Test
    fun `date가 오늘 앞뒤 1년 밖이면 나이스를 부르지 않고 400 INVALID_INPUT이고 TIMETABLE_UNAVAILABLE이 아니다`() {
        listOf("2025-11-30", "2027-12-02", "1500-01-01", "9999-12-31").forEach { date ->
            mockMvc.get("/timetables") {
                apiKey()
                param("grade", "1")
                param("classNum", "1")
                param("date", date)
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value("요청 값이 올바르지 않습니다.") }
            }
        }
        listOf("0999-12-31", "+10000-01-01", "+" + "9".repeat(9) + "-12-31").forEach { date ->
            mockMvc.get("/timetables") {
                apiKey()
                param("grade", "1")
                param("classNum", "1")
                param("date", date)
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("date: 1000-01-01부터 9999-12-31까지의 날짜여야 합니다.")) }
            }
        }
        verifyNoInteractions(neisTimetableClient)
    }

    @Test
    fun `date가 허용 범위의 경계면 조회된다`() {
        listOf("2025-12-01", "2027-12-01").forEach { date ->
            mockMvc.get("/timetables?grade=3&classNum=3&date=$date") { apiKey() }.andExpect { status { isOk() } }
        }
    }

    @Test
    fun `같은 학급과 주를 두 번 부르면 나이스는 한 번만 부른다`() {
        val monday = LocalDate.of(2026, 12, 14)
        `when`(neisTimetableClient.fetch(2, 7, monday, monday.plusDays(6))).thenReturn(listOf(NeisTimetable(monday, 1, "국어")))

        listOf("2026-12-14", "2026-12-16", "2026-12-20").forEach { date ->
            mockMvc.get("/timetables?grade=2&classNum=7&date=$date") { apiKey() }.andExpect { status { isOk() } }
        }

        verify(neisTimetableClient, times(1)).fetch(2, 7, monday, monday.plusDays(6))
    }

    @Test
    fun `키가 없거나 유효하지 않으면 INVALID_API_KEY이고 USER 토큰만으로는 조회할 수 없다`() {
        listOf<MockHttpServletRequestDsl.() -> Unit>(
            {},
            { header("X-API-Key", "xq_wrong-key") },
            { bearer(userToken) },
            { bearer("invalid-token") },
        ).forEach { auth ->
            mockMvc.get("/timetables?grade=2&classNum=5&date=2026-12-07") { auth() }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("INVALID_API_KEY") }
            }
            // Spring MVC가 GET에 자동으로 붙이는 HEAD도 같은 규칙이다(본문 없음).
            mockMvc.head("/timetables?grade=2&classNum=5&date=2026-12-07") { auth() }.andExpect { status { isUnauthorized() } }
        }
        verifyNoInteractions(neisTimetableClient)
    }

    @Test
    fun `TIMETABLE 분야가 승인되지 않은 키로 조회하면 API_KEY_FIELD_FORBIDDEN`() {
        saveApiKey(apiProjectRepository, apiProjectFieldRepository, 3L, OTHER_FIELD_KEY, ApiKeyField.MEAL, issuedAt = NOW)
        val pending = apiProjectRepository.saveProject(4L, name = PENDING_KEY.take(30), rawKey = PENDING_KEY, now = NOW)
        apiProjectFieldRepository.saveField(pending.id!!, ApiKeyField.TIMETABLE, ApplicationStatus.PENDING)

        listOf(OTHER_FIELD_KEY, PENDING_KEY).forEach { key ->
            mockMvc.get("/timetables?grade=2&classNum=5&date=2026-12-07") { header("X-API-Key", key) }.andExpect {
                status { isForbidden() }
                jsonPath("$.code") { value("API_KEY_FIELD_FORBIDDEN") }
            }
            mockMvc.head("/timetables?grade=2&classNum=5&date=2026-12-07") { header("X-API-Key", key) }.andExpect { status { isForbidden() } }
        }
        verifyNoInteractions(neisTimetableClient)
    }

    @Test
    fun `TIMETABLE 분야가 승인된 키나 ADMIN 토큰으로 조회하고 HEAD도 응답한다`() {
        listOf<MockHttpServletRequestDsl.() -> Unit>({ apiKey() }, { bearer(adminToken) }).forEach { auth ->
            mockMvc.get("/timetables?grade=2&classNum=5&date=2026-12-07") { auth() }.andExpect {
                status { isOk() }
                jsonPath("$.days") { isEmpty() }
            }
            mockMvc.head("/timetables?grade=2&classNum=6&date=2026-12-07") { auth() }.andExpect { status { isOk() } }
        }
    }

    private fun MockHttpServletRequestDsl.apiKey() = header("X-API-Key", RAW_API_KEY)

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private companion object {
        const val RAW_API_KEY = "xq_timetable-api-key"
        const val OTHER_FIELD_KEY = "xq_timetable-meal-only-key"
        const val PENDING_KEY = "xq_timetable-pending-key"

        // FixedClockConfig의 시각(서울)
        val NOW: LocalDateTime = LocalDateTime.of(2026, 12, 1, 12, 0)
    }

    // 허용 범위가 오늘 기준이라, 고정한 날짜의 기대값이 실제 날짜가 지나도 깨지지 않게 시계를 고정한다.
    @TestConfiguration
    class FixedClockConfig {
        @Bean
        @Primary
        fun fixedClock(): Clock = Clock.fixed(Instant.parse("2026-12-01T03:00:00Z"), ZoneId.of("Asia/Seoul"))
    }
}
