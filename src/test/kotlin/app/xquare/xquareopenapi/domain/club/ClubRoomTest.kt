package app.xquare.xquareopenapi.domain.club

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apikey.saveApiKey
import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.student.StudentRepository
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.json.JsonMapper
import java.time.LocalDate
import kotlin.test.assertEquals

// 동아리 교실은 정해진 목록 없이 이름을 그대로 받는다(OPN-170). 형식은 강제하지 않고 공백만 정리한다.
@SpringBootTest
@AutoConfigureMockMvc
class ClubRoomTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val jsonMapper: JsonMapper,
    private val clubRepository: ClubRepository,
    private val studentRepository: StudentRepository,
    private val apiProjectRepository: ApiProjectRepository,
    private val apiProjectFieldRepository: ApiProjectFieldRepository,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)

    @BeforeEach
    fun setUp() {
        saveApiKey(apiProjectRepository, apiProjectFieldRepository, 2L, RAW_API_KEY, ApiKeyField.CLUB)
    }

    @AfterEach
    fun tearDown() {
        apiProjectFieldRepository.deleteAll()
        apiProjectRepository.deleteAll()
        clubRepository.deleteAll()
        studentRepository.deleteAll()
    }

    @Test
    fun `형식이 다른 교실 이름도 1자부터 20자까지 보낸 그대로 저장하고 돌려준다`() {
        val rooms = listOf("2-3", "세미나 2-3", "인공지능 1실", "A", "가".repeat(20))

        rooms.forEachIndexed { i, room -> create("동아리$i", room, 1101 + i).andExpect { status { isCreated() } } }

        assertEquals(rooms, savedRooms())
    }

    @Test
    fun `등록과 수정에서 앞뒤 공백을 지우고 이어진 공백은 한 칸으로 줄여 저장한다`() {
        create("가", "  인공지능 \u00A0 1실\u3000", 1101).andExpect { status { isCreated() } }
        assertEquals(listOf("인공지능 1실"), savedRooms())

        update("가", " 세미나\u3000\u3000 2-3 ").andExpect { status { isOk() } }
        assertEquals(listOf("세미나 2-3"), savedRooms())
    }

    @Test
    fun `공백만 다른 이름은 같은 교실로 보고 ROOM_ALREADY_IN_USE를 준다`() {
        create("가", "세미나 2-3", 1101).andExpect { status { isCreated() } }
        create("나", "2-3", 1102).andExpect { status { isCreated() } }

        create("다", " 세미나   2-3 ", 1103).andExpectRoomInUse()
        update("나", "세미나  2-3").andExpectRoomInUse()

        assertEquals(listOf("세미나 2-3", "2-3"), savedRooms())
    }

    @Test
    fun `자기 동아리의 교실은 공백을 다르게 적어도 그대로 두고 수정할 수 있다`() {
        create("가", "세미나 2-3", 1101).andExpect { status { isCreated() } }

        update("가", " 세미나  2-3").andExpect { status { isOk() } }

        assertEquals(listOf("세미나 2-3"), savedRooms())
    }

    @Test
    fun `비었거나 20자를 넘거나 화면을 속이는 문자가 있는 교실은 INVALID_INPUT`() {
        val invalidRooms = listOf(
            "", " ", "\u3000", "\u200B", "가".repeat(21),
            // 줄바꿈·탭, NUL, 글자 순서를 뒤집는 문자, 폭 없는 문자
            "2-3\n", "2\t3", "2\u00003", "2\u202E3", "2\u200B3",
        )
        create("가", "2-1", 1101).andExpect { status { isCreated() } }

        for (room in invalidRooms) {
            create("나", room, 1102).andExpectInvalidRoom()
            update("가", room).andExpectInvalidRoom()
        }

        assertEquals(listOf("2-1"), savedRooms())
    }

    @Test
    fun `교실을 null로 보내면 INVALID_INPUT`() {
        create("가", null, 1101).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
        }
        assertEquals(0, clubRepository.count())
    }

    @Test
    fun `검색은 공백을 정리한 이름이 정확히 같은 동아리만 찾는다`() {
        create("가", "세미나 2-3", 1101)
        create("나", "2-3", 1102)

        expectSearch("세미나 2-3", "가")
        expectSearch("  세미나 \u3000 2-3 ", "가")
        expectSearch("2-3", "나")
        expectSearch("세미나")
        expectSearch("ROOM_2_3")
    }

    @Test
    fun `검색할 교실이 비었거나 공백뿐이면 교실 조건 없이 찾는다`() {
        create("가", "세미나 2-3", 1101)
        create("나", "2-3", 1102)

        expectSearch("", "가", "나")
        expectSearch(" \u3000", "가", "나")
    }

    private fun create(name: String, room: String?, studentNumber: Int): ResultActionsDsl {
        val student = studentRepository.findAll().firstOrNull { it.studentNumber == studentNumber }
            ?: studentRepository.save(Student(studentNumber, "학생$studentNumber", LocalDate.of(2000, 1, 1), "s$studentNumber@dsm.hs.kr"))
        return mockMvc.post("/clubs") {
            header("Authorization", "Bearer $adminToken")
            contentType = MediaType.APPLICATION_JSON
            content = body(name, room, student.id!!)
        }
    }

    private fun update(name: String, room: String): ResultActionsDsl {
        val clubId = clubRepository.findAll().single { it.name == name }.id!!
        val managerId = studentRepository.findAllByClubIdIn(listOf(clubId)).single().id!!
        return mockMvc.patch("/clubs/$clubId") {
            header("Authorization", "Bearer $adminToken")
            contentType = MediaType.APPLICATION_JSON
            content = body(name, room, managerId)
        }
    }

    private fun body(name: String, room: String?, managerId: Long): String =
        jsonMapper.writeValueAsString(mapOf("name" to name, "room" to room, "manager" to managerId, "member" to listOf(managerId)))

    // 저장된 값을 조회 API로 등록 순서대로 읽는다.
    private fun savedRooms(): List<String> {
        val response = mockMvc.get("/clubs") { header("X-API-Key", RAW_API_KEY) }.andReturn().response
        return jsonMapper.readTree(response.getContentAsString(Charsets.UTF_8)).path("content").values().map { it.path("room").asString() }
    }

    private fun expectSearch(room: String, vararg expectedNames: String) {
        mockMvc.get("/clubs") {
            header("X-API-Key", RAW_API_KEY)
            param("room", room)
        }.andExpect {
            status { isOk() }
            jsonPath("$.totalCount") { value(expectedNames.size) }
            if (expectedNames.isNotEmpty()) jsonPath("$.content[*].name") { value(contains(*expectedNames)) }
        }
    }

    private fun ResultActionsDsl.andExpectRoomInUse() = andExpect {
        status { isBadRequest() }
        jsonPath("$.code") { value("ROOM_ALREADY_IN_USE") }
    }

    private fun ResultActionsDsl.andExpectInvalidRoom() = andExpect {
        status { isBadRequest() }
        jsonPath("$.code") { value("INVALID_INPUT") }
        jsonPath("$.message") { value(containsString("room: ")) }
    }

    private companion object {
        const val RAW_API_KEY = "xq_test-club-room-key"
    }
}
