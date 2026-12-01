package app.xquare.xquareopenapi.global.apiusage

import app.xquare.xquareopenapi.domain.apiusage.ApiUsageLog
import app.xquare.xquareopenapi.domain.apiusage.usecase.RecordApiUsageUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// 큐 하나와 기록 워커 하나를 쓰되, 인증 정보가 없는 호출(키 없는 공개 조회, 잘못된 키, 로그인 실패)은 큐 용량의 일부(anonymousCapacity)까지만 쓴다.
// 누구나 보낼 수 있는 호출이 큐를 채워 키·토큰으로 인증된 호출의 기록을 밀어내지 못하게 하려는 것이다.
// 인증된 호출은 큐가 다 찼을 때만 버려진다. 인증 없는 호출이 쓸 수 있는 몫을 넘으면 그 호출만 버리고, 신호는 따로 센다.
class ApiUsageLogWriter(private val recorder: RecordApiUsageUseCase, queueCapacity: Int) : AutoCloseable {
    private val dropped = AtomicLong()
    private val droppedAnonymous = AtomicLong()

    // 큐에 있거나 워커가 처리 중인 인증 없는 기록 수. 큐 용량이 1이면 인증 없는 기록이 그 한 칸을 쓸 수 있다.
    private val anonymousPending = AtomicInteger()
    private val anonymousCapacity = (queueCapacity / ANONYMOUS_SHARE_DIVISOR).coerceIn(1, maxOf(1, queueCapacity - 1))

    private val executor = ThreadPoolExecutor(
        1, 1, 0, TimeUnit.SECONDS,
        ArrayBlockingQueue(queueCapacity),
        { task -> Thread(task, "api-usage-log-writer").apply { isDaemon = true } },
        // 요청 스레드에서는 DB, 큐 공간, 로그 출력 모두 기다리지 않는다.
        { task, _ ->
            if ((task as Write).anonymous) anonymousPending.decrementAndGet()
            dropped.incrementAndGet()
        },
    )

    fun submit(log: ApiUsageLog) {
        val anonymous = log.projectId == null && log.userId == null
        if (anonymous && anonymousPending.incrementAndGet() > anonymousCapacity) {
            anonymousPending.decrementAndGet()
            droppedAnonymous.incrementAndGet()
            return
        }
        executor.execute(Write(log, anonymous))
    }

    private inner class Write(private val log: ApiUsageLog, val anonymous: Boolean) : Runnable {
        override fun run() {
            try {
                recorder.execute(log)
            } catch (_: RuntimeException) {
                logger.warn("API_USAGE_LOG_WRITE_FAILED")
            } finally {
                if (anonymous) anonymousPending.decrementAndGet()
            }
        }
    }

    // INSERT가 반환하지 않아도 스케줄러가 요청 스레드 밖에서 포화 건수를 보고한다.
    @Scheduled(fixedDelay = 1_000)
    fun reportDrops() {
        val count = dropped.getAndSet(0)
        if (count > 0) logger.warn("API_USAGE_LOG_QUEUE_FULL dropped={}", count)
        val anonymousCount = droppedAnonymous.getAndSet(0)
        if (anonymousCount > 0) logger.warn("API_USAGE_LOG_ANONYMOUS_LIMIT dropped={}", anonymousCount)
    }

    override fun close() {
        val pending = executor.shutdownNow().size
        reportDrops()
        if (pending > 0) logger.warn("API_USAGE_LOG_SHUTDOWN_DROPPED dropped={}", pending)
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ApiUsageLogWriter::class.java)

        // 인증 없는 기록이 쓸 수 있는 몫은 큐 용량의 1/4이다. 나머지는 인증된 호출 몫으로 남는다.
        private const val ANONYMOUS_SHARE_DIVISOR = 4
    }
}
