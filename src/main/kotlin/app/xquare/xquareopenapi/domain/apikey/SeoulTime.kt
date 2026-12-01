package app.xquare.xquareopenapi.domain.apikey

import java.time.Clock
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val SEOUL = ZoneId.of("Asia/Seoul")

// 저장한 한국 시간을 응답에 내보낼 때 +09:00 오프셋을 붙인다. 문서의 RFC 3339 date-time 형식에 맞추려는 것이다.
// 저장 칼럼은 오프셋 없는 한국 시간(LocalDateTime) 그대로 둔다.
fun LocalDateTime.withSeoulOffset(): OffsetDateTime = atZone(SEOUL).toOffsetDateTime()

// 저장하고 응답에 내보낼 "지금". 칼럼이 datetime(6)이라 나노초를 마이크로초로 잘라 둔다.
// 자르지 않으면 DB가 반올림해 저장해서, 쓰기 응답의 시각이 뒤에 조회한 값과 달라진다(.689914533 → .689915).
fun Clock.nowForStorage(): LocalDateTime = LocalDateTime.now(this).truncatedTo(ChronoUnit.MICROS)
