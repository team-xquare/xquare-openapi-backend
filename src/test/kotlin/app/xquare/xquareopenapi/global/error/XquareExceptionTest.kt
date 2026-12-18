package app.xquare.xquareopenapi.global.error

import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.test.assertEquals

class XquareExceptionTest {

    @Test
    fun `예외 메시지는 에러 코드의 메시지다`() {
        // 응답은 errorCode로 만들지만 로그에는 예외 메시지가 남는다.
        assertEquals("아이디 또는 비밀번호가 올바르지 않습니다.", XquareException(ErrorCode.INVALID_CREDENTIALS).message)
    }

    @Test
    fun `atItem은 에러 코드와 Retry-After를 유지하고 메시지 앞에 항목 순서를 붙인다`() {
        val e = XquareException(ErrorCode.STUDENT_NUMBER_ALREADY_EXISTS, Duration.ofSeconds(3)).atItem(4)
        assertEquals(ErrorCode.STUDENT_NUMBER_ALREADY_EXISTS, e.errorCode)
        assertEquals(Duration.ofSeconds(3), e.retryAfter)
        assertEquals("items[4]: 이미 사용 중인 학번입니다.", e.message)
    }
}
