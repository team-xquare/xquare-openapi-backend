package app.xquare.xquareopenapi.domain.apikey

import app.xquare.xquareopenapi.domain.club.Club
import app.xquare.xquareopenapi.domain.club.ClubRepository
import app.xquare.xquareopenapi.domain.club.ClubRoom
import app.xquare.xquareopenapi.domain.schedule.Schedule
import app.xquare.xquareopenapi.domain.schedule.ScheduleRepository
import app.xquare.xquareopenapi.domain.schedule.ScheduleSource
import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.student.StudentRepository
import app.xquare.xquareopenapi.domain.teacher.Teacher
import app.xquare.xquareopenapi.domain.teacher.TeacherPosition
import app.xquare.xquareopenapi.domain.teacher.TeacherRepository
import app.xquare.xquareopenapi.domain.teacher.TeacherSubject
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProperties
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head
import java.time.Duration
import java.time.LocalDate
import kotlin.test.assertEquals

// API 키 체인의 조회 경로(학생·교직원·동아리·자습 감독·일정, GET·HEAD)에서 ADMIN 액세스 토큰만 키 없이 통과하는지 본다.
// USER 토큰, 위조·만료·형식이 틀린 토큰, 리프레시 토큰은 키가 없는 것과 같은 401 INVALID_API_KEY다.
@SpringBootTest
@AutoConfigureMockMvc
class AdminTokenReadTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val jwtProvider: JwtProvider,
    private val jwtProperties: JwtProperties,
    private val projectRepository: ApiProjectRepository,
    private val fieldRepository: ApiProjectFieldRepository,
    private val studentRepository: StudentRepository,
    private val teacherRepository: TeacherRepository,
    private val clubRepository: ClubRepository,
    private val scheduleRepository: ScheduleRepository,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)
    private lateinit var paths: List<String>

    @BeforeEach
    fun setUp() {
        val student = studentRepository.save(Student(2345, "홍길동", LocalDate.of(2008, 1, 1), "s@dsm.hs.kr"))
        val teacher = teacherRepository.save(
            Teacher("김선생", 1, 2, TeacherSubject.MATH, "3층 교무실", true, TeacherPosition.ACADEMIC_AFFAIRS),
        )
        val club = clubRepository.save(Club("DMS", "logo.png", ClubRoom.ROOM_2_1, student, null))
        student.joinClub(club)
        studentRepository.save(student)
        val schedule = scheduleRepository.save(Schedule(LocalDate.of(2026, 9, 5), "체육대회", null, ScheduleSource.SCHOOL))
        paths = listOf(
            "/students",
            "/students/${student.id}",
            "/teachers",
            "/teachers/${teacher.id}",
            "/clubs",
            "/clubs/${club.id}",
            "/study-supervisors?startDate=2026-09-14&finishDate=2026-09-14",
            "/study-supervisors/day?date=2026-09-14",
            "/schedules?startDate=2026-09-01&finishDate=2026-09-30",
            "/schedules/${schedule.id}",
        )
    }

    @AfterEach
    fun tearDown() {
        fieldRepository.deleteAll()
        projectRepository.deleteAll()
        clubRepository.deleteAll()
        studentRepository.deleteAll()
        teacherRepository.deleteAll()
        scheduleRepository.deleteAll()
    }

    @Test
    fun `ADMIN 토큰이면 키 없이 모든 조회 경로의 GET과 HEAD가 200이다`() {
        forEachRequest { request, label ->
            assertEquals(200, status(request.bearer(adminToken)), label)
        }
    }

    @Test
    fun `USER 토큰만 보내면 키가 없는 것과 같은 401 INVALID_API_KEY다`() {
        forEachRequest { request, label ->
            assertInvalidApiKey(request.bearer(userToken), label)
        }
    }

    @Test
    fun `토큰도 키도 없으면 401 INVALID_API_KEY다`() {
        forEachRequest { request, label -> assertInvalidApiKey(request, label) }
    }

    @Test
    fun `다른 비밀키로 서명한 ADMIN 토큰, 만료된 ADMIN 토큰, 형식이 틀린 토큰, 리프레시 토큰은 401 INVALID_API_KEY다`() {
        val forged = JwtProvider(jwtProperties.copy(secret = "another-secret-key-that-is-at-least-32-bytes"))
            .generateAccessToken(1L, Role.ADMIN)
        val expired = JwtProvider(jwtProperties.copy(accessExpiration = Duration.ofMinutes(-1)))
            .generateAccessToken(1L, Role.ADMIN)
        val refresh = jwtProvider.generateRefreshToken(1L, "\$2a\$10\$hash").value
        forEachRequest { request, label ->
            listOf(forged, expired, "not-a-jwt", refresh).forEach { token ->
                assertInvalidApiKey(request.bearer(token), "$label $token")
            }
        }
    }

    @Test
    fun `scheme 이름은 대소문자를 가리지 않는다`() {
        assertEquals(200, status(get("/students").header("Authorization", "bearer $adminToken")))
    }

    @Test
    fun `유효한 ADMIN 토큰과 키가 함께 오면 키의 분야·유효성과 상관없이 토큰으로 통과한다`() {
        saveApiKey(projectRepository, fieldRepository, 3L, KEY, ApiKeyField.STUDENT)

        // 학생 분야 키로는 403인 교직원 조회도 ADMIN 토큰이 있으면 열린다.
        assertEquals(403, status(get("/teachers").header(ApiKeyAuthenticationFilter.HEADER, KEY)))
        assertEquals(200, status(get("/teachers").header(ApiKeyAuthenticationFilter.HEADER, KEY).bearer(adminToken)))
        assertEquals(200, status(get("/teachers").header(ApiKeyAuthenticationFilter.HEADER, "xq_unknown").bearer(adminToken)))
    }

    @Test
    fun `유효하지 않은 토큰이나 USER 토큰과 키가 함께 오면 지금처럼 키로 인증한다`() {
        saveApiKey(projectRepository, fieldRepository, 3L, KEY, ApiKeyField.STUDENT)

        listOf(userToken, "not-a-jwt").forEach { token ->
            assertEquals(200, status(get("/students").header(ApiKeyAuthenticationFilter.HEADER, KEY).bearer(token)), token)
            assertEquals(403, status(get("/teachers").header(ApiKeyAuthenticationFilter.HEADER, KEY).bearer(token)), token)
            assertInvalidApiKey(get("/students").header(ApiKeyAuthenticationFilter.HEADER, "xq_unknown").bearer(token), token)
        }
    }

    private fun forEachRequest(action: (MockHttpServletRequestBuilder, String) -> Unit) {
        paths.forEach { path ->
            action(get(path), "GET $path")
            action(head(path), "HEAD $path")
        }
    }

    private fun MockHttpServletRequestBuilder.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun status(request: MockHttpServletRequestBuilder) = mockMvc.perform(request).andReturn().response.status

    private fun assertInvalidApiKey(request: MockHttpServletRequestBuilder, label: String) {
        val response = mockMvc.perform(request).andReturn().response
        assertEquals(401, response.status, label)
        // HEAD 응답은 본문이 없으므로 GET만 오류 코드를 본다.
        if (label.startsWith("GET")) assertEquals(true, response.contentAsString.contains("\"INVALID_API_KEY\""), label)
    }

    private companion object {
        const val KEY = "xq_admin-read-test-key"
    }
}
