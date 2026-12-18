package app.xquare.xquareopenapi.domain.student

import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import tools.jackson.databind.json.JsonMapper
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
@AutoConfigureMockMvc
class StudentBulkCreateTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val studentRepository: StudentRepository,
    private val jsonMapper: JsonMapper,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)

    @AfterEach
    fun tearDown() {
        studentRepository.deleteAll()
    }

    @Test
    fun `일괄 등록하면 모두 저장하고 id를 요청 순서대로 준다`() {
        val response = mockMvc.post("/students/bulk") {
            bearer(adminToken)
            json(items(item(3101, "c@dsm.hs.kr", name = "셋"), item(1101, "a@dsm.hs.kr", name = "하나"), item(2101, "b@dsm.hs.kr", name = "둘")))
        }.andExpect {
            status { isCreated() }
            jsonPath("$.ids.length()") { value(3) }
        }.andReturn().response
        assertNull(response.getHeader("Location"))

        val ids = jsonMapper.readTree(response.contentAsString).path("ids").let { ids -> (0 until ids.size()).map { ids.get(it).asLong() } }
        val saved = ids.map { studentRepository.findById(it).orElseThrow() }
        assertEquals(listOf(3101, 1101, 2101), saved.map { it.studentNumber })
        assertEquals(listOf("셋", "하나", "둘"), saved.map { it.name })
        assertEquals(LocalDate.of(2000, 1, 1), saved[0].birthDate)
        assertEquals("c@dsm.hs.kr", saved[0].email)
        assertEquals(3, studentRepository.count())
    }

    @Test
    fun `항목 검증에 실패하면 몇 번째 항목인지 알려 주고 아무것도 저장하지 않는다`() {
        mockMvc.post("/students/bulk") {
            bearer(adminToken)
            json(items(item(1101, "a@dsm.hs.kr"), item(1102, "b@dsm.hs.kr"), item(1103, "c@dsm.hs.kr", name = " ")))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
            jsonPath("$.message") { value(containsString("items[2].name: ")) }
        }
        assertEquals(0, studentRepository.count())
    }

    @Test
    fun `범위를 벗어난 학번이 있으면 그 항목 순서를 붙인 INVALID_STUDENT_NUMBER이고 앞 항목도 되돌린다`() {
        mockMvc.post("/students/bulk") {
            bearer(adminToken)
            json(items(item(1101, "a@dsm.hs.kr"), item(999, "b@dsm.hs.kr")))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_STUDENT_NUMBER") }
            jsonPath("$.message") { value("items[1]: 학번은 1000~3999 범위여야 합니다.") }
        }
        assertEquals(0, studentRepository.count())
    }

    @Test
    fun `요청 안에서 학번이 겹치면 뒤 항목 순서를 붙인 STUDENT_NUMBER_ALREADY_EXISTS이고 아무것도 저장하지 않는다`() {
        mockMvc.post("/students/bulk") {
            bearer(adminToken)
            json(items(item(1101, "a@dsm.hs.kr"), item(1102, "b@dsm.hs.kr"), item(1101, "c@dsm.hs.kr")))
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("STUDENT_NUMBER_ALREADY_EXISTS") }
            jsonPath("$.message") { value("items[2]: 이미 사용 중인 학번입니다.") }
        }
        assertEquals(0, studentRepository.count())
    }

    @Test
    fun `DB에 있는 학번이 있으면 STUDENT_NUMBER_ALREADY_EXISTS이고 앞에서 저장한 항목도 되돌린다`() {
        studentRepository.save(Student(2345, "기존", LocalDate.of(2000, 1, 1), "old@dsm.hs.kr"))

        mockMvc.post("/students/bulk") {
            bearer(adminToken)
            json(items(item(1101, "a@dsm.hs.kr"), item(1102, "b@dsm.hs.kr"), item(2345, "c@dsm.hs.kr")))
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("STUDENT_NUMBER_ALREADY_EXISTS") }
            jsonPath("$.message") { value("items[2]: 이미 사용 중인 학번입니다.") }
        }
        assertEquals(listOf(2345), studentRepository.findAll().map { it.studentNumber })
    }

    @Test
    fun `items가 비었거나 500개를 넘으면 INVALID_INPUT`() {
        listOf(0, 501).forEach { count ->
            mockMvc.post("/students/bulk") {
                bearer(adminToken)
                json(items(*Array(count) { item(1000 + it, "s$it@dsm.hs.kr") }))
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("items: ")) }
            }
        }
        assertEquals(0, studentRepository.count())
    }

    @Test
    fun `USER 토큰이면 403 FORBIDDEN이고 토큰이 없으면 401 INVALID_TOKEN`() {
        mockMvc.post("/students/bulk") {
            bearer(userToken)
            json(items(item(1101, "a@dsm.hs.kr")))
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        mockMvc.post("/students/bulk") {
            json(items(item(1101, "a@dsm.hs.kr")))
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        assertEquals(0, studentRepository.count())
    }

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun items(vararg items: String) = items.joinToString(",", """{"items":[""", "]}")

    private fun item(studentNumber: Int, email: String, name: String = "홍길동") =
        """{"studentNumber":$studentNumber,"name":"$name","birthDate":"2000-01-01","email":"$email"}"""
}
