package app.xquare.xquareopenapi.domain.apiusage

// 관리자 사용 기록 목록의 상태 묶음 필터. 저장된 http_status에 범위 조건으로 적용한다(양 끝 포함).
// max가 null이면 위 끝을 두지 않는다(ERROR = 400 이상 전부).
enum class UsageStatusGroup(val min: Int, val max: Int?) {
    CLIENT_ERROR(400, 499),
    SERVER_ERROR(500, 599),
    ERROR(400, null),
}
