package app.xquare.xquareopenapi.global.bulk

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.Size

// 일괄 등록 요청. items의 각 항목은 단건 등록 요청과 같고, 같은 검증을 받는다(@Valid).
// 검증 오류 메시지의 필드 경로는 items[3].name처럼 몇 번째 항목(0부터)인지 나온다.
@Schema(requiredProperties = ["items"])
data class BulkCreateRequest<T>(
    @field:Size(min = 1, max = MAX_ITEMS)
    @field:Valid
    @field:Schema(description = "등록할 항목(1~500개). 각 항목은 단건 등록 요청과 같다.")
    val items: List<T>,
) {
    companion object {
        const val MAX_ITEMS = 500
    }
}

@Schema(requiredProperties = ["ids"])
data class BulkCreateResponse(
    @field:Schema(description = "등록된 id. 요청 items와 같은 순서다.", example = "[1, 2, 3]")
    val ids: List<Long>,
)
