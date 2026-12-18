package app.xquare.xquareopenapi.domain.meal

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
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class MealBulkCreateTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val mealRepository: MealRepository,
    private val jsonMapper: JsonMapper,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)

    @AfterEach
    fun tearDown() {
        mealRepository.deleteAll()
    }

    @Test
    fun `일괄 등록하면 모두 저장하고 id를 요청 순서대로 준다`() {
        val response = mockMvc.post("/meals/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-02", lunch = """["둘째 날"]"""), item("2026-09-01", lunch = """["첫째 날"]"""), item("2026-09-03", breakfast = "[]", lunch = "[]", dinner = "[]")))
        }.andExpect {
            status { isCreated() }
        }.andReturn().response

        val ids = jsonMapper.readTree(response.contentAsString).path("ids").let { ids -> (0 until ids.size()).map { ids.get(it).asLong() } }
        val saved = ids.map { mealRepository.findById(it).orElseThrow() }
        assertEquals(listOf(LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 3)), saved.map { it.date })
        assertEquals(listOf(listOf("둘째 날"), listOf("첫째 날"), emptyList()), saved.map { it.lunch })
        assertEquals(listOf("볶음밥"), saved[0].breakfast)
        assertTrue(saved.all { it.editedByAdmin })
        // 세 끼를 모두 비운 항목은 단건 등록처럼 '급식 없음' 표시가 된다.
        assertEquals(listOf(false, false, true), saved.map { it.isNoMeal })
    }

    @Test
    fun `DB의 '급식 없음' 표시는 단건 등록처럼 새 급식으로 바꾼다`() {
        val marker = mealRepository.save(Meal.noMeal(LocalDate.of(2026, 9, 1)))

        mockMvc.post("/meals/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-01")))
        }.andExpect {
            status { isCreated() }
            jsonPath("$.ids[0]") { value(marker.id!!) }
        }
        assertEquals(listOf("볶음밥"), mealRepository.findAll().single().breakfast)
    }

    @Test
    fun `항목 검증에 실패하면 몇 번째 항목인지 알려 주고 아무것도 저장하지 않는다`() {
        mockMvc.post("/meals/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-01"), item("2026-09-02", lunch = """[" "]""")))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
            jsonPath("$.message") { value(containsString("items[1].lunch[0]")) }
        }
        assertEquals(0, mealRepository.count())
    }

    @Test
    fun `요청 안에서 날짜가 겹치면 뒤 항목 순서를 붙인 MEAL_ALREADY_EXISTS이고 아무것도 저장하지 않는다`() {
        // 앞 항목이 '급식 없음'(세 끼 빈 배열)이어도 뒤 항목이 덮어쓰지 않고 409다.
        listOf("[]", """["백미밥"]""").forEach { firstLunch ->
            mockMvc.post("/meals/bulk") {
                bearer(adminToken)
                json(items(item("2026-09-01", breakfast = "[]", lunch = firstLunch, dinner = "[]"), item("2026-09-02"), item("2026-09-01")))
            }.andExpect {
                status { isConflict() }
                jsonPath("$.code") { value("MEAL_ALREADY_EXISTS") }
                jsonPath("$.message") { value("items[2]: 해당 날짜의 급식 정보가 이미 존재합니다.") }
            }
        }
        assertEquals(0, mealRepository.count())
    }

    @Test
    fun `DB에 있는 날짜가 있으면 MEAL_ALREADY_EXISTS이고 앞에서 저장한 항목도 되돌린다`() {
        mealRepository.save(Meal(LocalDate.of(2026, 9, 3), listOf("기존"), emptyList(), emptyList(), editedByAdmin = true))

        mockMvc.post("/meals/bulk") {
            bearer(adminToken)
            json(items(item("2026-09-01"), item("2026-09-02"), item("2026-09-03")))
        }.andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("MEAL_ALREADY_EXISTS") }
            jsonPath("$.message") { value("items[2]: 해당 날짜의 급식 정보가 이미 존재합니다.") }
        }
        assertEquals(listOf(LocalDate.of(2026, 9, 3)), mealRepository.findAll().map { it.date })
    }

    @Test
    fun `items가 비었거나 500개를 넘으면 INVALID_INPUT`() {
        listOf(0, 501).forEach { count ->
            mockMvc.post("/meals/bulk") {
                bearer(adminToken)
                json(items(*Array(count) { item(LocalDate.of(2026, 1, 1).plusDays(it.toLong()).toString()) }))
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_INPUT") }
                jsonPath("$.message") { value(containsString("items: ")) }
            }
        }
        assertEquals(0, mealRepository.count())
    }

    @Test
    fun `USER 토큰이면 403 FORBIDDEN이고 토큰이 없으면 401 INVALID_TOKEN`() {
        mockMvc.post("/meals/bulk") {
            bearer(userToken)
            json(items(item("2026-09-01")))
        }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        mockMvc.post("/meals/bulk") {
            json(items(item("2026-09-01")))
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        assertEquals(0, mealRepository.count())
    }

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun MockHttpServletRequestDsl.json(body: String) {
        contentType = MediaType.APPLICATION_JSON
        content = body
    }

    private fun items(vararg items: String) = items.joinToString(",", """{"items":[""", "]}")

    private fun item(date: String, breakfast: String = """["볶음밥"]""", lunch: String = """["백미밥"]""", dinner: String = """["카레"]""") =
        """{"date":"$date","breakfast":$breakfast,"lunch":$lunch,"dinner":$dinner}"""
}
