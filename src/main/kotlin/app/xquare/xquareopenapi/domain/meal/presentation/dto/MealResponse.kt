package app.xquare.xquareopenapi.domain.meal.presentation.dto

import app.xquare.xquareopenapi.domain.meal.Meal
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(requiredProperties = ["id", "date", "breakfast", "lunch", "dinner", "noMeal"])
data class MealResponse(
    val id: Long,
    val date: LocalDate,
    val breakfast: List<String>,
    val lunch: List<String>,
    val dinner: List<String>,
    // 관리자가 세 끼를 모두 비워 저장한 '급식 없음' 표시(Meal.isNoMeal)면 true다. 이때 세 끼는 모두 빈 배열이다.
    @field:Schema(description = "관리자가 '급식 없음'으로 표시한 날이면 true(세 끼 모두 빈 배열). 끼니가 하나라도 있으면 false", example = "false")
    val noMeal: Boolean,
) {
    companion object {
        fun from(meal: Meal) = MealResponse(
            id = meal.id!!,
            date = meal.date,
            breakfast = meal.breakfast,
            lunch = meal.lunch,
            dinner = meal.dinner,
            noMeal = meal.isNoMeal,
        )
    }
}
