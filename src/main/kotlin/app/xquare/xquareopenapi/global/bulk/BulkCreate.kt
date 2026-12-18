package app.xquare.xquareopenapi.global.bulk

import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException

// 일괄 등록 API가 같이 쓴다. 호출하는 UseCase가 트랜잭션 하나로 묶으므로, 한 항목이라도 실패하면 아무것도 저장되지 않는다.

// 요청 안에서 key가 겹치는 항목이 있으면, 뒤에 나온 항목의 순서를 붙여 단건 등록의 중복과 같은 에러로 던진다.
// DB에 쓰기 전에 검사한다. 급식은 '급식 없음' 표시를 새 메뉴로 바꾸는 규칙 때문에, 같은 날짜가 두 번 오면 DB 검사로는 409가 나지 않는다.
fun <T, K> requireDistinctItems(items: List<T>, duplicate: ErrorCode, key: (T) -> K) {
    val seen = HashSet<K>()
    items.forEachIndexed { index, item ->
        if (!seen.add(key(item))) throw XquareException(duplicate).atItem(index)
    }
}

// 항목마다 단건 등록 로직(create)을 실행해 id를 요청 순서대로 모은다. 실패한 항목의 순서를 에러 메시지에 붙인다.
fun <T> createEachItem(items: List<T>, create: (T) -> Long): List<Long> =
    items.mapIndexed { index, item ->
        try {
            create(item)
        } catch (e: XquareException) {
            throw e.atItem(index)
        }
    }
