package app.xquare.xquareopenapi.domain.teacher.usecase

import app.xquare.xquareopenapi.domain.teacher.presentation.dto.TeacherRequest
import app.xquare.xquareopenapi.global.bulk.createEachItem
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class BulkCreateTeachersUseCase(
    private val createTeacherUseCase: CreateTeacherUseCase,
) {

    // 모두 등록하거나 하나도 등록하지 않는다. 교직원은 겹치면 안 되는 값이 없어 중복 검사가 없다.
    @Transactional
    fun execute(requests: List<TeacherRequest>): List<Long> =
        createEachItem(requests, createTeacherUseCase::execute)
}
