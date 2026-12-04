package app.xquare.xquareopenapi.domain.club.presentation.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(requiredProperties = ["logoUrl"])
data class ClubLogoResponse(
    @field:Schema(description = "업로드한 로고 이미지 주소", example = "/clubs/1/logo")
    val logoUrl: String,
)
