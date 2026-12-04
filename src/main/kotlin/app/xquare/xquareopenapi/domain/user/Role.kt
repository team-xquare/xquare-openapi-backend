package app.xquare.xquareopenapi.domain.user

import com.fasterxml.jackson.annotation.JsonCreator

// SCHEDULE_MANAGER는 학생회·자치부용이다. 일정 등록·수정·삭제만 ADMIN과 같고 나머지는 USER와 같다.
// 값을 더하면 운영 DB의 users.role enum도 ALTER로 맞춘다(docs/schema/users.sql).
enum class Role {
    USER,
    ADMIN,
    SCHEDULE_MANAGER,
    ;

    companion object {
        // Jackson 기본 동작은 숫자를 enum 순번으로 받아 {"role":1}이 ADMIN이 된다. 권한 변경 요청에서 그런 실수를 막으려고 이름만 받는다.
        // 숫자는 문자열 "1"로 바뀌어 들어와 valueOf에서 실패하고, 400 INVALID_INPUT이 된다.
        @JvmStatic
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        fun fromName(name: String): Role = valueOf(name)
    }
}
