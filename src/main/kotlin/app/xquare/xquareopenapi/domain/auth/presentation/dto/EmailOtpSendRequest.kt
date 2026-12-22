package app.xquare.xquareopenapi.domain.auth.presentation.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(requiredProperties = ["email"])
data class EmailOtpSendRequest(
    @field:Schema(description = "인증코드를 받을 이메일(@dsm.hs.kr)", example = "example@dsm.hs.kr")
    val email: String,
    @field:Schema(
        description = "인증코드 용도. SIGNUP이면 이미 가입된 이메일을 409 EMAIL_ALREADY_EXISTS로, " +
            "PASSWORD_RESET이면 가입되지 않은 이메일을 404 USER_NOT_FOUND로 발송 전에 거절한다. 없으면 가입 여부를 보지 않는다(API 키 신청 등).",
        example = "SIGNUP",
        nullable = true,
    )
    val purpose: EmailOtpPurpose? = null,
)
