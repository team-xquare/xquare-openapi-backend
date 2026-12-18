package app.xquare.xquareopenapi.domain.studysupervisor

import app.xquare.xquareopenapi.domain.teacher.Teacher
import app.xquare.xquareopenapi.domain.teacher.TeacherPosition
import app.xquare.xquareopenapi.domain.teacher.TeacherRepository
import app.xquare.xquareopenapi.domain.teacher.TeacherSubject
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

@SpringBootTest
@AutoConfigureMockMvc
class StudySupervisorBulkCreateTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val studySupervisorRepository: StudySupervisorRepository,
    private val assignmentRepository: StudySupervisorAssignmentRepository,
    private val teacherRepository: TeacherRepository,
    private val jsonMapper: JsonMapper,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)

    @AfterEach
    fun tearDown() {
        assignmentRepository.deleteAll()
        studySupervisorRepository.deleteAll()
        teacherRepository.deleteAll()
    }

    @Test
    fun `일괄 등록하면 날짜별 정보와 층별 배정을 모두 저장하고 id를 요청 순서대로 준다`() {
        val first = saveTeacher("첫째")
        val second = saveTeacher("둘째")

        val response = mockMvc.post("/study-supervisors/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-15", 2 to first, 3 to second), item("2026-09-14", 4 to second)))
        }.andExpect {
            status { isCreated() }
        }.andReturn().response

        val ids = jsonMapper.readTree(response.contentAsString).path("ids").let { ids -> (0 until ids.size()).map { ids.get(it).asLong() } }
        assertEquals(listOf(LocalDate.of(2026, 9, 15), LocalDate.of(2026, 9, 14)), ids.map { studySupervisorRepository.findById(it).orElseThrow().date })
        val assignments = assignmentRepository.findAllWithTeacherByStudySupervisorIdIn(ids)
        assertEquals(
            setOf(Triple(ids[0], 2, first), Triple(ids[0], 3, second), Triple(ids[1], 4, second)),
            assignments.map { Triple(it.studySupervisor.id, it.floor, it.teacher.id) }.toSet(),
        )
    }

    @Test
    fun `항목 검증에 실패하면 몇 번째 항목인지 알려 주고 아무것도 저장하지 않는다`() {
        val teacherId = saveTeacher("교직원")

        mockMvc.post("/study-supervisors/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-14", 2 to teacherId), item("2026-09-15", 5 to teacherId)))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
            jsonPath("$.message") { value(containsString("items[1].supervisors[0].floor: ")) }
        }
        assertEquals(0, studySupervisorRepository.count())
    }

    @Test
    fun `없는 교직원이 있으면 그 항목 순서를 붙인 TEACHER_NOT_FOUND이고 앞 항목도 되돌린다`() {
        val teacherId = saveTeacher("교직원")

        mockMvc.post("/study-supervisors/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-14", 2 to teacherId), item("2026-09-15", 2 to teacherId + 1000)))
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("TEACHER_NOT_FOUND") }
            jsonPath("$.message") { value("items[1]: 존재하지 않는 교직원입니다.") }
        }
        assertEquals(0, studySupervisorRepository.count())
        assertEquals(0, assignmentRepository.count())
    }

    @Test
    fun `요청 안에서 날짜가 겹치면 뒤 항목 순서를 붙인 SUPERVISION_ALREADY_EXISTS이고 아무것도 저장하지 않는다`() {
        val teacherId = saveTeacher("교직원")

        mockMvc.post("/study-supervisors/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-14", 2 to teacherId), item("2026-09-15", 2 to teacherId), item("2026-09-14", 3 to teacherId)))
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("SUPERVISION_ALREADY_EXISTS") }
            jsonPath("$.message") { value("items[2]: 해당 날짜의 자습 감독 정보가 이미 존재합니다.") }
        }
        assertEquals(0, studySupervisorRepository.count())
    }

    @Test
    fun `DB에 있는 날짜가 있으면 SUPERVISION_ALREADY_EXISTS이고 앞에서 저장한 항목도 되돌린다`() {
        val teacherId = saveTeacher("교직원")
        studySupervisorRepository.save(StudySupervisor(LocalDate.of(2026, 9, 16)))

        mockMvc.post("/study-supervisors/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-14", 2 to teacherId), item("2026-09-15", 2 to teacherId), item("2026-09-16", 2 to teacherId)))
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("SUPERVISION_ALREADY_EXISTS") }
            jsonPath("$.message") { value("items[2]: 해당 날짜의 자습 감독 정보가 이미 존재합니다.") }
        }
        assertEquals(listOf(LocalDate.of(2026, 9, 16)), studySupervisorRepository.findAll().map { it.date })
        assertEquals(0, assignmentRepository.count())
    }

    @Test
    fun `items가 비었거나 500개를 넘으면 INVALID_INPUT`() {
        val teacherId = saveTeacher("교직원")

        listOf(0, 501).forEach { count ->
            mockMvc.post("/study-supervisors/bulk") {
                bearer(adminToken)
                json(items(*Array(count) { item(LocalDate.of(2026, 1, 1).plusDays(it.toLong()).toString(), 2 to teacherId) }))
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("items: ")) }
            }
        }
        assertEquals(0, studySupervisorRepository.count())
    }

    @Test
    fun `USER 토큰이면 403 FORBIDDEN이고 토큰이 없으면 401 INVALID_TOKEN`() {
        val teacherId = saveTeacher("교직원")

        mockMvc.post("/study-supervisors/bulk") {
            bearer(userToken)
            json(items(item("2026-09-14", 2 to teacherId)))
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        mockMvc.post("/study-supervisors/bulk") {
            json(items(item("2026-09-14", 2 to teacherId)))
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        assertEquals(0, studySupervisorRepository.count())
    }

    private fun saveTeacher(name: String): Long =
        teacherRepository.save(
            Teacher(
                name = name,
                grade = null,
                classNum = null,
                subject = TeacherSubject.MATH,
                office = "3층 교무실",
                isManager = false,
                position = TeacherPosition.ACADEMIC_AFFAIRS,
            ),
        ).id!!

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun items(vararg items: String) = items.joinToString(",", """{"items":[""", "]}")

    private fun item(date: String, vararg assignments: Pair<Int, Long>) =
        """{"date":"$date","supervisors":${assignments.joinToString(",", "[", "]") { (floor, teacherId) -> """{"floor":$floor,"teacherId":$teacherId}""" }}}"""
}
