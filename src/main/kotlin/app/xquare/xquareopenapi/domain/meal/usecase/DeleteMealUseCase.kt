package app.xquare.xquareopenapi.domain.meal.usecase

import app.xquare.xquareopenapi.domain.meal.MealRepository
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteMealUseCase(
    private val mealRepository: MealRepository,
) {

    // 행을 지울 뿐이다. 나이스에 급식이 있는 날짜면 다음 동기화(이번 달·다음 달)가 그 급식을 다시 만든다.
    // '급식 없음' 표시를 지우면 그 날짜는 나이스 급식으로 돌아간다. 그날을 비워 두려면 세 끼를 모두 빈 배열로 저장한다.
    // 같은 급식을 동시에 지우면 먼저 지운 쪽만 성공하고 나머지는 404다(교직원 삭제와 같은 방식).
    @Transactional
    fun execute(mealId: Long) {
        if (mealRepository.deleteByIdReturningCount(mealId) == 0) {
            throw XquareException(ErrorCode.MEAL_NOT_FOUND)
        }
    }
}
