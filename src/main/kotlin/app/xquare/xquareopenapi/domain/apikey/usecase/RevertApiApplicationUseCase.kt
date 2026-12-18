package app.xquare.xquareopenapi.domain.apikey.usecase

import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apikey.ApplicationStatus
import app.xquare.xquareopenapi.domain.apikey.presentation.dto.ApiApplicationDetailResponse
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

// 관리자가 처리한(승인·반려) 신청을 대기(PENDING)로 되돌린다. 그 뒤 기존 승인·반려 API로 다시 처리한다.
// 승인을 되돌리면 키 필터가 요청마다 승인된 분야를 다시 읽으므로 다음 요청부터 그 분야는 403 API_KEY_FIELD_FORBIDDEN이다. 키는 그대로다.
// 대기 중이면 409 APPLICATION_NOT_DECIDED, 자동 승인(decidedBy 없음)이면 409 APPLICATION_NOT_REVERTIBLE.
@Service
class RevertApiApplicationUseCase(
    private val projectRepository: ApiProjectRepository,
    private val fieldRepository: ApiProjectFieldRepository,
    private val detailReader: ApiApplicationDetailReader,
    transactionManager: PlatformTransactionManager,
) {
    private val transaction = TransactionTemplate(transactionManager)

    // 잠금 순서는 DecideApiApplicationUseCase.decide와 같다: 프로젝트 id는 트랜잭션 밖에서 읽고, 트랜잭션 안에서 프로젝트 행을 먼저 잠근 뒤 신청을 다시 읽는다.
    // 트랜잭션 안에서 잠금 전에 일반 조회를 하면 MySQL REPEATABLE READ 스냅샷 때문에 잠금을 기다리는 사이 다른 관리자의 처리를 못 본다.
    fun execute(applicationId: Long): ApiApplicationDetailResponse {
        val projectId = fieldRepository.findByIdOrNull(applicationId)?.projectId
            ?: throw XquareException(ErrorCode.APPLICATION_NOT_FOUND)
        return transaction.execute {
            val project = projectRepository.findByIdForUpdate(projectId)
                ?: throw XquareException(ErrorCode.APPLICATION_NOT_FOUND)
            val field = fieldRepository.findByIdOrNull(applicationId)
                ?: throw XquareException(ErrorCode.APPLICATION_NOT_FOUND)
            if (field.status == ApplicationStatus.PENDING) throw XquareException(ErrorCode.APPLICATION_NOT_DECIDED)
            if (field.decidedBy == null) throw XquareException(ErrorCode.APPLICATION_NOT_REVERTIBLE)
            field.revertToPending()
            detailReader.read(field, project)
        }!!
    }
}
