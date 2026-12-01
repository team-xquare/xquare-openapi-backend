package app.xquare.xquareopenapi.domain.apikey.presentation.dto

import app.xquare.xquareopenapi.global.validation.CodePointLength
import app.xquare.xquareopenapi.global.validation.NotBlankText
import app.xquare.xquareopenapi.global.validation.SafeText
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size

// 프로젝트는 이름(과 선택 입력인 서비스 URL)만으로 만든다. 분야·사용 목적·이메일 인증은 분야 신청(POST /projects/{id}/fields)에서 받는다.
// 수정(PATCH /projects/{id})도 같은 DTO로 모든 값을 받아 통째로 바꾼다.
data class CreateProjectRequest(
    // 같은 사용자 안에서 겹치지 않아야 한다.
    @field:NotBlankText
    @field:CodePointLength(max = 30)
    @field:SafeText
    @field:Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 30)
    val name: String,

    // http·https 주소. 없으면 null. 규칙은 ProjectServiceUrl.kt의 @ServiceUrl
    @field:Size(max = SERVICE_URL_MAX_LENGTH)
    @field:ServiceUrl
    val serviceUrl: String? = null,
)
