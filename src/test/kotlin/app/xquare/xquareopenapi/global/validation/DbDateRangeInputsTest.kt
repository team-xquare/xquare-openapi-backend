package app.xquare.xquareopenapi.global.validation

import app.xquare.xquareopenapi.domain.meal.MealRepository
import app.xquare.xquareopenapi.domain.schedule.ScheduleRepository
import app.xquare.xquareopenapi.domain.student.StudentRepository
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
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import kotlin.test.assertEquals

// 급식·일정·학생 입력에도 MySQL DATE 범위(1000-01-01 ~ 9999-12-31) 검사가 걸려 있는지 본다.
// 범위 밖 날짜는 H2에서는 저장되지만 MySQL에서는 거부돼 500이 되므로, 검사는 저장 전에 400으로 끝나야 한다.
// 수정은 없는 id로 보낸다. 검증이 먼저라 404가 아니라 400이어야 한다.
@SpringBootTest
@AutoConfigureMockMvc
class DbDateRangeInputsTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val mealRepository: MealRepository,
    private val scheduleRepository: ScheduleRepository,
    private val studentRepository: StudentRepository,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)

    @AfterEach
    fun tearDown() {
        mealRepository.deleteAll()
        scheduleRepository.deleteAll()
        studentRepository.deleteAll()
    }

    @Test
    fun `급식 등록, 수정 날짜는 범위 밖이면 400이고 경계는 받는다`() {
        OUT_OF_RANGE.forEach { date ->
            mockMvc.post("/meals") { admin(); json(meal(date)) }.expectDateError("date")
            mockMvc.patch("/meals/999999") { admin(); json(meal(date)) }.expectDateError("date")
        }
        assertEquals(0, mealRepository.count())
        IN_RANGE.forEach { date ->
            mockMvc.post("/meals") { admin(); json(meal(date)) }.andExpect { status { isCreated() } }
        }
        assertEquals(IN_RANGE.size.toLong(), mealRepository.count())
    }

    @Test
    fun `급식 조회 날짜는 범위 밖이면 400이다`() {
        OUT_OF_RANGE.forEach { date ->
            mockMvc.get("/meals") { admin(); param("startDate", "2026-09-01"); param("finishDate", date) }.expectDateError("finishDate")
            mockMvc.get("/meals") { admin(); param("startDate", date); param("finishDate", "2026-09-01") }.expectDateError("startDate")
            // 기간 검사(92일)는 통과하는 쌍이다. 날짜 하나만 줘도 그 날짜가 속한 달로 채우므로 막혀야 한다.
            mockMvc.get("/meals") { admin(); param("startDate", date) }.expectDateError("startDate")
        }
        mockMvc.get("/meals") { admin(); param("startDate", "1000-01-01"); param("finishDate", "1000-01-31") }.andExpect { status { isOk() } }
        mockMvc.get("/meals") { admin(); param("startDate", "9999-12-01"); param("finishDate", "9999-12-31") }.andExpect { status { isOk() } }
    }

    @Test
    fun `일정 등록, 수정 날짜는 범위 밖이면 400이고 경계는 받는다`() {
        OUT_OF_RANGE.forEach { date ->
            mockMvc.post("/schedules") { admin(); json(schedule(date)) }.expectDateError("date")
            mockMvc.patch("/schedules/999999") { admin(); json(schedule(date)) }.expectDateError("date")
        }
        assertEquals(0, scheduleRepository.count())
        IN_RANGE.forEach { date ->
            mockMvc.post("/schedules") { admin(); json(schedule(date)) }.andExpect { status { isCreated() } }
        }
        assertEquals(IN_RANGE.size.toLong(), scheduleRepository.count())
    }

    @Test
    fun `학생 등록, 수정 생일은 범위 밖이면 400이고 경계는 받는다`() {
        OUT_OF_RANGE.forEach { date ->
            mockMvc.post("/students") { admin(); json(student(2345, date)) }.expectDateError("birthDate")
            mockMvc.patch("/students/999999") { admin(); json(student(2345, date)) }.expectDateError("birthDate")
        }
        assertEquals(0, studentRepository.count())
        IN_RANGE.forEachIndexed { index, date ->
            mockMvc.post("/students") { admin(); json(student(2301 + index, date)) }.andExpect { status { isCreated() } }
        }
        assertEquals(IN_RANGE.size.toLong(), studentRepository.count())
    }

    private fun ResultActionsDsl.expectDateError(field: String) {
        andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
            jsonPath("$.message") { value(containsString("$field: 1000-01-01부터 9999-12-31까지의 날짜여야 합니다.")) }
        }
    }

    private fun MockHttpServletRequestDsl.admin() = header("Authorization", "Bearer $adminToken")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun meal(date: String) = """{"date":"$date","breakfast":["a"],"lunch":[],"dinner":[]}"""

    private fun schedule(date: String) = """{"date":"$date","title":"행사"}"""

    private fun student(number: Int, birthDate: String) =
        """{"studentNumber":$number,"name":"홍길동","birthDate":"$birthDate","email":"s$number@dsm.hs.kr"}"""

    companion object {
        // JSON 본문은 확장 연도를 +를 붙여 그대로 받는다. 쿼리는 param()으로 넣어 +가 공백이 되지 않게 한다.
        private val OUT_OF_RANGE = listOf("0999-12-31", "+10000-01-01", "+999999999-12-31")
        private val IN_RANGE = listOf("1000-01-01", "9999-12-31")
    }
}
