package app.xquare.xquareopenapi.domain.schedule.presentation.dto

import app.xquare.xquareopenapi.domain.schedule.Schedule
import app.xquare.xquareopenapi.global.validation.DbDateRange
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// 등록과 수정이 같이 쓴다. 수정도 모든 필드를 받아 통째로 바꾸므로 content를 생략하거나 null로 보내면 지운다.
// endDate도 같다. 생략하거나 null이면 date와 같은 날(하루짜리 일정)로 저장한다.
@Schema(requiredProperties = ["date", "title"])
data class ScheduleRequest(
    @field:DbDateRange
    @field:Schema(description = "일정 시작일(1000-01-01~9999-12-31)", example = "2026-09-05")
    val date: LocalDate,

    @field:NotBlank
    @field:Size(max = MAX_TITLE_LENGTH)
    @field:Schema(description = "일정 제목(1~50자)", example = "체육대회")
    val title: String,

    @field:Size(max = MAX_CONTENT_LENGTH)
    @field:Schema(description = "일정 설명(생략·null 가능, 최대 1000자)", example = "우천 시 9월 12일로 순연")
    val content: String? = null,

    @field:DbDateRange
    @field:Schema(
        types = ["string", "null"],
        format = "date",
        description = "일정 종료일(생략·null이면 date와 같은 날). date 이후여야 하고, 기간은 date를 포함해 31일까지",
        example = "2026-09-07",
    )
    val endDate: LocalDate? = null,
) {
    // 저장할 종료일이다. 생략하면 하루짜리 일정이다.
    @get:Schema(hidden = true)
    val resolvedEndDate: LocalDate
        get() = endDate ?: date

    // 종료일이 시작일보다 이르면 400 INVALID_INPUT이다(조회 기간용 INVALID_DATE_RANGE는 쓰지 않는다).
    @get:Schema(hidden = true)
    @get:AssertTrue(message = "endDate는 date와 같거나 그 뒤여야 합니다.")
    val isEndDateNotBeforeDate: Boolean
        get() = !resolvedEndDate.isBefore(date)

    // 기간이 date를 포함해 31일을 넘으면 400 INVALID_INPUT이다. 종료일이 시작일보다 이르면 위 검사만 실패한다.
    @get:Schema(hidden = true)
    @get:AssertTrue(message = "일정 기간은 date를 포함해 ${Schedule.MAX_SPAN_DAYS}일까지입니다.")
    val isWithinMaxSpan: Boolean
        get() = ChronoUnit.DAYS.between(date, resolvedEndDate) < Schedule.MAX_SPAN_DAYS

    companion object {
        private const val MAX_TITLE_LENGTH = 50
        private const val MAX_CONTENT_LENGTH = 1000
    }
}
