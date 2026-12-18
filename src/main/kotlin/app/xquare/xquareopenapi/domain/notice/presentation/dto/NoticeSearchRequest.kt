package app.xquare.xquareopenapi.domain.notice.presentation.dto

import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size

data class NoticeSearchRequest(
    // 제목 또는 본문의 부분 일치. %, _, !는 글자 그대로 찾는다. 길이 제한은 관리자 신청 검색 keyword(30자)와 같다.
    // 검색창이 비었을 때 그대로 붙여 보내는 `keyword=`(빈 값)와 공백뿐인 값은 거르지 않는 것으로 본다(관리자 신청 keyword와 같은 규칙).
    @field:Parameter(description = "제목 또는 본문 부분 일치 검색(최대 30자). 앞뒤 공백은 지우고, 빈 값이나 공백만이면 거르지 않음. %, _, !는 글자 그대로 비교", example = "급식")
    @field:Size(max = 30)
    val keyword: String? = null,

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
