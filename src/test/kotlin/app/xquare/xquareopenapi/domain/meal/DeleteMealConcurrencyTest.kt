package app.xquare.xquareopenapi.domain.meal

import app.xquare.xquareopenapi.domain.meal.usecase.DeleteMealUseCase
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.junit.jupiter.api.RepeatedTest
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.time.LocalDate
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFalse

// 조회 후 삭제하면 두 요청이 모두 조회를 통과했을 때 늦은 쪽이 커밋하며 0행 삭제로 500이 난다. 한 번에 지우고 행 수로 판단하는지 본다.
@SpringBootTest
class DeleteMealConcurrencyTest @Autowired constructor(
    private val deleteMealUseCase: DeleteMealUseCase,
    private val mealRepository: MealRepository,
) {

    @RepeatedTest(3)
    fun `같은 급식을 동시에 지우면 하나만 성공하고 나머지는 MEAL_NOT_FOUND`() {
        val id = mealRepository.save(Meal(LocalDate.of(2026, 9, 1), emptyList(), listOf("백미밥"), emptyList(), editedByAdmin = true)).id!!
        val barrier = CyclicBarrier(THREADS)
        val executor = Executors.newFixedThreadPool(THREADS)

        val results = (1..THREADS).map {
            executor.submit<ErrorCode?> {
                barrier.await()
                try {
                    deleteMealUseCase.execute(id)
                    null
                } catch (e: XquareException) {
                    e.errorCode
                }
            }
        }.map { it.get() }
        executor.shutdown()

        assertEquals(1, results.count { it == null })
        assertEquals(THREADS - 1, results.count { it == ErrorCode.MEAL_NOT_FOUND })
        assertFalse(mealRepository.existsById(id))
    }

    companion object {
        private const val THREADS = 4
    }
}
