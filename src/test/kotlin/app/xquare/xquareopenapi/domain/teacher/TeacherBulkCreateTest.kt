package app.xquare.xquareopenapi.domain.teacher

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
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
class TeacherBulkCreateTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val teacherRepository: TeacherRepository,
    private val jsonMapper: JsonMapper,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)

    @AfterEach
    fun tearDown() {
        teacherRepository.deleteAll()
    }

    @Test
    fun `일괄 등록하면 모두 저장하고 id를 요청 순서대로 준다`() {
        val response = mockMvc.post("/teachers/bulk") {
            bearer(adminToken)
            json(items(item("담임", grade = 1, classNum = 2), item("비담임", grade = null, classNum = null, subject = "ENGLISH", isManager = false)))
        }.andExpect {
            status { isCreated() }
        }.andReturn().response

        val ids = jsonMapper.readTree(response.contentAsString).path("ids").let { ids -> (0 until ids.size()).map { ids.get(it).asLong() } }
        val saved = ids.map { teacherRepository.findById(it).orElseThrow() }
        assertEquals(listOf("담임", "비담임"), saved.map { it.name })
        assertEquals(listOf(1, null), saved.map { it.grade })
        assertEquals(listOf(2, null), saved.map { it.classNum })
        assertEquals(listOf(TeacherSubject.MATH, TeacherSubject.ENGLISH), saved.map { it.subject })
        assertEquals(listOf(true, false), saved.map { it.isManager })
        assertEquals(TeacherPosition.ACADEMIC_AFFAIRS, saved[0].position)
        assertEquals("3층 교무실", saved[0].office)
    }

    @Test
    fun `500개까지 한 번에 등록한다`() {
        mockMvc.post("/teachers/bulk") {
            bearer(adminToken)
            json(items(*Array(500) { item("교직원$it") }))
        }.andExpect {
            status { isCreated() }
            jsonPath("$.ids.length()") { value(500) }
        }
        assertEquals(500, teacherRepository.count())
    }

    @Test
    fun `항목 검증에 실패하면 몇 번째 항목인지 알려 주고 아무것도 저장하지 않는다`() {
        mockMvc.post("/teachers/bulk") {
            bearer(adminToken)
            json(items(item("하나"), item("둘", grade = 1, classNum = null)))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
            jsonPath("$.message") { value(containsString("items[1].homeroomComplete: grade와 classNum은 함께 보내거나 함께 비워야 합니다.")) }
        }
        assertEquals(0, teacherRepository.count())
    }

    @Test
    fun `items가 비었거나 500개를 넘으면 INVALID_INPUT`() {
        listOf(0, 501).forEach { count ->
            mockMvc.post("/teachers/bulk") {
                bearer(adminToken)
                json(items(*Array(count) { item("교직원$it") }))
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("items: ")) }
            }
        }
        assertEquals(0, teacherRepository.count())
    }

    @Test
    fun `USER 토큰이면 403 FORBIDDEN이고 토큰이 없으면 401 INVALID_TOKEN`() {
        mockMvc.post("/teachers/bulk") {
            bearer(userToken)
            json(items(item("하나")))
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        mockMvc.post("/teachers/bulk") {
            json(items(item("하나")))
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        assertEquals(0, teacherRepository.count())
    }

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun items(vararg items: String) = items.joinToString(",", """{"items":[""", "]}")

    private fun item(name: String, grade: Int? = 1, classNum: Int? = 2, subject: String = "MATH", isManager: Boolean = true) =
        """{"name":"$name","grade":$grade,"classNum":$classNum,"subject":"$subject","office":"3층 교무실","isManager":$isManager,"position":"ACADEMIC_AFFAIRS"}"""
}
