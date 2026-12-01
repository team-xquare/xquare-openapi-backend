package app.xquare.xquareopenapi.domain.apikey.presentation.dto

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.global.validation.CodePointLength
import app.xquare.xquareopenapi.global.validation.NotBlankText
import app.xquare.xquareopenapi.global.validation.SafeText
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

data class ApplyProjectFieldsRequest(
    // 분야마다 사용 목적을 받는다. 같은 분야를 두 번 넣으면 어느 목적인지 알 수 없어 400이다.
    @field:NotEmpty
    @field:Valid
    val fields: List<FieldApplication>,

    // POST /auth/email/otp/verify가 준 토큰. 로그인한 사용자의 이메일로 받은 것이어야 한다.
    // 요청의 분야가 모두 공개(PUBLIC)면 생략할 수 있고(보내도 쓰지 않으며 지우지도 않는다), 교내·제한 분야가 하나라도 있으면 필수다.
    // 보냈는데 공백뿐이면 400이다.
    @field:Pattern(regexp = ".*\\S.*")
    @field:Schema(
        description = "POST /auth/email/otp/verify가 준 토큰. 요청의 분야가 모두 공개(MEAL·TIMETABLE)면 생략할 수 있고 보내도 쓰지 않습니다. 교내·제한 분야가 하나라도 있으면 필수입니다(없으면 403 EMAIL_NOT_VERIFIED).",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val emailVerifiedToken: String? = null,

    // 프로젝트의 서비스 URL. 있으면 프로젝트의 값을 이 값으로 바꾸고, 없으면 기존 값을 그대로 둔다(지우려면 PATCH /projects/{id}).
    // 검증 규칙은 프로젝트 생성·수정의 serviceUrl과 같다(ProjectServiceUrl.kt의 @ServiceUrl).
    @field:Size(max = SERVICE_URL_MAX_LENGTH)
    @field:ServiceUrl
    val serviceUrl: String? = null,
) {
    data class FieldApplication(
        val field: ApiKeyField,

        @field:NotBlankText
        @field:CodePointLength(max = 200)
        @field:SafeText(allowLineBreaks = true)
        @field:Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 200)
        val purpose: String,
    )
}
