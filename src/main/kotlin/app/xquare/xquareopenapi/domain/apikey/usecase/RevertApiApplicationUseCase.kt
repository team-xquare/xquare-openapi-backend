package app.xquare.xquareopenapi.domain.apikey.usecase

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apikey.ApplicationStatus
import app.xquare.xquareopenapi.domain.apikey.presentation.dto.ApiApplicationDetailResponse
import app.xquare.xquareopenapi.domain.apikey.withSeoulOffset
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

// 관리자가 처리한(승인·반려) 신청을 대기(PENDING)로 되돌린다. 그 뒤 기존 승인·반려 API로 다시 처리한다.
// 승인을 되돌리면 키 필터가 요청마다 승인된 분야를 다시 읽으므로 다음 요청부터 그 분야는 403 API_KEY_FIELD_FORBIDDEN이다. 키는 그대로다.
// 대기 중이면 409 APPLICATION_NOT_DECIDED, 자동 승인(decidedBy 없음)이면 409 APPLICATION_NOT_REVERTIBLE.
// DB에서는 이전 처리 기록(처리자·시각·반려 사유)이 지워지므로, 지우기 전 처리자·시각과 되돌린 관리자를 앱 로그 한 줄(INFO)로 남긴다.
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
    fun execute(adminId: Long, applicationId: Long): ApiApplicationDetailResponse {
        val projectId = fieldRepository.findByIdOrNull(applicationId)?.projectId
            ?: throw XquareException(ErrorCode.APPLICATION_NOT_FOUND)
        val (response, previous) = transaction.execute {
            val project = projectRepository.findByIdForUpdate(projectId)
                ?: throw XquareException(ErrorCode.APPLICATION_NOT_FOUND)
            val field = fieldRepository.findByIdOrNull(applicationId)
                ?: throw XquareException(ErrorCode.APPLICATION_NOT_FOUND)
            if (field.status == ApplicationStatus.PENDING) throw XquareException(ErrorCode.APPLICATION_NOT_DECIDED)
            val decidedBy = field.decidedBy ?: throw XquareException(ErrorCode.APPLICATION_NOT_REVERTIBLE)
            // 잠금 안에서 지우기 전 값을 잡아 둔다(다른 관리자의 처리와 섞이지 않는 값).
            val previous = PreviousDecision(field.field, field.status, decidedBy, field.decidedAt)
            field.revertToPending()
            detailReader.read(field, project) to previous
        }!!
        // 커밋된 뒤에만 남긴다. 롤백된 되돌리기는 DB에 처리 기록이 그대로라 잃는 것이 없고,
        // 커밋 전에 남기면 일어나지 않은 되돌리기가 기록에 남는다. 값은 모두 id·enum·시각이라 자유 문자열(사유·목적)은 넣지 않는다.
        log.info(
            "$REVERTED_EVENT applicationId={} projectId={} field={} previousStatus={} previousDecidedBy={} previousDecidedAt={} revertedBy={}",
            applicationId,
            projectId,
            previous.field,
            previous.status,
            previous.decidedBy,
            previous.decidedAt?.withSeoulOffset(),
            adminId,
        )
        return response
    }

    private data class PreviousDecision(
        val field: ApiKeyField,
        val status: ApplicationStatus,
        val decidedBy: Long,
        val decidedAt: LocalDateTime?,
    )

    companion object {
        // 운영 로그에서 찾을 때 쓰는 이벤트 이름. 바꾸면 docs/api-spec-notes.md도 고친다.
        const val REVERTED_EVENT = "API_APPLICATION_REVERTED"
        private val log = LoggerFactory.getLogger(RevertApiApplicationUseCase::class.java)
    }
}
