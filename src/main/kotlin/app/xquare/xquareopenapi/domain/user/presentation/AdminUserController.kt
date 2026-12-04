package app.xquare.xquareopenapi.domain.user.presentation

import app.xquare.xquareopenapi.domain.user.presentation.dto.AdminUserResponse
import app.xquare.xquareopenapi.domain.user.presentation.dto.AdminUserSearchRequest
import app.xquare.xquareopenapi.domain.user.presentation.dto.ChangeUserRoleRequest
import app.xquare.xquareopenapi.domain.user.usecase.ChangeUserRoleUseCase
import app.xquare.xquareopenapi.domain.user.usecase.GetUsersUseCase
import app.xquare.xquareopenapi.global.dto.PageResponse
import app.xquare.xquareopenapi.global.error.ErrorResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.extensions.Extension
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

// 관리자(ADMIN) 전용 사용자 목록·권한 변경. 권한은 SecurityConfig(/admin/users/**)에서 검사한다.
@Tag(name = "사용자")
@RestController
@RequestMapping("/admin/users")
class AdminUserController(
    private val getUsersUseCase: GetUsersUseCase,
    private val changeUserRoleUseCase: ChangeUserRoleUseCase,
) {

    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "getUsers",
        summary = "관리자 사용자 목록 조회",
        description = "가입한 사용자를 id 오름차순으로 페이지 조회합니다. 권한을 바꿀 대상을 찾는 데 씁니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "200", description = "사용자 목록")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun getUsers(@ParameterObject @ModelAttribute @Valid request: AdminUserSearchRequest): PageResponse<AdminUserResponse> =
        getUsersUseCase.execute(request)

    @PatchMapping("/{userId}/role", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "changeUserRole",
        summary = "관리자 사용자 권한 변경",
        description = "사용자의 권한(USER, ADMIN, SCHEDULE_MANAGER)을 바꿉니다. 자기 자신의 권한은 바꿀 수 없습니다(400 CANNOT_CHANGE_OWN_ROLE). " +
            "이미 발급된 액세스 토큰의 권한은 만료(1시간)까지 그대로이고, 다시 로그인하거나 토큰을 재발급받으면 새 권한이 적용됩니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "200", description = "바뀐 사용자")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT, CANNOT_CHANGE_OWN_ROLE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "TARGET_USER_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun changeRole(
        @AuthenticationPrincipal adminId: Long,
        @Parameter(description = "사용자 id", example = "1") @PathVariable userId: Long,
        @RequestBody request: ChangeUserRoleRequest,
    ): AdminUserResponse =
        changeUserRoleUseCase.execute(adminId, userId, request.role)
}
