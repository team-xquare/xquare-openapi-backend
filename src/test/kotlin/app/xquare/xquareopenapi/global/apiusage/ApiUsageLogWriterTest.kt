package app.xquare.xquareopenapi.global.apiusage

import app.xquare.xquareopenapi.domain.apiusage.ApiUsageLog
import app.xquare.xquareopenapi.domain.apiusage.usecase.RecordApiUsageUseCase
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.slf4j.LoggerFactory
import java.time.LocalDateTime
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 기록 워커가 INSERT에서 멈춘 동안 큐가 어떻게 차는지 본다. 워커가 처리 중인 1건은 큐 밖에 있고, 인증 없는 기록의 몫에는 들어간다.
class ApiUsageLogWriterTest {
    private val recorder = mock(RecordApiUsageUseCase::class.java)
    private val written = Collections.synchronizedList(mutableListOf<Long>())
    private val entered = CountDownLatch(1)
    private val release = CountDownLatch(1)
    private var writer: ApiUsageLogWriter? = null

    @AfterEach
    fun tearDown() {
        release.countDown()
        writer?.close()
    }

    @Test
    fun `인증 없는 호출이 큐를 채워도 인증된 호출의 기록은 밀려나지 않는다`() {
        val writer = blockedWriter(queueCapacity = 8)
        // 워커가 첫 기록에서 멈춘다. 인증 없는 몫은 8의 1/4인 2건(처리 중 1건 포함)이다.
        writer.submit(log(1, anonymous = true))
        assertTrue(entered.await(5, TimeUnit.SECONDS))

        (2L..100L).forEach { writer.submit(log(it, anonymous = true)) }
        // 큐에는 인증 없는 기록이 1건 있고 7칸이 남는다. 인증된 호출 7건이 모두 들어간다.
        (101L..107L).forEach { writer.submit(log(it, anonymous = false)) }
        release.countDown()

        awaitWritten(9)
        assertEquals(listOf(1L, 2L) + (101L..107L), written.toList())
    }

    @Test
    fun `큐가 다 차면 인증된 호출도 버려지고 인증 없는 호출의 몫은 그대로 남는다`() {
        val writer = blockedWriter(queueCapacity = 4)
        writer.submit(log(1, anonymous = false))
        assertTrue(entered.await(5, TimeUnit.SECONDS))

        // 큐 4칸을 인증된 호출이 채우면 다음 인증된 호출은 버려진다.
        (2L..8L).forEach { writer.submit(log(it, anonymous = false)) }
        // 인증 없는 호출은 몫(4/4=1건)이 비어 있어도 큐가 차서 들어가지 못한다. 이때 몫을 잡은 채 남으면 안 된다.
        writer.submit(log(9, anonymous = true))
        release.countDown()

        awaitWritten(5)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), written.toList())

        // 신호: 큐가 차서 밀린 인증된 호출 3건(6~8)과 익명 1건(9)이 QUEUE_FULL로 세어지고, 몫 초과 신호는 나지 않는다.
        assertEquals(listOf("API_USAGE_LOG_QUEUE_FULL dropped=4"), reportedSignals(writer))

        // 버려진 인증 없는 호출이 몫을 잡고 있지 않아야 한다: 큐가 비면 다시 기록된다.
        writer.submit(log(10, anonymous = true))
        awaitWritten(6)
        assertEquals(10L, written.last())
    }

    @Test
    fun `인증 없는 호출의 몫은 기록이 끝나면 돌아온다`() {
        val writer = blockedWriter(queueCapacity = 8)
        release.countDown()

        // 느리게 계속 보내는 호출은 몫에 걸리지 않는다. 몫은 동시에 대기하는 건수를 제한할 뿐이다.
        repeat(20) {
            writer.submit(log(it.toLong(), anonymous = true))
            awaitWritten(it + 1)
        }
        assertEquals((0L until 20L).toList(), written.toList())
    }

    @Test
    fun `프로젝트나 사용자 중 하나라도 있으면 인증된 호출이다`() {
        val writer = blockedWriter(queueCapacity = 8)
        writer.submit(log(1, anonymous = true))
        assertTrue(entered.await(5, TimeUnit.SECONDS))

        writer.submit(log(2, anonymous = true))
        writer.submit(log(3, anonymous = true))
        writer.submit(log(4, projectId = 7))
        writer.submit(log(5, userId = 7))
        release.countDown()

        awaitWritten(4)
        assertEquals(listOf(1L, 2L, 4L, 5L), written.toList())
    }

    private fun reportedSignals(writer: ApiUsageLogWriter): List<String> {
        val logger = LoggerFactory.getLogger(ApiUsageLogWriter::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)
        try {
            writer.reportDrops()
            return appender.list.map { it.formattedMessage }
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }

    private fun blockedWriter(queueCapacity: Int): ApiUsageLogWriter {
        doAnswer { invocation ->
            val id = (invocation.arguments[0] as ApiUsageLog).durationMs
            entered.countDown()
            check(release.await(10, TimeUnit.SECONDS)) { "해제되지 않았습니다." }
            written.add(id)
            null
        }.`when`(recorder).execute(anyLog())
        return ApiUsageLogWriter(recorder, queueCapacity).also { writer = it }
    }

    private fun awaitWritten(count: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (written.size < count && System.nanoTime() < deadline) Thread.sleep(10)
        assertEquals(count, written.size, "기록 $count 건을 기다렸습니다: $written")
    }

    // durationMs에 번호를 실어 어느 기록이 저장됐는지 알아본다.
    private fun log(id: Long, anonymous: Boolean = false, projectId: Long? = null, userId: Long? = null) =
        ApiUsageLog(
            LocalDateTime.of(2026, 12, 1, 0, 0), "GET", "/meals", 200, id,
            projectId = projectId ?: if (anonymous || userId != null) null else 1L,
            userId = userId,
        )

    // any()는 null을 돌려줘 코틀린의 널 불가 인자에 못 넣으므로 매처만 등록하고 값은 따로 준다.
    private fun anyLog(): ApiUsageLog {
        any<ApiUsageLog>()
        return log(0)
    }
}
