package app.xquare.xquareopenapi.global.error

import java.time.Duration

// retryAfter가 있으면 응답에 Retry-After 헤더(초)를 붙인다. 응답 메시지는 message다(기본은 에러 코드의 메시지).
// 기본 인자 대신 보조 생성자를 쓴다. 기본 인자는 모든 호출부에 비트마스크 상수를 만들어 등가 뮤턴트만 늘린다.
class XquareException(
    val errorCode: ErrorCode,
    val retryAfter: Duration?,
    override val message: String,
) : RuntimeException(message) {
    constructor(errorCode: ErrorCode) : this(errorCode, null, errorCode.message)
    constructor(errorCode: ErrorCode, retryAfter: Duration?) : this(errorCode, retryAfter, errorCode.message)

    // 일괄 등록에서 몇 번째 항목(0부터)이 실패했는지 메시지 앞에 붙인다. 검증 오류의 필드 경로(items[3].name)와 같은 형식이다.
    fun atItem(index: Int) = XquareException(errorCode, retryAfter, "items[$index]: $message")
}
