package app.xquare.xquareopenapi.domain.user.presentation.dto

import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.domain.user.User
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min

// role이 없거나 null이거나 Role에 없는 값이면 JSON 변환에서 실패해 400 INVALID_INPUT이다.
data class ChangeUserRoleRequest(
    @field:Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "바꿀 권한", example = "SCHEDULE_MANAGER")
    val role: Role,
)

// 관리자 사용자 목록·권한 변경 응답. 비밀번호 해시는 넣지 않는다.
@Schema(requiredProperties = ["id", "username", "name", "email", "role"])
data class AdminUserResponse(
    val id: Long,
    val username: String,
    val name: String,
    val email: String,
    val role: Role,
) {
    companion object {
        fun from(user: User) = AdminUserResponse(
            id = user.id!!,
            username = user.username,
            name = user.name,
            email = user.email,
            role = user.role,
        )
    }
}

data class AdminUserSearchRequest(
    // page × size(최대 100)가 int를 넘으면 Spring Data가 offset을 만들지 못하고 500을 낸다.
    @field:Parameter(description = "페이지 번호(0부터 시작)", example = "0")
    @field:Schema(defaultValue = "0")
    @field:Min(0)
    @field:Max(Int.MAX_VALUE / 100L)
    val page: Int = 0,

    @field:Parameter(description = "페이지당 개수(1~100)", example = "20")
    @field:Schema(defaultValue = "20")
    @field:Min(1)
    @field:Max(100)
    val size: Int = 20,
)
