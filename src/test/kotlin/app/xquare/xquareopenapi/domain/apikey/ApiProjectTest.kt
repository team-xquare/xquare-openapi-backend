package app.xquare.xquareopenapi.domain.apikey

import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApiProjectTest {

    @Test
    fun `키를 발급한 프로젝트는 갱신하면 키는 그대로 두고 만료 시각만 지금부터 60일 뒤로 늦춘다`() {
        val project = ApiProject(1L, "급식 알리미", NOW)
        project.issueKey(NOW)
        val keyHash = project.keyHash

        project.renewKey(LATER)

        assertEquals(keyHash, project.keyHash)
        assertEquals(NOW, project.issuedAt)
        assertEquals(LATER.plusDays(60), project.expiresAt)
    }

    @Test
    fun `키가 발급되지 않은 프로젝트를 갱신하면 IllegalStateException이고 만료 시각은 그대로 null이다`() {
        val project = ApiProject(1L, "급식 알리미", NOW)

        assertFailsWith<IllegalStateException> { project.renewKey(LATER) }
        assertNull(project.expiresAt)
    }

    @Test
    fun `발급과 재발급은 지금 키 원문의 앞 11글자를 남기고 갱신은 바꾸지 않는다`() {
        val project = ApiProject(1L, "급식 알리미", NOW)
        assertNull(project.keyPrefix)

        val first = project.issueKey(NOW)
        // 사용 기록의 key_prefix와 같은 형식: "xq_" + 8글자
        assertEquals(11, project.keyPrefix!!.length)
        assertEquals(first.substring(0, 11), project.keyPrefix)
        assertTrue(project.keyPrefix!!.startsWith("xq_"))

        project.renewKey(LATER)
        assertEquals(first.substring(0, 11), project.keyPrefix)

        val second = project.issueKey(LATER)
        assertEquals(second.substring(0, 11), project.keyPrefix)
        assertEquals(ApiKeySecret.hash(second), project.keyHash)
    }

    companion object {
        private val NOW = LocalDateTime.of(2026, 11, 24, 10, 0)
        private val LATER = LocalDateTime.of(2026, 12, 1, 10, 0)
    }
}
