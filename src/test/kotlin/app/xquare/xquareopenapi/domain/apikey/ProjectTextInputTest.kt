package app.xquare.xquareopenapi.domain.apikey

import app.xquare.xquareopenapi.domain.auth.FakeAuthRepositories
import app.xquare.xquareopenapi.domain.auth.FakeEmailVerifiedTokenRepository
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.domain.user.UserRepository
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.json.JsonMapper
import java.time.LocalDateTime
import java.time.OffsetDateTime
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 관리자 화면에 그대로 보이는 자유 입력(프로젝트 이름, 사용 목적, 반려 사유)의 문자 검증과 길이(글자 수) 기준,
// 그리고 쓰기 응답 시각이 저장 정밀도(마이크로초)와 같은지를 확인한다. 시각은 나노초가 있는 가짜 Clock으로 만든다.
@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeAuthRepositories::class, MutableClockConfig::class)
class ProjectTextInputTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val projectRepository: ApiProjectRepository,
    private val fieldRepository: ApiProjectFieldRepository,
    private val userRepository: UserRepository,
    private val emailVerifiedTokens: FakeEmailVerifiedTokenRepository,
    private val clock: MutableClock,
    private val jsonMapper: JsonMapper,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val jwt = jwtProvider
    private var userId = 0L
    private lateinit var userToken: String

    @BeforeEach
    fun setUp() {
        userId = userRepository.saveUser("example").id!!
        userToken = jwt.generateAccessToken(userId, Role.USER)
        emailVerifiedTokens.tokens[TOKEN] = "example@dsm.hs.kr"
        clock.set(NANO_NOW)
    }

    @AfterEach
    fun tearDown() {
        fieldRepository.deleteAll()
        projectRepository.deleteAll()
        userRepository.deleteAll()
        emailVerifiedTokens.tokens.clear()
    }

    // 프로젝트 이름

    @Test
    fun `이름에 제어 문자나 방향 전환 문자가 있으면 만들 때와 바꿀 때 모두 400 INVALID_INPUT`() {
        val project = projectRepository.saveProject(userId, name = "원래 이름")

        FORBIDDEN_NAMES.forEach { name ->
            val body = jsonMapper.writeValueAsString(mapOf("name" to name))
            mockMvc.post("/projects") { bearer(); json(body) }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("name")) }
            }
            mockMvc.patch("/projects/${project.id}") { bearer(); json(body) }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
        }
        assertEquals(listOf("원래 이름"), projectRepository.findAll().map { it.name })
    }

    @Test
    fun `이름은 이모지도 한 글자로 세어 31글자부터 거절하고 메시지에 글자 수를 알린다`() {
        // 30글자까지 받는 경계는 CodePointLengthTest가, MySQL 컬럼에 실제로 들어가는지는 ApiProjectRepositoryMySqlTest가 본다.
        // 이 테스트의 H2는 길이를 UTF-16 단위로 세어 이모지 16개 이상을 저장하지 못한다.
        create("😀".repeat(31)).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
            jsonPath("$.message") { value("name: 30자 이하여야 합니다.") }
        }
        create("가".repeat(31)).andExpect { status { isBadRequest() } }
        create("가".repeat(30)).andExpect { status { isCreated() } }
    }

    @Test
    fun `유니코드 공백만 있는 이름은 만들 때와 바꿀 때 400이고 줄 구분자와 폭 없는 문자도 거절한다`() {
        val project = projectRepository.saveProject(userId, name = "원래 이름")

        listOf("\u00A0", "\u3000\u2007", "\u202F", "\u3164", "\u115F\u1160", "\uFFA0", "\u2800", "r1\u2028줄", "r1\u2029줄", "r1\u200B", "\uFEFFr1", "r1\u200D").forEach { name ->
            val body = jsonMapper.writeValueAsString(mapOf("name" to name))
            mockMvc.post("/projects") { bearer(); json(body) }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
            mockMvc.patch("/projects/${project.id}") { bearer(); json(body) }.andExpect { status { isBadRequest() } }
        }
        assertEquals(listOf("원래 이름"), projectRepository.findAll().map { it.name })
    }

    // 사용 목적

    @Test
    fun `유니코드 공백만 있는 사용 목적과 U+2028 U+2029가 든 사용 목적은 400이다`() {
        val project = projectRepository.saveProject(userId)

        listOf("\u00A0", "\u2007\u3000", "\u3164", "\u2800", "\u200B\u200D", "줄\u2028바꿈", "문단\u2029구분").forEach { purpose ->
            apply(project.id!!, purpose).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
        }
        assertEquals(0, fieldRepository.count())
    }

    @Test
    fun `사용 목적에 방향 전환 문자나 제어 문자가 있으면 400이고 줄바꿈은 허용한다`() {
        val project = projectRepository.saveProject(userId)

        listOf("급식\u202E용도", "목적\u0000", "탭\t문자", "\u2066숨김\u2069", "마크\u200F").forEach { purpose ->
            apply(project.id!!, purpose).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
        }
        assertEquals(0, fieldRepository.count())

        apply(project.id!!, "첫 줄\n두 번째 줄\r\n세 번째 줄").andExpect { status { isCreated() } }
        assertEquals("첫 줄\n두 번째 줄\r\n세 번째 줄", fieldRepository.findAll().single().purpose)
    }

    @Test
    fun `사용 목적은 201글자부터 거절한다`() {
        val project = projectRepository.saveProject(userId)

        apply(project.id!!, "😀".repeat(201)).andExpect { status { isBadRequest() } }
        apply(project.id!!, "가".repeat(201)).andExpect { status { isBadRequest() } }
        assertEquals(0, fieldRepository.count())
        apply(project.id!!, "가".repeat(200)).andExpect { status { isCreated() } }
    }

    // 반려 사유

    @Test
    fun `반려 사유에 방향 전환 문자나 제어 문자가 있으면 400이고 처리하지 않는다`() {
        val project = projectRepository.saveProject(userId)
        val application = fieldRepository.saveField(project.id!!, ApiKeyField.TEACHER, ApplicationStatus.PENDING)

        listOf("사유\u202E뒤집기", "사유\u0000", "사유\t탭").forEach { reason ->
            reject(application.id!!, reason).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("reason")) }
            }
        }
        assertEquals(ApplicationStatus.PENDING, fieldRepository.findById(application.id!!).orElseThrow().status)
    }

    @Test
    fun `유니코드 공백만 있는 반려 사유와 U+2028 U+2029가 든 반려 사유는 400이고 처리하지 않는다`() {
        val project = projectRepository.saveProject(userId)
        val application = fieldRepository.saveField(project.id!!, ApiKeyField.TEACHER, ApplicationStatus.PENDING)

        listOf("\u00A0", "\u2007\u3000", "\u3164", "\u2800", "\u200B\u200D", "사유\u2028줄", "사유\u2029문단").forEach { reason ->
            reject(application.id!!, reason).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
        }
        assertEquals(ApplicationStatus.PENDING, fieldRepository.findById(application.id!!).orElseThrow().status)
    }

    @Test
    fun `반려 사유는 줄바꿈을 허용하고 201글자부터 거절한다`() {
        val project = projectRepository.saveProject(userId)
        val first = fieldRepository.saveField(project.id!!, ApiKeyField.TEACHER, ApplicationStatus.PENDING)
        val second = fieldRepository.saveField(project.id!!, ApiKeyField.STUDENT, ApplicationStatus.PENDING)

        reject(first.id!!, "😀".repeat(201)).andExpect { status { isBadRequest() } }
        reject(first.id!!, "가".repeat(200)).andExpect { status { isOk() } }
        reject(second.id!!, "첫째 줄\n둘째 줄").andExpect {
            status { isOk() }
            jsonPath("$.rejectReason") { value("첫째 줄\n둘째 줄") }
        }
    }

    // 응답 시각

    @Test
    fun `프로젝트 생성 응답의 시각은 저장된 값과 같고 마이크로초까지만 가진다`() {
        val created = create("시각 확인").andExpect { status { isCreated() } }.json()["createdAt"].asText()

        val stored = projectRepository.findAll().single().createdAt
        assertEquals(EXPECTED_MICROS, stored)
        assertEquals(stored, OffsetDateTime.parse(created).toLocalDateTime())
        mockMvc.get("/projects/${projectRepository.findAll().single().id}") { bearer() }.andExpect {
            jsonPath("$.createdAt") { value(created) }
        }
    }

    @Test
    fun `분야 신청 응답으로 발급한 키와 신청 시각도 마이크로초로 저장하고 재발급과 갱신 응답이 저장값과 같다`() {
        val project = projectRepository.saveProject(userId)
        apply(project.id!!, "급식 알림").andExpect { status { isCreated() } }

        val stored = fieldRepository.findAll().single()
        assertEquals(EXPECTED_MICROS, stored.appliedAt)
        assertEquals(EXPECTED_MICROS, stored.decidedAt)
        val issued = projectRepository.findById(project.id!!).orElseThrow()
        assertEquals(EXPECTED_MICROS, issued.issuedAt)
        assertEquals(EXPECTED_MICROS.plusDays(60), issued.expiresAt)

        clock.set(NANO_LATER)
        emailVerifiedTokens.tokens[TOKEN] = "example@dsm.hs.kr"
        val reissued = mockMvc.post("/projects/${project.id}/api-key/reissue") { bearer(); json("""{"emailVerifiedToken":"$TOKEN"}""") }
            .andExpect { status { isOk() } }.json()
        assertResponseMatchesStored(reissued["issuedAt"].asText(), project.id!!) { it.issuedAt }
        assertResponseMatchesStored(reissued["expiresAt"].asText(), project.id!!) { it.expiresAt }
        assertEquals(EXPECTED_LATER_MICROS, projectRepository.findById(project.id!!).orElseThrow().issuedAt)

        clock.set(NANO_LATER.plusDays(1))
        emailVerifiedTokens.tokens[TOKEN] = "example@dsm.hs.kr"
        val renewed = mockMvc.post("/projects/${project.id}/api-key/renew") { bearer(); json("""{"emailVerifiedToken":"$TOKEN"}""") }
            .andExpect { status { isOk() } }.json()
        assertResponseMatchesStored(renewed["expiresAt"].asText(), project.id!!) { it.expiresAt }
    }

    @Test
    fun `승인 응답의 처리 시각은 저장된 값과 같고 마이크로초까지만 가진다`() {
        val project = projectRepository.saveProject(userId)
        val application = fieldRepository.saveField(project.id!!, ApiKeyField.TEACHER, ApplicationStatus.PENDING)

        val decidedAt = mockMvc.post("/admin/api-applications/${application.id}/approve") {
            header("Authorization", "Bearer $adminToken")
        }.andExpect { status { isOk() } }.json()["decidedAt"].asText()

        val stored = fieldRepository.findById(application.id!!).orElseThrow().decidedAt
        assertEquals(EXPECTED_MICROS, stored)
        assertEquals(stored, OffsetDateTime.parse(decidedAt).toLocalDateTime())
    }

    private fun assertResponseMatchesStored(response: String, projectId: Long, column: (ApiProject) -> LocalDateTime?) {
        val stored = column(projectRepository.findById(projectId).orElseThrow())
        assertEquals(stored, OffsetDateTime.parse(response).toLocalDateTime())
        assertTrue(stored!!.nano % 1000 == 0, "$stored")
    }

    private fun create(name: String) =
        mockMvc.post("/projects") { bearer(); json(jsonMapper.writeValueAsString(mapOf("name" to name))) }

    private fun apply(projectId: Long, purpose: String) =
        mockMvc.post("/projects/$projectId/fields") {
            bearer()
            json(jsonMapper.writeValueAsString(mapOf("fields" to listOf(mapOf("field" to "MEAL", "purpose" to purpose)))))
        }

    private fun reject(applicationId: Long, reason: String) =
        mockMvc.post("/admin/api-applications/$applicationId/reject") {
            header("Authorization", "Bearer $adminToken")
            json(jsonMapper.writeValueAsString(mapOf("reason" to reason)))
        }

    private fun MockHttpServletRequestDsl.bearer() = header("Authorization", "Bearer $userToken")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun ResultActionsDsl.json() = jsonMapper.readTree(andReturn().response.contentAsString)

    companion object {
        private const val TOKEN = "verified-token"
        private val NANO_NOW = LocalDateTime.of(2026, 12, 1, 21, 25, 42, 689_914_533)
        private val EXPECTED_MICROS = LocalDateTime.of(2026, 12, 1, 21, 25, 42, 689_914_000)
        private val NANO_LATER = LocalDateTime.of(2026, 12, 2, 9, 0, 1, 433_639_053)
        private val EXPECTED_LATER_MICROS = LocalDateTime.of(2026, 12, 2, 9, 0, 1, 433_639_000)

        // NUL, 줄바꿈, 탭, DEL, C1 제어 문자, 방향 전환 문자(U+202A~U+202E, U+2066~U+2069), LRM·RLM·ALM
        private val FORBIDDEN_NAMES = listOf(
            "r1\u202Egnp.exe", "r1\u0000줄", "r1\n줄", "r1\r줄", "r1\t탭", "r1\u007F", "r1\u0085", "r1\u202A", "r1\u202B", "r1\u202C",
            "r1\u202D", "r1\u2066", "r1\u2067", "r1\u2068", "r1\u2069", "r1\u200E", "r1\u200F", "r1\u061C",
        )
    }
}
