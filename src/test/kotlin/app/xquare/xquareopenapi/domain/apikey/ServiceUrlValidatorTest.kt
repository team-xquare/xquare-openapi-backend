package app.xquare.xquareopenapi.domain.apikey

import app.xquare.xquareopenapi.domain.apikey.presentation.dto.ServiceUrlValidator
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// 서비스 URL 검증(#69 보안 리뷰 권장 1). 관리자가 승인 판단 때 보는 값이라 보이는 주소와 실제 호스트가 달라지는 값을 막는다.
class ServiceUrlValidatorTest {

    private val validator = ServiceUrlValidator()

    private fun valid(value: String?) = validator.isValid(value, null)

    @Test
    fun `http·https 주소와 null은 받는다`() {
        listOf(
            null,
            "http://a.b",
            "https://meal.example.com",
            "https://meal.example.com:8443/app?x=1&y=2#top",
            "https://xn--3e0b707e.kr/",
            "https://[::1]/",
            // 출력 가능한 ASCII의 양 끝 문자('!' 0x21, '~' 0x7E)
            "https://a.b/!~",
        ).forEach { assertTrue(valid(it), "$it") }
    }

    @Test
    fun `http·https가 아니거나 호스트가 없으면 막는다`() {
        listOf(
            "",
            "ftp://a.b",
            "javascript://a.b",
            "HTTPS://a.b",
            "meal.example.com",
            "/relative/path",
            "https://",
            "http://?",
            "http:///path",
            "https://a.b:port/",
        ).forEach { assertFalse(valid(it), "$it") }
    }

    @Test
    fun `사용자 정보가 붙은 주소는 막는다`() {
        listOf(
            "https://xquare.app@evil.example.com/",
            "https://user:pass@a.b/",
            "https://@a.b/",
        ).forEach { assertFalse(valid(it), "$it") }
    }

    @Test
    fun `공백·제어 문자·방향 전환 문자·ASCII 밖 문자는 막는다`() {
        listOf(
            "https://a b",
            "https://a.b/\u0000",
            "https://a.b/\u001F",
            "https://a.b/\u007F",
            "https://a.b/ ",
            "https://a.b/‮gpj.exe",
            "https://a.b/\n",
            "https://급식.kr/",
        ).forEach { assertFalse(valid(it), "$it") }
    }
}
