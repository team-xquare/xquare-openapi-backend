package app.xquare.xquareopenapi.domain.teacher.usecase

import app.xquare.xquareopenapi.domain.teacher.TeacherRepository
import app.xquare.xquareopenapi.domain.teacher.presentation.dto.TeacherRequest
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UpdateTeacherUseCase(
    private val teacherRepository: TeacherRepository,
) {

    @Transactional
    fun execute(teacherId: Long, request: TeacherRequest) {
        // 잠그고 읽는다. 읽은 뒤 삭제가 먼저 커밋되면 UPDATE가 0행이 되어 500이 되므로, 삭제가 끝난 뒤에는 404로 바꾼다.
        val teacher = teacherRepository.findByIdForUpdate(teacherId) ?: throw XquareException(ErrorCode.TEACHER_NOT_FOUND)
        teacher.update(
            name = request.name,
            grade = request.grade,
            classNum = request.classNum,
            subject = request.subject,
            office = request.office,
            isManager = request.isManager,
            position = request.position,
        )
    }
}
