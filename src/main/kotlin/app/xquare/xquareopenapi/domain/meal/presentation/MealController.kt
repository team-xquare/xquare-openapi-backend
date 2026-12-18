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
        description = "날짜별 급식을 등록