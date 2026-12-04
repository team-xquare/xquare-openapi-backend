package app.xquare.xquareopenapi.domain

import app.xquare.xquareopenapi.domain.meal.Meal
import app.xquare.xquareopenapi.domain.meal.MealRepository
import app.xquare.xquareopenapi.domain.meal.presentation.dto.MealRequest
import app.xquare.xquareopenapi.domain.meal.usecase.UpdateMealUseCase
import app.xquare.xquareopenapi.domain.schedule.Schedule
import app.xquare.xquareopenapi.domain.schedule.ScheduleRepository
import app.xquare.xquareopenapi.domain.schedule.ScheduleSource
import app.xquare.xquareopenapi.domain.schedule.presentation.dto.ScheduleRequest
import app.xquare.xquareopenapi.domain.schedule.usecase.UpdateScheduleUseCase
import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.student.StudentRepository
import app.xquare.xquareopenapi.domain.student.presentation.dto.StudentRequest
import app.xquare.xquareopenapi.domain.student.usecase.UpdateStudentUseCase
import app.xquare.xquareopenapi.domain.studysupervisor.presentation.dto.StudySupervisorAssignmentRequest
import app.xquare.xquareopenapi.domain.studysupervisor.presentation.dto.StudySupervisorRequest
import app.xquare.xquareopenapi.domain.studysupervisor.usecase.CreateStudySupervisorUseCase
import app.xquare.xquareopenapi.domain.teacher.Teacher
import app.xquare.xquareopenapi.domain.teacher.TeacherPosition
import app.xquare.xquareopenapi.domain.teacher.TeacherRepository
import app.xquare.xquareopenapi.domain.teacher.TeacherSubject
import app.xquare.xquareopenapi.domain.teacher.presentation.dto.TeacherRequest
import app.xquare.xquareopenapi.domain.teacher.usecase.UpdateTeacherUseCase
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse

// 읽은 뒤 다른 관리자의 삭제가 먼저 커밋되면 UPDATE가 0행이 되거나 배정 INSERT가 외래 키에 걸려 500이 났다.
// 삭제 트랜잭션이 행을 잡고 있는 동안 수정·등록을 시작하고, 삭제가 커밋된 뒤 404로 끝나는지 확인한다(타이밍에 기대지 않는다).
@SpringBootTest
class UpdateAfterConcurrentDeleteTest @Autowired constructor(
    private val transactionManager: PlatformTransactionManager,
    private val studentRepository: StudentRepository,
    private val teacherRepository: TeacherRepository,
    private val scheduleRepository: ScheduleRepository,
    private val mealRepository: MealRepository,
    private val updateStudentUseCase: UpdateStudentUseCase,
    private val updateTeacherUseCase: UpdateTeacherUseCase,
    private val updateScheduleUseCase: UpdateScheduleUseCase,
    private val updateMealUseCase: UpdateMealUseCase,
    private val createStudySupervisorUseCase: CreateStudySupervisorUseCase,
) {

    @Test
    fun `학생 삭제가 커밋되기 전에 시작한 수정은 삭제가 끝나면 STUDENT_NOT_FOUND`() {
        val id = studentRepository.save(Student(2345, "홍길동", LocalDate.of(2000, 1, 1), "s@dsm.hs.kr")).id!!

        val result = updateWhileDeleting(
            delete = { studentRepository.deleteByIdReturningCount(id) },
            update = { updateStudentUseCase.execute(id, StudentRequest(2345, "홍길순", LocalDate.of(2000, 1, 1), "s@dsm.hs.kr")) },
        )

        assertEquals(ErrorCode.STUDENT_NOT_FOUND, result)
        assertFalse(studentRepository.existsById(id))
    }

    @Test
    fun `교직원 삭제가 커밋되기 전에 시작한 수정은 삭제가 끝나면 TEACHER_NOT_FOUND`() {
        val id = teacherRepository.save(Teacher("홍길동", 1, 2, TeacherSubject.MATH, "3층 교무실", true, TeacherPosition.ACADEMIC_AFFAIRS)).id!!

        val result = updateWhileDeleting(
            delete = { teacherRepository.deleteByIdReturningCount(id) },
            update = {
                updateTeacherUseCase.execute(id, TeacherRequest("김철수", null, null, TeacherSubject.MATH, "3층 교무실", false, TeacherPosition.ACADEMIC_AFFAIRS))
            },
        )

        assertEquals(ErrorCode.TEACHER_NOT_FOUND, result)
        assertFalse(teacherRepository.existsById(id))
    }

    @Test
    fun `일정 삭제가 커밋되기 전에 시작한 수정은 삭제가 끝나면 SCHEDULE_NOT_FOUND`() {
        val id = scheduleRepository.save(Schedule(LocalDate.of(2026, 9, 5), "체육대회", null, ScheduleSource.SCHOOL)).id!!

        val result = updateWhileDeleting(
            delete = { scheduleRepository.deleteByIdAndSourceReturningCount(id, ScheduleSource.SCHOOL) },
            update = { updateScheduleUseCase.execute(id, ScheduleRequest(LocalDate.of(2026, 9, 6), "체육대회 연기", null)) },
        )

        assertEquals(ErrorCode.SCHEDULE_NOT_FOUND, result)
        assertFalse(scheduleRepository.existsById(id))
    }

    @Test
    fun `급식 삭제가 커밋되기 전에 시작한 수정은 삭제가 끝나면 MEAL_NOT_FOUND`() {
        val id = mealRepository.save(Meal(LocalDate.of(2026, 9, 1), emptyList(), listOf("백미밥"), emptyList(), editedByAdmin = false)).id!!

        val result = updateWhileDeleting(
            delete = { mealRepository.deleteByIdReturningCount(id) },
            update = { updateMealUseCase.execute(id, MealRequest(LocalDate.of(2026, 9, 1), emptyList(), listOf("잡곡밥"), emptyList())) },
        )

        assertEquals(ErrorCode.MEAL_NOT_FOUND, result)
        assertFalse(mealRepository.existsById(id))
    }

    @Test
    fun `배정할 교직원 삭제가 커밋되기 전에 시작한 자습 감독 등록은 삭제가 끝나면 TEACHER_NOT_FOUND`() {
        val id = teacherRepository.save(Teacher("홍길동", null, null, TeacherSubject.MATH, "3층 교무실", false, TeacherPosition.ACADEMIC_AFFAIRS)).id!!

        val result = updateWhileDeleting(
            delete = { teacherRepository.deleteByIdReturningCount(id) },
            update = {
                createStudySupervisorUseCase.execute(
                    StudySupervisorRequest(LocalDate.of(2026, 9, 14), listOf(StudySupervisorAssignmentRequest(2, id))),
                )
            },
        )

        assertEquals(ErrorCode.TEACHER_NOT_FOUND, result)
    }

    // delete를 실행한 트랜잭션을 커밋하지 않은 채 update를 시작하고, update가 막힌 것을 확인한 뒤 커밋한다. update가 던진 오류 코드(없으면 null)를 돌려준다.
    private fun updateWhileDeleting(delete: () -> Any?, update: () -> Unit): ErrorCode? {
        val deleted = CountDownLatch(1)
        val commit = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val deleting = executor.submit {
                TransactionTemplate(transactionManager).executeWithoutResult {
                    delete()
                    deleted.countDown()
                    check(commit.await(10, TimeUnit.SECONDS)) { "commit signal timed out" }
                }
            }
            check(deleted.await(10, TimeUnit.SECONDS)) { "delete did not run" }

            val updating = executor.submit<ErrorCode?> {
                try {
                    update()
                    null
                } catch (e: XquareException) {
                    e.errorCode
                }
            }
            Thread.sleep(BLOCKED_WAIT_MILLIS)
            assertFalse(updating.isDone, "update must wait for the uncommitted delete")

            commit.countDown()
            deleting.get(10, TimeUnit.SECONDS)
            return updating.get(10, TimeUnit.SECONDS)
        } finally {
            commit.countDown()
            executor.shutdownNow()
        }
    }

    companion object {
        private const val BLOCKED_WAIT_MILLIS = 500L
    }
}
