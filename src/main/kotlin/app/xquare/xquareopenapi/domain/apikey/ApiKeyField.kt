package app.xquare.xquareopenapi.domain.apikey

// 활용신청 분야. 키는 승인된 분야의 조회 API만 열 수 있다.
// 급식(MEAL)·시간표(TIMETABLE)는 공개 단계라 조회 API가 키 없이도 열려 있다(SecurityConfig의 키 체인에 넣지 않음).
// 그래도 신청해 두면 프로젝트가 쓰는 분야로 기록된다. 신청은 이메일 인증 없이 바로 승인한다(요청의 분야가 모두 공개일 때).
// 일정·동아리·자습 감독은 교내 단계라 이메일 인증 후 바로 승인하고, 학생·교직원은 제한 단계라 관리자 승인을 기다린다.
// 단계는 분야에 붙은 코드 상수다(관리자 화면에서 바꾸지 않음). Figma 활용신청 플로우(공개 / 중간 / 제한)를 따르며 디자인의 "중간"이 코드의 교내(SCHOOL)다.
enum class ApiKeyField(val level: AccessLevel) {
    STUDENT(AccessLevel.RESTRICTED),
    TEACHER(AccessLevel.RESTRICTED),
    // 동아리는 교내 단계라 이메일 인증 후 바로 승인한다(12/4 결정. 12/1 #80에서 제한으로 바꿨다가 12/4 다시 교내).
    CLUB(AccessLevel.SCHOOL),
    SCHEDULE(AccessLevel.SCHOOL),
    // 자습 감독은 교내 단계라 이메일 인증 후 바로 승인한다(12/1 결정).
    STUDY_SUPERVISOR(AccessLevel.SCHOOL),
    MEAL(AccessLevel.PUBLIC),
    TIMETABLE(AccessLevel.PUBLIC),
    ;

    // ApiKeyAuthenticationFilter가 키의 승인된 분야마다 이 권한을 주고, SecurityConfig가 경로별로 검사한다.
    val authority: String get() = "API_KEY_FIELD_$name"
}
