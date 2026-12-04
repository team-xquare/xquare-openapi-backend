package app.xquare.xquareopenapi.domain.schedule.usecase

import app.xquare.xquareopenapi.domain.schedule.ScheduleRepository
import app.xquare.xquareopenapi.domain.schedule.ScheduleSource
import app.xquare.xquareopenapi.domain.schedule.presentation.dto.ScheduleRequest
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class UpdateScheduleUseCase(
    private val scheduleRepository: ScheduleRepository,
) {

    // 나이스 일정은 다음 동기화가 되돌리므로 수정할 수 없다.
    // 잠그고 읽는다. 읽은 뒤 삭제가 먼저 커밋되면 UPDATE가 0행이 되어 500이 되므로, 삭제가 끝난 뒤에는 404로 바꾼다.
    @Transactional
    fun execute(scheduleId: Long, request: ScheduleRequest) {
        val schedule = scheduleRepository.findByIdForUpdate(scheduleId) ?: throw XquareException(ErrorCode.SCHEDULE_NOT_FOUND)
        if (schedule.source == ScheduleSource.NEIS) throw XquareException(ErrorCode.NEIS_SCHEDULE_NOT_EDITABLE)
        // endDate를 생략하면 하루짜리 일정으로 바뀐다(통째로 바꾸는 수정이라 기존 종료일을 남기지 않는다).
        schedule.update(request.date, request.resolvedEndDate, request.title, request.content)
    }
}
