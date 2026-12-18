package app.xquare.xquareopenapi.domain.studysupervisor.usecase

import app.xquare.xquareopenapi.domain.studysupervisor.presentation.dto.StudySupervisorRequest
import app.xquare.xquareopenapi.global.bulk.createEachItem
import app.xquare.xquareopenapi.global.bulk.requireDistinctItems
import app.xquare.xquareopenapi.global.error.ErrorCode
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class BulkCreateStudySupervisorsUseCase(
    private val createStudySupervisorUseCase: CreateStudySupervisorUseCase,
) {

    // 모두 등록하거나 하나도 등록하지 않는다. 날짜마다 정보 하나라서 요청 안에서 날짜가 겹치면 SUPERVISION_ALREADY_EXISTS다.
    @Transactional
    fun execute(requests: List<StudySupervisorRequest>): List<Long> {
        requireDistinctItems(requests, ErrorCode.SUPERVISION_ALREADY_EXISTS) { it.date }
        return createEachItem(requests, createStudySupervisorUseCase::execute)
    }
}
