package app.xquare.xquareopenapi.domain.meal

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface MealRepository : JpaRepository<Meal, Long> {
    // 급식 등록과 날짜 이동이 '급식 없음' 표시를 잠그기 전에 id만 읽는다. 엔티티를 읽지 않아야 잠근 뒤 읽은 값을 쓴다.
    @Query("select m.id from Meal m where m.date = :date")
    fun findIdByDate(date: LocalDate): Long?

    // 급식 등록이 '급식 없음' 표시 행을 고치기 전에, 날짜 이동이 그 행을 지우기 전에 잠근다. 같은 표시에 동시에 오면 늦은 쪽이 먼저 고친 값을 보고 409가 된다.
    // 수정도 자기 행을 이것으로 읽는다. 다른 요청이 그 행을 지우는 중이면 커밋을 기다린 뒤 null을 받아 404가 된다.
    // 날짜가 아니라 id로 잠근다. MySQL에서 없는 날짜를 FOR UPDATE로 읽으면 gap lock이 걸려, 같은 날짜 동시 등록끼리 데드락이 난다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Meal m where m.id = :id")
    fun findByIdForUpdate(id: Long): Meal?

    // '급식 없음' 표시도 함께 나온다. 월간 조회는 그대로 noMeal=true로 내려준다.
    fun findAllByDateBetweenOrderByDateAsc(startDate: LocalDate, finishDate: LocalDate): List<Meal>

    // 나이스 동기화가 쓴다. 관리자 수정과 겹쳐도 관리자 수정이 지워지지 않게 행을 잠그고 읽는다.
    // 먼저 수정한 쪽이 커밋할 때까지 기다린 뒤 최신 editedByAdmin을 보고, 동기화가 먼저 잠그면 관리자 수정이 그 뒤에 덮어쓴다.
    // MySQL(REPEATABLE READ)에서는 행이 없는 날짜에도 gap lock이 걸린다. 그 날짜의 관리자 등록은 동기화 커밋까지 기다렸다가 409가 된다(H2는 빈 날짜를 잠그지 않음).
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findAllByDateIn(dates: Collection<LocalDate>): List<Meal>

    // 급식 삭제가 쓴다. 조회 후 삭제하면 동시 삭제 때 늦은 쪽이 커밋하며 0행 삭제로 500이 난다. 한 번에 지우고 지운 행 수를 돌려준다.
    @Modifying
    @Query("delete from Meal m where m.id = :id")
    fun deleteByIdReturningCount(id: Long): Int
}
