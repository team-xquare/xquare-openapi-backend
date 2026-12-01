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
        listOf('\u2029', '\u202F', '\u2065', '\u206A', '\u200D', '가', 'é').forEach {
            assertTrue(violations(CreateProjectRequest("a${it}b")).isEmpty(), "U+%04X".format(it.code))
        }
    }

    private fun violations(target: Any): Set<String> = validator.validate(target).map { it.propertyPath.toString() }.toSet()
}
