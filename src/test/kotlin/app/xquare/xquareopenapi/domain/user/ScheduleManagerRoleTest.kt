package app.xquare.xquareopenapi.domain.user

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apikey.saveApiKey
import app.xquare.xquareopenapi.domain.schedule.Schedule
import app.xquare.xquareopenapi.domain.schedule.ScheduleRepository
import app.xquare.xquareopenapi.domain.schedule.ScheduleSource
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.head
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.request
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 학생회·자치부 권한(SCHEDULE_MANAGER)과 관리자 권한 변경 API(PATCH /admin/users/{userId}/role, GET /admin/users)
@SpringBootTest
@AutoConfigureMockMvc
class ScheduleManagerRoleTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val userRepository: UserRepository,
    private val scheduleRepository: ScheduleRepository,
    private val apiProjectRepository: ApiProjectRepository,
    private val apiProjectFieldRepository: ApiProjectFieldRepository,
    private val jwtProvider: JwtProvider,
) {

    @AfterEach
    fun tearDown() {
        apiProjectFieldRepository.deleteAll()
        apiProjectRepository.deleteAll()
        scheduleRepository.deleteAll()
        userRepository.deleteAll()
    }

    // 일정 쓰기

    @Test
    fun `SCHEDULE_MANAGER는 일정을 등록·수정·삭제할 수 있다`() {
        val token = token(SCHEDULE_MANAGER_ID, Role.SCHEDULE_MANAGER)

        mockMvc.post("/schedules") {
            bearer(token)
            json("""{"date":"2026-09-05","title":"체육대회"}""")
        }.andExpect { status { isCreated() } }
        val id = scheduleRepository.findAll().single().id!!

        mockMvc.patch("/schedules/$id") {
            bearer(token)
            json("""{"date":"2026-09-06","title":"체육대회(순연)"}""")
        }.andExpect { status { isOk() } }
        assertEquals("체육대회(순연)", scheduleRepository.findAll().single().title)

        mockMvc.delete("/schedules/$id") { bearer(token) }.andExpect { status { isOk() } }
        assertTrue(scheduleRepository.findAll().isEmpty())
    }

    @Test
    fun `USER는 일정 등록·수정·삭제가 403 FORBIDDEN이다`() {
        val token = token(USER_ID, Role.USER)
        listOf(
            HttpMethod.POST to "/schedules",
            HttpMethod.PATCH to "/schedules/1",
            HttpMethod.DELETE to "/schedules/1",
        ).forEach { (method, path) ->
            mockMvc.request(method, path) {
                bearer(token)
                json("""{"date":"2026-09-05","title":"체육대회"}""")
            }.andExpect {
                status { isForbidden() }
                jsonPath("$.code") { value("FORBIDDEN") }
            }
        }
        assertTrue(scheduleRepository.findAll().isEmpty())
    }

    // 다른 관리자 API

    @Test
    fun `SCHEDULE_MANAGER는 일정 외 관리자 API가 403 FORBIDDEN이다`() {
        val token = token(SCHEDULE_MANAGER_ID, Role.SCHEDULE_MANAGER)
        listOf(
            HttpMethod.POST to "/students",
            HttpMethod.PATCH to "/students/1",
            HttpMethod.DELETE to "/students/1",
            HttpMethod.POST to "/teachers",
            HttpMethod.PATCH to "/teachers/1",
            HttpMethod.DELETE to "/teachers/1",
            HttpMethod.POST to "/notices",
            HttpMethod.POST to "/meals",
            HttpMethod.PATCH to "/meals/1",
            HttpMethod.DELETE to "/meals/1",
            HttpMethod.POST to "/clubs",
            HttpMethod.POST to "/study-supervisors",
            HttpMethod.GET to "/admin/api-applications",
            HttpMethod.GET to "/admin/api-applications/1",
            HttpMethod.POST to "/admin/api-applications/1/approve",
            HttpMethod.POST to "/admin/api-applications/1/reject",
            HttpMethod.POST to "/admin/api-applications/1/revert",
            HttpMethod.GET to "/admin/api-usage-logs",
            HttpMethod.GET to "/admin/api-usage-logs/1",
            HttpMethod.GET to "/admin/users",
            HttpMethod.PATCH to "/admin/users/$USER_ID/role",
        ).forEach { (method, path) ->
            mockMvc.request(method, path) {
                bearer(token)
                json("{}")
            }.andExpect {
                status { isForbidden() }
                jsonPath("$.code") { value("FORBIDDEN") }
            }
        }
    }

    // /admin/** 규칙: 따로 규칙을 적지 않은 /admin 아래 경로도 관리자만 호출한다(규칙이 없으면 로그인만으로 404까지 간다).
    @Test
    fun `규칙이 따로 없는 admin 아래 경로도 USER와 SCHEDULE_MANAGER는 403 FORBIDDEN이다`() {
        listOf(token(USER_ID, Role.USER), token(SCHEDULE_MANAGER_ID, Role.SCHEDULE_MANAGER)).forEach { token ->
            listOf("/admin", "/admin/unknown").forEach { path ->
                mockMvc.get(path) { bearer(token) }.andExpect {
                    status { isForbidden() }
                    jsonPath("$.code") { value("FORBIDDEN") }
                }
            }
        }
    }

    // 조회 API는 API 키 체인이 받는다. 키 체인은 ADMIN 토큰과, 일정 조회에서만 SCHEDULE_MANAGER 토큰을 받는다.
    // 일정 외 조회 경로에서 SCHEDULE_MANAGER 토큰은 토큰이 없는 것과 같다.
    @Test
    fun `SCHEDULE_MANAGER 토큰만으로 일정 외 키 체인 조회는 GET·HEAD 모두 401 INVALID_API_KEY이다`() {
        val token = token(SCHEDULE_MANAGER_ID, Role.SCHEDULE_MANAGER)
        val paths = listOf(
            "/students", "/students/1", "/teachers", "/teachers/1", "/clubs", "/clubs/1",
            "/study-supervisors?startDate=2026-09-14&finishDate=2026-09-14", "/study-supervisors/day?date=2026-09-14",
        )
        paths.forEach { path ->
            mockMvc.get(path) { bearer(token) }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("INVALID_API_KEY") }
            }
            mockMvc.head(path) { bearer(token) }.andExpect { status { isUnauthorized() } }
        }
    }

    // 일정 외 경로에서 토큰이 무시되므로, 같이 보낸 키로 인증된다(ADMIN 토큰처럼 키를 건너뛰지 않는다).
    @Test
    fun `SCHEDULE_MANAGER 토큰과 학생 키를 같이 보내면 학생 조회는 키로 인증된다`() {
        saveApiKey(apiProjectRepository, apiProjectFieldRepository, SCHEDULE_MANAGER_ID, RAW_API_KEY, ApiKeyField.STUDENT)

        mockMvc.get("/students") {
            bearer(token(SCHEDULE_MANAGER_ID, Role.SCHEDULE_MANAGER))
            header("X-API-Key", RAW_API_KEY)
        }.andExpect { status { isOk() } }
    }

    @Test
    fun `SCHEDULE_MANAGER 토큰만으로 일정 목록·상세를 GET·HEAD로 조회한다`() {
        val schedule = scheduleRepository.save(Schedule(LocalDate.of(2026, 9, 5), "체육대회", null, ScheduleSource.SCHOOL))
        val token = token(SCHEDULE_MANAGER_ID, Role.SCHEDULE_MANAGER)

        mockMvc.get("/schedules?startDate=2026-09-01&finishDate=2026-09-30") { bearer(token) }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].title") { value("체육대회") }
        }
        mockMvc.get("/schedules/${schedule.id}") { bearer(token) }.andExpect {
            status { isOk() }
            jsonPath("$.title") { value("체육대회") }
        }
        mockMvc.head("/schedules?startDate=2026-09-01&finishDate=2026-09-30") { bearer(token) }.andExpect { status { isOk() } }
        mockMvc.head("/schedules/${schedule.id}") { bearer(token) }.andExpect { status { isOk() } }
    }

    @Test
    fun `USER 토큰만으로 일정 목록·상세는 GET·HEAD 모두 401 INVALID_API_KEY이다`() {
        val schedule = scheduleRepository.save(Schedule(LocalDate.of(2026, 9, 5), "체육대회", null, ScheduleSource.SCHOOL))
        val token = token(USER_ID, Role.USER)

        listOf("/schedules?startDate=2026-09-01&finishDate=2026-09-30", "/schedules/${schedule.id}").forEach { path ->
            mockMvc.get(path) { bearer(token) }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("INVALID_API_KEY") }
            }
            mockMvc.head(path) { bearer(token) }.andExpect { status { isUnauthorized() } }
        }
    }

    // 내 정보

    @Test
    fun `내 정보 조회는 role을 SCHEDULE_MANAGER 그대로 준다`() {
        val manager = save("manager", Role.SCHEDULE_MANAGER)

        mockMvc.get("/users/me") { bearer(token(manager.id!!, Role.SCHEDULE_MANAGER)) }.andExpect {
            status { isOk() }
            jsonPath("$.role") { value("SCHEDULE_MANAGER") }
        }
    }

    // 권한 변경

    @Test
    fun `ADMIN은 다른 사용자의 권한을 바꾸고 바뀐 사용자를 받는다`() {
        val admin = save("admin", Role.ADMIN)
        val user = save("student", Role.USER)

        mockMvc.patch("/admin/users/${user.id}/role") {
            bearer(token(admin.id!!, Role.ADMIN))
            json("""{"role":"SCHEDULE_MANAGER"}""")
        }.andExpect {
            status { isOk() }
            jsonPath("$.id") { value(user.id!!) }
            jsonPath("$.username") { value("student") }
            jsonPath("$.email") { value("student@dsm.hs.kr") }
            jsonPath("$.role") { value("SCHEDULE_MANAGER") }
            jsonPath("$.password") { doesNotExist() }
        }
        assertEquals(Role.SCHEDULE_MANAGER, userRepository.findById(user.id!!).get().role)

        // 다시 USER로 되돌릴 수도 있다.
        mockMvc.patch("/admin/users/${user.id}/role") {
            bearer(token(admin.id!!, Role.ADMIN))
            json("""{"role":"USER"}""")
        }.andExpect { status { isOk() } }
        assertEquals(Role.USER, userRepository.findById(user.id!!).get().role)
    }

    @Test
    fun `USER는 권한 변경이 403 FORBIDDEN이고 권한은 그대로다`() {
        val user = save("student", Role.USER)
        val other = save("other", Role.USER)

        mockMvc.patch("/admin/users/${other.id}/role") {
            bearer(token(user.id!!, Role.USER))
            json("""{"role":"ADMIN"}""")
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        assertEquals(Role.USER, userRepository.findById(other.id!!).get().role)
    }

    @Test
    fun `없는 사용자면 404 TARGET_USER_NOT_FOUND`() {
        val admin = save("admin", Role.ADMIN)

        mockMvc.patch("/admin/users/999999/role") {
            bearer(token(admin.id!!, Role.ADMIN))
            json("""{"role":"SCHEDULE_MANAGER"}""")
        }.andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("TARGET_USER_NOT_FOUND") }
            jsonPath("$.message") { value("존재하지 않는 사용자입니다.") }
        }
    }

    @Test
    fun `role이 없거나 null이거나 모르는 값이면 400 INVALID_INPUT`() {
        val admin = save("admin", Role.ADMIN)
        val user = save("student", Role.USER)

        listOf("{}", """{"role":null}""", """{"role":"SUPER"}""", """{"role":"schedule_manager"}""", """{"role":1}""").forEach { body ->
            mockMvc.patch("/admin/users/${user.id}/role") {
                bearer(token(admin.id!!, Role.ADMIN))
                json(body)
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
        }
        assertEquals(Role.USER, userRepository.findById(user.id!!).get().role)
    }

    @Test
    fun `자기 자신의 권한은 바꿀 수 없어 400 CANNOT_CHANGE_OWN_ROLE`() {
        val admin = save("admin", Role.ADMIN)

        mockMvc.patch("/admin/users/${admin.id}/role") {
            bearer(token(admin.id!!, Role.ADMIN))
            json("""{"role":"USER"}""")
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("CANNOT_CHANGE_OWN_ROLE") }
        }
        assertEquals(Role.ADMIN, userRepository.findById(admin.id!!).get().role)
    }

    // 강등된 관리자의 토큰은 만료 전까지 ADMIN이지만, 권한 변경은 DB의 지금 권한을 다시 본다.
    @Test
    fun `DB에서 ADMIN이 아닌 요청자는 ADMIN 토큰이어도 403 FORBIDDEN`() {
        val demoted = save("demoted", Role.USER)
        val user = save("student", Role.USER)

        mockMvc.patch("/admin/users/${user.id}/role") {
            bearer(token(demoted.id!!, Role.ADMIN))
            json("""{"role":"ADMIN"}""")
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        assertEquals(Role.USER, userRepository.findById(user.id!!).get().role)
    }

    // 사용자 목록

    @Test
    fun `ADMIN은 사용자 목록을 id 순으로 페이지 조회한다`() {
        val admin = save("admin", Role.ADMIN)
        val manager = save("manager", Role.SCHEDULE_MANAGER)
        save("student", Role.USER)

        mockMvc.get("/admin/users?page=0&size=2") { bearer(token(admin.id!!, Role.ADMIN)) }.andExpect {
            status { isOk() }
            jsonPath("$.content.length()") { value(2) }
            jsonPath("$.content[0].id") { value(admin.id!!) }
            jsonPath("$.content[1].id") { value(manager.id!!) }
            jsonPath("$.content[1].role") { value("SCHEDULE_MANAGER") }
            jsonPath("$.content[0].password") { doesNotExist() }
            jsonPath("$.totalCount") { value(3) }
            jsonPath("$.totalPage") { value(2) }
        }
    }

    @Test
    fun `사용자 목록의 page·size가 범위를 벗어나면 400 INVALID_INPUT`() {
        val admin = save("admin", Role.ADMIN)
        listOf("size=0", "size=101", "page=-1").forEach { query ->
            mockMvc.get("/admin/users?$query") { bearer(token(admin.id!!, Role.ADMIN)) }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
            }
        }
    }

    @Test
    fun `USER는 사용자 목록이 403 FORBIDDEN`() {
        mockMvc.get("/admin/users") { bearer(token(USER_ID, Role.USER)) }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
    }

    private fun token(userId: Long, role: Role) = jwtProvider.generateAccessToken(userId, role)

    private fun save(username: String, role: Role): User =
        userRepository.save(
            User(
                username = username,
                password = "\$2a\$10\$abcdefghijklmnopqrstuuabcdefghijklmnopqrstuvwxyz01234",
                studentNumber = 2345,
                name = "김철수",
                email = "$username@dsm.hs.kr",
                role = role,
            ),
        )

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private companion object {
        const val USER_ID = 900_001L
        const val SCHEDULE_MANAGER_ID = 900_002L
        const val RAW_API_KEY = "xq_schedule-manager-test-key"
    }
}
