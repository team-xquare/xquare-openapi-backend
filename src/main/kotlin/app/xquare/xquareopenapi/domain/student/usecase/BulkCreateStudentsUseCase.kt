package app.xquare.xquareopenapi.domain.student.usecase

import app.xquare.xquareopenapi.domain.student.presentation.dto.StudentRequest
import app.xquare.xquareopenapi.global.bulk.createEachItem
import app.xquare.xquareopenapi.global.bulk.requireDistinctItems
import app.xquare.xquareopenapi.global.error.ErrorCode
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class BulkCreateStudentsUseCase(
    private val createStudentUseCase: CreateStudentUseCase,
) {

    // 모두 등록하거나 하나도 등록하지 않는다. 항목마다 단건 등록과 같은 검사를 거치고, 등록한 id를 요청 순서대로 돌려준다.
    @Transactional
    fun execute(requests: List<StudentRequest>): List<Long> {
        requireDistinctItems(requests, ErrorCode.STUDENT_NUMBER_ALREADY_EXISTS) { it.studentNumber }
        return createEachItem(requests, createStudentUseCase::execute)
    }
}
