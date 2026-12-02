package app.xquare.xquareopenapi.domain.apikey

import app.xquare.xquareopenapi.domain.apikey.presentation.dto.ApiApplicationRejectRequest
import app.xquare.xquareopenapi.domain.apikey.presentation.dto.ApplyProjectFieldsRequest
import app.xquare.xquareopenapi.domain.apikey.presentation.dto.CreateProjectRequest
import jakarta.validation.Validation
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 길이를 UTF-16 단위가 아니라 글자(코드 포인트)로 세는지, 그리고 제어·방향 전환 문자 규칙을 DB 없이 확인한다.
class CodePointLengthTest {

    private val validator = Validation.buildDefaultValidatorFactory().validator

    @Test
    fun `프로젝트 이름은 이모지 30개까지 받고 31개부터 거절한다`() {
        assertEquals(emptySet(), violations(CreateProjectRequest("😀".repeat(30))))
        assertEquals(setOf("name"), violations(CreateProjectRequest("😀".repeat(31))))
        assertEquals(emptySet(), violations(CreateProjectRequest("가".repeat(30))))
        assertEquals(setOf("name"), violations(CreateProjectRequest("가".repeat(31))))
        // 보충 평면 문자와 BMP 문자가 섞여도 글자 수로 센다(UTF-16으로는 45).
        assertEquals(emptySet(), violations(CreateProjectRequest("😀".repeat(15) + "a".repeat(15))))
    }

    @Test
    fun `사용 목적과 반려 사유는 이모지 200개까지 받고 201개부터 거절한다`() {
        val purpose = { text: String -> ApplyProjectFieldsRequest.FieldApplication(ApiKeyField.MEAL, text) }

        assertEquals(emptySet(), violations(purpose("😀".repeat(200))))
        assertEquals(setOf("purpose"), violations(purpose("😀".repeat(201))))
        assertEquals(emptySet(), violations(ApiApplicationRejectRequest("😀".repeat(200))))
        assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest("😀".repeat(201))))
    }

    @Test
    fun `한 줄 입력은 줄바꿈도 거절하고 여러 줄 입력은 줄바꿈만 허용한다`() {
        assertEquals(setOf("name"), violations(CreateProjectRequest("a\nb")))
        assertEquals(setOf("name"), violations(CreateProjectRequest("a\rb")))
        assertEquals(emptySet(), violations(ApiApplicationRejectRequest("a\nb\r\nc")))
        assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest("a\tb")))
        assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest("a\u202Eb")))
    }

    @Test
    fun `방향 전환 문자 경계는 U+202A부터 U+202E, U+2066부터 U+2069까지이고 바로 옆 문자는 허용한다`() {
        val forbidden = ('\u202A'..'\u202E') + ('\u2066'..'\u2069') + listOf('\u200E', '\u200F', '\u061C')
        forbidden.forEach { assertEquals(setOf("name"), violations(CreateProjectRequest("a${it}b")), "U+%04X".format(it.code)) }
        listOf('\u202F', '\u2065', '\u206A', '\u200A', '\u2061', '가', 'é').forEach {
            assertTrue(violations(CreateProjectRequest("a${it}b")).isEmpty(), "U+%04X".format(it.code))
        }
    }

    @Test
    fun `줄 구분자와 폭 없는 문자는 이름에서 거절한다`() {
        listOf('\u2028', '\u2029', '\u200B', '\u200C', '\u200D', '\u2060', '\uFEFF').forEach {
            assertEquals(setOf("name"), violations(CreateProjectRequest("a${it}b")), "U+%04X".format(it.code))
        }
    }

    @Test
    fun `사용 목적과 반려 사유는 U+2028과 U+2029를 거절하고 폭 없는 문자와 이모지 결합은 허용한다`() {
        val purpose = { text: String -> ApplyProjectFieldsRequest.FieldApplication(ApiKeyField.MEAL, text) }

        listOf('\u2028', '\u2029').forEach {
            assertEquals(setOf("purpose"), violations(purpose("a${it}b")), "U+%04X".format(it.code))
            assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest("a${it}b")), "U+%04X".format(it.code))
        }
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        assertEquals(emptySet(), violations(purpose(family)))
        assertEquals(emptySet(), violations(ApiApplicationRejectRequest("사유 $family\u200B")))
    }

    @Test
    fun `유니코드 공백만 있는 이름·사용 목적·반려 사유는 거절한다`() {
        val blanks = listOf("\u00A0", "\u2007", "\u202F", "\u3000", " \u00A0\t ", "\u2003\u2003", "\u1680", "\u2009")
        blanks.forEach {
            assertEquals(setOf("name"), violations(CreateProjectRequest(it)), "name %04X".format(it[0].code))
            assertEquals(setOf("purpose"), violations(ApplyProjectFieldsRequest.FieldApplication(ApiKeyField.MEAL, it)))
            assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest(it)))
        }
        assertEquals(emptySet(), violations(CreateProjectRequest("\u00A0가\u00A0")))
    }

    @Test
    fun `변형 선택자와 결합 자소 결합 방지 같은 Default_Ignorable 문자만 있는 값은 거절하고 보이는 글자와 함께 오면 통과한다`() {
        val purpose = { text: String -> ApplyProjectFieldsRequest.FieldApplication(ApiKeyField.MEAL, text) }
        // 변형 선택자(U+FE00, U+FE0F, U+E0100, U+E01EF), U+034F, 크메르 U+17B4·17B5, 몽골어 U+180B·U+180F, 배정되지 않은 U+2065·U+FFF0·U+E0FFF.
        val ignorable = listOf(
            "\uFE00", "\uFE0F", "\uDB40\uDD00", "\uDB40\uDDEF", "\u034F", "\u17B4", "\u17B5", "\u180B", "\u180F",
            "\u2065", "\uFFF0", "\uDB43\uDFFF", "\uFE0F\uFE0F", "\u034F\u200B\uFE0F \u17B4",
        )
        ignorable.forEach {
            val label = "U+%04X".format(it.codePointAt(0))
            assertEquals(setOf("name"), violations(CreateProjectRequest(it)), "name $label")
            assertEquals(setOf("purpose"), violations(purpose(it)), "purpose $label")
            assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest(it)), "reason $label")
        }
        // 이모지 뒤 변형 선택자(❤️ U+2764 U+FE0F), 키캡(1️⃣), 보이는 글자 사이의 U+034F는 보이는 글자가 있으므로 통과한다.
        listOf("\u2764\uFE0F", "1\uFE0F\u20E3", "\uFE0F가", "가\u034F나", "\u17B4a").forEach {
            assertEquals(emptySet(), violations(CreateProjectRequest(it)), "name %s".format(it))
            assertEquals(emptySet(), violations(purpose(it)), "purpose %s".format(it))
            assertEquals(emptySet(), violations(ApiApplicationRejectRequest(it)), "reason %s".format(it))
        }
    }

    @Test
    fun `보이는 글자가 없는 서식 문자와 채움 문자만 있는 이름·사용 목적·반려 사유는 거절한다`() {
        // 한글 채움(U+115F, U+1160, U+3164, U+FFA0), 점자 빈칸(U+2800), 서식 문자(폭 없는 문자, 방향 표시, 소프트 하이픈, 태그 문자).
        val invisible = listOf(
            "\u3164", "\u115F", "\u1160", "\uFFA0", "\u2800", "\u200B", "\u200D", "\u2060", "\uFEFF", "\u00AD", "\u061C",
            "\u3164\u3164", "\u115F\u1160\u3164\uFFA0\u2800", " \u3164\u200B\u00A0", "\uDB40\uDC20",
        )
        invisible.forEach {
            val label = "U+%04X".format(it.codePointAt(0))
            assertEquals(setOf("name"), violations(CreateProjectRequest(it)), "name $label")
            assertEquals(setOf("purpose"), violations(ApplyProjectFieldsRequest.FieldApplication(ApiKeyField.MEAL, it)), "purpose $label")
            assertEquals(setOf("reason"), violations(ApiApplicationRejectRequest(it)), "reason $label")
        }
    }

    @Test
    fun `보이는 글자가 하나라도 있으면 채움 문자가 섞여 있어도 통과하고 경계 바로 옆 문자는 빈 글자가 아니다`() {
        val purpose = { text: String -> ApplyProjectFieldsRequest.FieldApplication(ApiKeyField.MEAL, text) }

        assertEquals(emptySet(), violations(purpose("\u3164가\u2800")))
        assertEquals(emptySet(), violations(ApiApplicationRejectRequest("\u200B사유\u200B")))
        // 채움 문자와 이웃한 U+3163(ㅣ), U+3165(ㅥ), U+115E, U+1161(ᅡ), U+FF9F, U+FFA1(ᄀ 반각), U+27FF, U+2801(점자 점 1)은 보이는 글자다.
        listOf("\u3163", "\u3165", "\u115E", "\u1161", "\uFF9F", "\uFFA1", "\u27FF", "\u2801").forEach {
            assertTrue(violations(purpose(it)).isEmpty(), "U+%04X".format(it.codePointAt(0)))
        }
        // 이모지 결합 문자열은 결합 문자가 있어도 이모지가 보이므로 통과한다.
        assertEquals(emptySet(), violations(purpose("\uD83D\uDC68\u200D\uD83D\uDC69")))
    }

    private fun violations(target: Any): Set<String> = validator.validate(target).map { it.propertyPath.toString() }.toSet()
}
