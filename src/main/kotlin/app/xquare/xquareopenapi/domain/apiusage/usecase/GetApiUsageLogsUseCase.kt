package app.xquare.xquareopenapi.domain.apiusage.usecase

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apiusage.ApiUsageLog
import app.xquare.xquareopenapi.domain.apiusage.ApiUsageLogRepository
import app.xquare.xquareopenapi.domain.apiusage.UsageAccessLevel
import app.xquare.xquareopenapi.domain.apiusage.UsageRouteField
import app.xquare.xquareopenapi.domain.apiusage.UsageStatusGroup
import app.xquare.xquareopenapi.domain.apiusage.presentation.API_USAGE_ROUTE_MAX_LENGTH
import app.xquare.xquareopenapi.domain.apiusage.presentation.ApiUsageLogQuery
import app.xquare.xquareopenapi.domain.apiusage.presentation.ApiUsageLogResponse
import app.xquare.xquareopenapi.domain.user.UserRepository
import app.xquare.xquareopenapi.global.dto.PageResponse
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import app.xquare.xquareopenapi.global.jpa.escapeLike
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Service
import org.springframework.transaction.CannotCreateTransactionException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Service
class GetApiUsageLogsUseCase(
    private val repository: ApiUsageLogRepository,
    private val projectRepository: ApiProjectRepository,
    private val userRepository: UserRepository,
    private val clock: Clock,
    transactionManager: PlatformTransactionManager,
) {
    private val readTransaction = TransactionTemplate(transactionManager).apply {
        isReadOnly = true
        timeout = 3
    }

    fun execute(request: ApiUsageLogQuery): PageResponse<ApiUsageLogResponse> {
        val from: Instant
        val to: Instant
        if (request.from == null && request.to == null) {
            to = clock.instant()
            from = to.minus(Duration.ofDays(1))
        } else {
            from = request.from ?: invalidInput()
            to = request.to ?: invalidInput()
        }
        if (from < MIN_INSTANT || to > MAX_INSTANT || from >= to || Duration.between(from, to) > MAX_INTERVAL) {
            invalidInput()
        }

        val routePattern = request.api?.let {
            if (it.length > API_USAGE_ROUTE_MAX_LENGTH || it.isBlank()) invalidInput()
            "%${it.escapeLike()}%"
        }
        val fieldValue = request.field
        val fieldRoutes = if (fieldValue == null) null else UsageRouteField.routesFor(parseField(fieldValue)).map(String::toByteArray)
        val level = request.level?.let { parseLevel(it) }
        val errorCode = request.errorCode?.let { parseErrorCode(it) }
        val statusGroup = request.statusGroup?.let { parseStatusGroup(it) }
        val start = toStorageBoundary(from)
        val end = toStorageBoundary(to)
        val filters = Specification<ApiUsageLog> { root, _, cb ->
            val time = root.get<LocalDateTime>("occurredAt")
            val conditions = mutableListOf(cb.greaterThanOrEqualTo(time, start), cb.lessThan(time, end))
            request.method?.let { conditions += cb.equal(root.get<String>("method"), it.name) }
            request.status?.let { conditions += cb.equal(root.get<Int>("status"), it) }
            if (statusGroup != null) {
                // 상태 열에는 인덱스가 없다. 기간 인덱스(occurred_at, id)로 고른 행에 거는 조건이라 status 필터와 비용이 같다.
                val status = root.get<Int>("status")
                conditions += cb.greaterThanOrEqualTo(status, statusGroup.min)
                statusGroup.max?.let { conditions += cb.lessThanOrEqualTo(status, it) }
            }
            if (routePattern != null) {
                val route = root.get<String>("route")
                conditions += cb.notEqual(route, "UNMAPPED")
                conditions += cb.like(route, routePattern, '!')
            }
            level?.let { conditions += cb.equal(root.get<String>("accessLevel"), it.name) }
            request.projectId?.let { conditions += cb.equal(root.get<Long>("projectId"), it) }
            // project_id는 ApiKeyAuthenticationFilter가 키로 프로젝트를 찾았을 때만 key_prefix와 함께 남긴다.
            // 인덱스(project_id, occurred_at)가 있는 열이라 키 호출이 드문 기간에도 그 행만 읽는다.
            if (request.keyOnly) conditions += cb.isNotNull(root.get<Long>("projectId"))
            request.userId?.let { conditions += cb.equal(root.get<Long>("userId"), it) }
            errorCode?.let { conditions += cb.equal(root.get<String>("errorCode"), it.name) }
            if (fieldRoutes != null) {
                // DB 정렬 규칙이 대소문자나 악센트를 무시해도 분야는 MVC 템플릿과 정확히 일치해야 한다.
                val route = root.get<String>("route").cast(ByteArray::class.java)
                conditions += route.`in`(fieldRoutes)
            }
            cb.and(*conditions.toTypedArray())
        }
        val page = PageRequest.of(request.page, request.size, Sort.by(Sort.Direction.DESC, "occurredAt", "id"))
        return try {
            requireNotNull(readTransaction.execute { PageResponse.of(withNames(repository.findAll(filters, page))) })
        } catch (_: CannotCreateTransactionException) {
            storageUnavailable()
        } catch (_: TransactionSystemException) {
            storageUnavailable()
        }
    }

    // 페이지의 프로젝트·사용자 이름을 id 목록으로 한 번씩만 읽는다(행마다 조회하지 않음).
    // 이름은 조회 시점의 값이고, 대상이 없거나 지워졌으면 null이다(상세와 같은 규칙).
    private fun withNames(logs: Page<ApiUsageLog>): Page<ApiUsageLogResponse> {
        val projectIds = logs.content.mapNotNull { it.projectId }.toSet()
        val userIds = logs.content.mapNotNull { it.userId }.toSet()
        val projectNames = if (projectIds.isEmpty()) emptyMap() else projectRepository.findAllById(projectIds).associate { it.id to it.name }
        val userNames = if (userIds.isEmpty()) emptyMap() else userRepository.findAllById(userIds).associate { it.id to it.name }
        return logs.map { ApiUsageLogResponse.of(it, projectNames[it.projectId], userNames[it.userId]) }
    }

    private fun parseField(value: String): ApiKeyField = try {
        ApiKeyField.valueOf(value)
    } catch (_: IllegalArgumentException) {
        invalidInput()
    }

    private fun parseLevel(value: String): UsageAccessLevel = try {
        UsageAccessLevel.valueOf(value)
    } catch (_: IllegalArgumentException) {
        invalidInput()
    }

    // 저장되는 오류 코드는 모두 ErrorCode 이름이라 그 밖의 값은 찾을 행이 없는 입력 오류로 본다.
    private fun parseErrorCode(value: String): ErrorCode = try {
        ErrorCode.valueOf(value)
    } catch (_: IllegalArgumentException) {
        invalidInput()
    }

    private fun parseStatusGroup(value: String): UsageStatusGroup = try {
        UsageStatusGroup.valueOf(value)
    } catch (_: IllegalArgumentException) {
        invalidInput()
    }

    // DATETIME(6)에 저장 가능한 시각만 대상으로 하므로 양 끝을 올려도 [from, to)의 포함 관계가 같다.
    private fun toStorageBoundary(instant: Instant): LocalDateTime {
        val truncated = instant.truncatedTo(ChronoUnit.MICROS)
        val boundary = if (truncated == instant) truncated else truncated.plus(1, ChronoUnit.MICROS)
        return LocalDateTime.ofInstant(boundary, ZoneOffset.UTC)
    }

    private fun storageUnavailable(): Nothing {
        // 번역되지 않은 연결 획득·트랜잭션 종료 실패만 매핑한다. 기존 DataAccessException의 409/500은 그대로 둔다.
        log.error("API_USAGE_LOG_READ_UNAVAILABLE")
        throw XquareException(ErrorCode.INTERNAL_SERVER_ERROR)
    }

    private fun invalidInput(): Nothing = throw XquareException(ErrorCode.INVALID_INPUT)

    companion object {
        private val log = LoggerFactory.getLogger(GetApiUsageLogsUseCase::class.java)
        private val MIN_INSTANT = Instant.parse("1970-01-01T00:00:00Z")
        private val MAX_INSTANT = Instant.parse("9999-01-01T00:00:00Z")
        private val MAX_INTERVAL = Duration.ofDays(31)
    }
}
