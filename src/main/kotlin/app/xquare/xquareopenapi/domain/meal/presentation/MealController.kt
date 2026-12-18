package app.xquare.xquareopenapi.domain.meal.presentation

import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealListResponse
import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealRequest
import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealResponse
import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealSearchRequest
import app.xquare.xquareopenapi.domain.meal.usecase.BulkCreateMealsUseCase
import app.xquare.xquareopenapi.domain.meal.usecase.CreateMealUseCase
import app.xquare.xquareopenapi.domain.meal.usecase.DeleteMealUseCase
import app.xquare.xquareopenapi.domain.meal.usecase.GetMealUseCase
import app.xquare.xquareopenapi.domain.meal.usecase.GetMealsUseCase
import app.xquare.xquareopenapi.domain.meal.usecase.UpdateMealUseCase
import app.xquare.xquareopenapi.global.bulk.BulkCreateRequest
import app.xquare.xquareopenapi.global.bulk.BulkCreateResponse
import app.xquare.xquareopenapi.global.dto.MessageResponse
import app.xquare.xquareopenapi.global.error.ErrorResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.extensions.Extension
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI

// 권한(조회는 API 키 MEAL 분야, 등록·수정·삭제는 ADMIN)은 SecurityConfig에서 검사한다.
@Tag(name = "급식")
@RestController
@RequestMapping("/meals")
class MealController(
    private val getMealsUseCase: GetMealsUseCase,
    private val createMealUseCase: CreateMealUseCase,
    private val bulkCreateMealsUseCase: BulkCreateMealsUseCase,
    private val getMealUseCase: GetMealUseCase,
    private val updateMealUseCase: UpdateMealUseCase,
    private val deleteMealUseCase: DeleteMealUseCase,
) {

    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "getMonthlyMeals",
        summary = "월간 급식 조회",
        description = "startDate~finishDate(최대 92일) 기간의 급식 목록을 날짜 순으로 반환합니다. 둘 다 생략하면 이번 달(서울 시간) 1일~말일입니다. " +
            "관리자가 '급식 없음'으로 표시한 날짜도 noMeal=true(세 끼 모두 빈 배열)로 포함하고 totalCount에도 셉니다. 인증: API 키(X-API-Key, MEAL 분야).",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "API_KEY")])],
    )
    @ApiResponse(responseCode = "200", description = "기간 내 급식 목록")
    @ApiResponse(responseCode = "400", description = "INVALID_DATE_RANGE / INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_API_KEY / API_KEY_EXPIRED", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "API_KEY_FIELD_FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun getMeals(@ParameterObject @ModelAttribute @Valid request: MealSearchRequest): MealListResponse =
        getMealsUseCase.execute(request)

    @PostMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "createMeal",
        summary = "급식 등록",
        description = "날짜별 급식을 등록합니다. 세 끼 모두 빈 배열이면 '급식 없음'으로 표시합니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(
        responseCode = "201",
        description = "생성됨",
        headers = [Header(name = "Location", description = "생성된 리소스를 상세조회하는 URI", schema = Schema(type = "string", format = "uri-reference", example = "/meals/1"))],
        content = [Content(schema = Schema(implementation = MessageResponse::class))],
    )
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "409", description = "MEAL_ALREADY_EXISTS / CONCURRENT_UPDATE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun createMeal(@RequestBody @Valid request: MealRequest): ResponseEntity<MessageResponse> {
        val mealId = createMealUseCase.execute(request)
        return ResponseEntity.created(URI.create("/meals/$mealId")).body(MessageResponse("생성되었습니다."))
    }

    @PostMapping("/bulk", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "createMealsBulk",
        summary = "급식 일괄 등록",
        description = "급식을 한 번에 여러 개(1~500개) 등록하고 등록된 id를 요청 순서대로 반환합니다. 각 항목은 단건 등록 요청과 같고 같은 규칙으로 검사합니다. " +
            "한 항목이라도 실패하면 아무것도 등록하지 않고, 에러 메시지에 실패한 항목 순서(0부터)를 items[3] 형식으로 붙입니다. 날짜가 DB의 급식이나 요청 안의 다른 항목과 겹치면 409입니다('급식 없음' 표시는 단건 등록처럼 새 급식으로 바뀝니다). 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "201", description = "생성됨")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "409", description = "MEAL_ALREADY_EXISTS / CONCURRENT_UPDATE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun createMealsBulk(@RequestBody @Valid request: BulkCreateRequest<MealRequest>): ResponseEntity<BulkCreateResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(BulkCreateResponse(bulkCreateMealsUseCase.execute(request.items)))

    @GetMapping("/{mealId}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "getMeal",
        summary = "급식 조회",
        description = "급식 정보 1건을 id로 조회합니다. '급식 없음'으로 표시된 날짜는 noMeal=true(세 끼 모두 빈 배열)로 줍니다. 인증: API 키(X-API-Key, MEAL 분야).",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "API_KEY")])],
    )
    @ApiResponse(responseCode = "200", description = "급식 상세")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_API_KEY / API_KEY_EXPIRED", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "API_KEY_FIELD_FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "MEAL_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun getMeal(@Parameter(description = "조회할 급식 정보 id", example = "1") @PathVariable mealId: Long): MealResponse =
        getMealUseCase.execute(mealId)

    @PatchMapping("/{mealId}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "updateMeal",
        summary = "급식 수정",
        description = "급식 정보를 수정합니다. 등록과 같은 모든 필드를 받아 통째로 바꿉니다. '급식 없음'(noMeal=true) 행도 수정할 수 있고, 메뉴를 넣으면 급식이 됩니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "200", description = "수정됨")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "MEAL_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "409", description = "MEAL_ALREADY_EXISTS / CONCURRENT_UPDATE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun updateMeal(
        @Parameter(description = "수정할 급식 정보 id", example = "1") @PathVariable mealId: Long,
        @RequestBody @Valid request: MealRequest,
    ): MessageResponse {
        updateMealUseCase.execute(mealId, request)
        return MessageResponse("수정되었습니다.")
    }

    // 다른 삭제 API(200 + message)와 달리 OPN-172 계약대로 본문 없는 204를 준다.
    @DeleteMapping("/{mealId}", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "deleteMeal",
        summary = "급식 삭제",
        description = "급식 정보 1건을 삭제합니다. 성공하면 본문 없이 204입니다. 행을 지울 뿐이라, 나이스에 급식이 있는 날짜면 다음 나이스 동기화(매일 04:00, 이번 달·다음 달)가 그 급식을 다시 만듭니다. " +
            "'급식 없음'(noMeal=true) 행을 지우면 그 날짜는 나이스 급식으로 돌아갑니다. 그날을 급식 없이 두려면 삭제 대신 세 끼를 모두 빈 배열로 저장합니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "204", description = "삭제됨(본문 없음)")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "MEAL_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun deleteMeal(@Parameter(description = "삭제할 급식 정보 id", example = "1") @PathVariable mealId: Long): ResponseEntity<Void> {
        deleteMealUseCase.execute(mealId)
        return ResponseEntity.noContent().build()
    }
}
