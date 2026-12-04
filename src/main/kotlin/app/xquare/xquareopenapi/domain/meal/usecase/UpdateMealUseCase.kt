package app.xquare.xquareopenapi.domain.meal.usecase

import app.xquare.xquareopenapi.domain.meal.Meal
import app.xquare.xquareopenapi.domain.meal.MealRepository
import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealRequest
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import app.xquare.xquareopenapi.global.error.violates
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UpdateMealUseCase(
    private val mealRepository: MealRepository,
) {

    // 수정한 급식은 이후 나이스 동기화가 덮어쓰지 않는다. 세 끼를 모두 비우면 '급식 없음' 표시가 된다.
    // '급식 없음' 표시도 조회에 noMeal=true로 나오는 행이라 그 id로 수정할 수 있다(메뉴를 넣으면 급식이 된다). 그 날짜로 옮기면 표시를 지우고 옮긴다.
    @Transactional
    fun execute(mealId: Long, request: MealRequest) {
        // 잠그고 읽는다. 읽은 뒤 삭제 API가 먼저 커밋하면 UPDATE가 0행이 되어 500이 나므로, 삭제가 끝난 뒤에는 null을 받아 404로 바꾼다.
        val meal = mealRepository.findByIdForUpdate(mealId) ?: throw XquareException(ErrorCode.MEAL_NOT_FOUND)
        val originalDate = meal.date
        val moved = request.date != originalDate
        // 커밋할 때 반영하면 unique 제약 위반이 이 메서드 밖에서 나므로, 단계마다 반영해 409로 바꾼다.
        try {
            if (moved) {
                // 표시를 잠그지 않고 읽으면, 읽은 뒤에 등록 API가 그 표시를 급식으로 바꿔도 모르고 지워서 방금 등록한 급식이 에러 없이 사라진다(#24 리뷰).
                // 등록과 같은 방식으로 id만 읽고 잠근 뒤 다시 읽는다(MealRepository.findByIdForUpdate 참고).
                // 잠금을 기다리는 사이 다른 수정이 그 표시를 지우고 급식을 옮겨 왔으면 null이고, 아래에서 날짜가 겹쳐 409가 된다.
                val target = mealRepository.findIdByDate(request.date)?.let(mealRepository::findByIdForUpdate)
                if (target != null) {
                    if (!target.isNoMeal) throw XquareException(ErrorCode.MEAL_ALREADY_EXISTS)
                    // Hibernate는 flush 때 INSERT·UPDATE를 DELETE보다 먼저 보내므로, 표시를 먼저 지워 반영해야 unique 제약에 걸리지 않는다.
                    mealRepository.delete(target)
                    mealRepository.flush()
                }
            }
            meal.update(request.date, request.breakfast, request.lunch, request.dinner)
            mealRepository.flush()
            if (moved) {
                // 원래 날짜를 비워 두면 다음 동기화가 같은 나이스 급식을 그 날짜에 다시 만든다. '급식 없음' 표시를 남겨 막는다.
                mealRepository.saveAndFlush(Meal.noMeal(originalDate))
            }
        } catch (e: DataIntegrityViolationException) {
            if (e.violates(Meal.DATE_UNIQUE_CONSTRAINT)) throw XquareException(ErrorCode.MEAL_ALREADY_EXISTS)
            throw e
        }
    }
}
