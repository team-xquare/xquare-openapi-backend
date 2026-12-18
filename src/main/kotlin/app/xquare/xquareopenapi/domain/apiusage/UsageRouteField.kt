package app.xquare.xquareopenapi.domain.apiusage

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField

// 저장된 MVC 템플릿과 활용신청 분야의 대응. 목록의 field 필터와 상세의 field가 같은 표를 쓴다.
// 인가 매처가 아니라 현행 MVC 템플릿을 열거한다. 미등록 경로는 첫 세그먼트가 같아도 어느 분야에도 속하지 않는다.
object UsageRouteField {
    private val ROUTES: Map<ApiKeyField, List<String>> = ApiKeyField.entries.associateWith { field ->
        when (field) {
            ApiKeyField.STUDENT -> listOf("/students", "/students/{studentId}")
            ApiKeyField.TEACHER -> listOf("/teachers", "/teachers/{teacherId}")
            ApiKeyField.CLUB -> listOf("/clubs", "/clubs/{clubId}")
            ApiKeyField.SCHEDULE -> listOf("/schedules", "/schedules/{scheduleId}")
            ApiKeyField.MEAL -> listOf("/meals", "/meals/{mealId}")
            ApiKeyField.TIMETABLE -> listOf("/timetables")
            ApiKeyField.STUDY_SUPERVISOR -> listOf("/study-supervisors", "/study-supervisors/day", "/study-supervisors/{studySupervisorId}")
        }
    }

    // 행 하나를 분류할 때 쓰는 역매핑. 대소문자까지 정확히 같은 템플릿만 맞는다(DB 정렬 규칙과 무관).
    private val FIELD_BY_ROUTE: Map<String, ApiKeyField> = ROUTES.flatMap { (field, routes) -> routes.map { it to field } }.toMap()

    fun routesFor(field: ApiKeyField): List<String> = ROUTES.getValue(field)

    fun fieldOf(route: String): ApiKeyField? = FIELD_BY_ROUTE[route]
}
