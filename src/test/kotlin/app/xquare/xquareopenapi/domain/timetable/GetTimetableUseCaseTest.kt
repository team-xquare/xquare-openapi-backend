package app.xquare.xquareopenapi.domain.timetable

import app.xquare.xquareopenapi.domain.meal.neis.NeisApiException
import app.xquare.xquareopenapi.domain.meal.neis.NeisProperties
import app.xquare.xquareopenapi.domain.timetable.neis.NeisTimetable
import app.xquare.xquareopenapi.domain.timetable.neis.NeisTimetableClient
import app.xquare.xquareopenapi.domain.timetable.presentation.dto.TimetableDayResponse
import app.xquare.xquareopenapi.domain.timetable.presentation.dto.TimetablePeriodResponse
import app.xquare.xquareopenapi.domain.timetable.presentation.dto.TimetableResponse
import app.xquare.xquareopenapi.domain.timetable.presentation.dto.TimetableSearchRequest
import app.xquare.xquareopenapi.domain.timetable.usecase.GetTimetableUseCase
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GetTimetableUseCaseTest {
    private val client = mock(NeisTimetableClient::class.java)
    private val clock = MutableClock(Instant.parse("2026-11-18T03:00:00Z"))
    private val useCase = GetTimetableUseCase(client, NeisProperties("test-key", "G10", "7430310"), clock)

    private val monday = LocalDate.of(2026, 11, 16)
    private val sunday = LocalDate.of(2026, 11, 22)

    @Test
    fun `date가 속한 주(월~일)의 시간표를 날짜별로 묶어 준다`() {
        `when`(client.fetch(1, 2, monday, sunday)).thenReturn(
            listOf(
                NeisTimetable(monday, 1, "국어"),
                NeisTimetable(monday, 2, "수학"),
                NeisTimetable(LocalDate.of(2026, 11, 18), 1, "영어"),
            ),
        )

        // 수요일을 주면 그 주 월요일부터 일요일까지다.
        val response = useCase.execute(TimetableSearchRequest(1, 2, LocalDate.of(2026, 11, 18)))

        assertEquals(
            TimetableResponse(
                grade = 1,
                classNum = 2,
                startDate = monday,
                finishDate = sunday,
                days = listOf(
                    TimetableDayResponse(monday, listOf(TimetablePeriodResponse(1, "국어"), TimetablePeriodResponse(2, "수학"))),
                    TimetableDayResponse(LocalDate.of(2026, 11, 18), listOf(TimetablePeriodResponse(1, "영어"))),
                ),
            ),
            response,
        )
    }

    @Test
    fun `월요일과 일요일을 주면 같은 주다`() {
        `when`(client.fetch(1, 1, monday, sunday)).thenReturn(emptyList())

        listOf(monday, sunday).forEach { assertEquals(monday, useCase.execute(TimetableSearchRequest(1, 1, it)).startDate) }

        // 같은 주라 두 번째는 캐시에서 준다.
        verify(client, times(1)).fetch(1, 1, monday, sunday)
    }

    @Test
    fun `date를 생략하면 서울 시간으로 오늘이 속한 주다`() {
        // UTC로는 일요일(11-22) 15:30이지만 서울은 월요일(11-23) 00:30이다.
        clock.now = Instant.parse("2026-11-22T15:30:00Z")
        val nextMonday = LocalDate.of(2026, 11, 23)
        `when`(client.fetch(1, 1, nextMonday, nextMonday.plusDays(6))).thenReturn(emptyList())

        val response = useCase.execute(TimetableSearchRequest(1, 1, null))

        assertEquals(nextMonday, response.startDate)
        assertEquals(nextMonday.plusDays(6), response.finishDate)
        assertEquals(emptyList(), response.days)
    }

    @Test
    fun `10분 동안은 같은 학급, 같은 주를 다시 부르지 않고 10분이 지나면 다시 가져온다`() {
        `when`(client.fetch(1, 1, monday, sunday)).thenReturn(listOf(NeisTimetable(monday, 1, "국어")))
        val request = TimetableSearchRequest(1, 1, monday)

        useCase.execute(request)
        clock.now = clock.now.plus(Duration.ofMinutes(10)).minusMillis(1)
        assertEquals("국어", useCase.execute(request).days.single().periods.single().subject)
        verify(client, times(1)).fetch(1, 1, monday, sunday)

        clock.now = clock.now.plusMillis(1)
        `when`(client.fetch(1, 1, monday, sunday)).thenReturn(listOf(NeisTimetable(monday, 1, "바뀐 과목")))
        assertEquals("바뀐 과목", useCase.execute(request).days.single().periods.single().subject)
        verify(client, times(2)).fetch(1, 1, monday, sunday)
    }

    @Test
    fun `학년, 반, 주가 다르면 따로 가져온다`() {
        listOf(Triple(1, 1, monday), Triple(2, 1, monday), Triple(1, 2, monday), Triple(1, 1, monday.plusWeeks(1))).forEach { (grade, classNum, start) ->
            `when`(client.fetch(grade, classNum, start, start.plusDays(6))).thenReturn(listOf(NeisTimetable(start, 1, "$grade-$classNum")))
        }

        assertEquals("1-1", subject(useCase.execute(TimetableSearchRequest(1, 1, monday))))
        assertEquals("2-1", subject(useCase.execute(TimetableSearchRequest(2, 1, monday))))
        assertEquals("1-2", subject(useCase.execute(TimetableSearchRequest(1, 2, monday))))
        val nextWeek = useCase.execute(TimetableSearchRequest(1, 1, monday.plusWeeks(1)))
        assertEquals(monday.plusWeeks(1), nextWeek.startDate)
        assertEquals(1 to 1, nextWeek.grade to nextWeek.classNum)
        assertEquals("1-1", subject(nextWeek))
    }

    @Test
    fun `나이스 호출이 실패하면 TIMETABLE_UNAVAILABLE이고 실패는 캐시하지 않는다`() {
        `when`(client.fetch(1, 1, monday, sunday))
            .thenThrow(NeisApiException("ERROR-500", "서버 오류"))
            .thenReturn(listOf(NeisTimetable(monday, 1, "국어")))
        val request = TimetableSearchRequest(1, 1, monday)

        val thrown = assertFailsWith<XquareException> { useCase.execute(request) }
        assertEquals(ErrorCode.TIMETABLE_UNAVAILABLE, thrown.errorCode)

        assertEquals("국어", subject(useCase.execute(request)))
    }

    @Test
    fun `API 키가 없으면 나이스를 부르지 않고 TIMETABLE_UNAVAILABLE`() {
        listOf("", " ").forEach { apiKey ->
            val noKey = GetTimetableUseCase(client, NeisProperties(apiKey, "G10", "7430310"), clock)

            val thrown = assertFailsWith<XquareException> { noKey.execute(TimetableSearchRequest(1, 1, monday)) }
            assertEquals(ErrorCode.TIMETABLE_UNAVAILABLE, thrown.errorCode)
        }
        verifyNoInteractions(client)
    }

    @Test
    fun `오늘 앞뒤 1년의 날짜는 받고 그 밖은 나이스를 부르지 않고 INVALID_INPUT`() {
        // 시계는 2026-11-18(서울)이다. 경계는 2025-11-18과 2027-11-18이다.
        val today = LocalDate.of(2026, 11, 18)
        listOf(today.minusYears(1), today.plusYears(1)).forEach { date ->
            useCase.execute(TimetableSearchRequest(1, 1, date))
        }
        verify(client, times(2)).fetch(eq(1), eq(1), anyDate(), anyDate())

        listOf(
            today.minusYears(1).minusDays(1),
            today.plusYears(1).plusDays(1),
            LocalDate.of(1500, 1, 1),
            LocalDate.of(10000, 1, 1),
            LocalDate.MAX,
            LocalDate.MIN,
        ).forEach { date ->
            val thrown = assertFailsWith<XquareException> { useCase.execute(TimetableSearchRequest(2, 2, date)) }
            assertEquals(ErrorCode.INVALID_INPUT, thrown.errorCode)
        }
        verify(client, never()).fetch(eq(2), eq(2), anyDate(), anyDate())
    }

    @Test
    fun `서울 날짜가 바뀌면 범위도 서울 날짜 기준으로 바뀐다`() {
        // UTC로는 2026-11-17 16:00이지만 서울은 11-18 01:00이다. 서울 기준 오늘의 1년 전은 2025-11-18이다.
        clock.now = Instant.parse("2026-11-17T16:00:00Z")

        useCase.execute(TimetableSearchRequest(1, 1, LocalDate.of(2025, 11, 18)))
        assertFailsWith<XquareException> { useCase.execute(TimetableSearchRequest(1, 1, LocalDate.of(2025, 11, 17))) }
    }

    @Test
    fun `날짜를 바꿔 반복해도 나이스 호출은 허용 범위의 주 수를 넘지 않는다`() {
        val today = LocalDate.of(2026, 11, 18)
        val dates = generateSequence(today.minusYears(1)) { it.plusDays(1) }.takeWhile { !it.isAfter(today.plusYears(1)) }.toList()

        // 범위 안의 모든 날짜를 두 바퀴 돌려도 주 단위 키라 나이스는 주마다 한 번이다.
        repeat(2) { dates.forEach { useCase.execute(TimetableSearchRequest(1, 1, it)) } }

        val weeks = dates.map { it.with(DayOfWeek.MONDAY) }.toSet()
        verify(client, times(weeks.size)).fetch(eq(1), eq(1), anyDate(), anyDate())
    }

    @Test
    fun `캐시가 가득 차면 만료된 것만 지우고 아직 유효한 것은 남긴다`() {
        // 범위가 시간에 따라 밀려 한 번에 담기는 키는 2,862개지만, 지난 범위의 키가 남아 있으면 4,096개를 넘을 수 있다.
        fun weekly(from: LocalDate) =
            generateSequence(from.minusYears(1)) { it.plusWeeks(1) }.takeWhile { !it.isAfter(from.plusYears(1)) }.toList()
        fun fillAll(dates: List<LocalDate>) = dates.forEach { date ->
            for (grade in 1..3) for (classNum in 1..9) useCase.execute(TimetableSearchRequest(grade, classNum, date))
        }

        val first = weekly(LocalDate.of(2026, 11, 18))
        fillAll(first)

        // 1년 뒤로 가면 이전 키는 모두 만료이고, 새 범위의 키를 채우다가 4,096개에 닿는다.
        clock.now = Instant.parse("2027-11-19T03:00:00Z")
        val second = weekly(LocalDate.of(2027, 11, 19))
        fillAll(second)

        // 새 범위에서 먼저 담은 키는 가득 찬 뒤에도 남아 있어 다시 가져오지 않는다.
        clearInvocations(client)
        useCase.execute(TimetableSearchRequest(1, 1, second.first()))
        verifyNoInteractions(client)
    }

    // 날짜 인자 매처. any()는 null을 돌려줘 코틀린의 널 불가 인자에 못 넣으므로 매처만 등록하고 값은 따로 준다.
    private fun anyDate(): LocalDate {
        any<LocalDate>()
        return LocalDate.MIN
    }

    private fun subject(response: TimetableResponse) = response.days.single().periods.single().subject

    private class MutableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Asia/Seoul")
        override fun withZone(zone: ZoneId): Clock = throw UnsupportedOperationException()
        override fun instant(): Instant = now
    }
}
