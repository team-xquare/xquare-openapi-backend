package app.xquare.xquareopenapi.domain.meal.usecase

import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealRequest
import app.xquare.xquareopenapi.global.bulk.createEachItem
import app.xquare.xquareopenapi.global.bulk.requireDistinctItems
import app.xquare.xquareopenapi.global.error.ErrorCode
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class BulkCreateMealsUseCase(
    private val createMealUseCase: CreateMealUseCase,
) {

    // 모두 등록하거나 하나도 등록하지 않는다. 날짜마다 급식 하나라서 요청 안에서 날짜가 겹치면 MEAL_ALREADY_EXISTS다.
    // 이 검사가 없으면 '급식 없음'(세 끼 빈 배열) 항목 뒤에 같은 날짜가 오면 앞 항목을 덮어쓴다(CreateMealUseCase 참고).
    @Transactional
    fun execute(requests: List<MealRequest>): List<Long> {
        requireDistinctItems(requests, ErrorCode.MEAL_ALREADY_EXISTS) { it.date }
        return createEachItem(requests, createMealUseCase::execute)
    }
}
