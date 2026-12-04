package app.xquare.xquareopenapi.domain.schedule.presentation.dto

import app.xquare.xquareopenapi.domain.schedule.Schedule
import app.xquare.xquareopenapi.domain.schedule.ScheduleSource
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(requiredProperties = ["id", "date", "endDate", "title", "source"])
data class ScheduleResponse(
    val id: Long,
    val date: LocalDate,
    // 항상 내려준다. 하루짜리 일정과 나이스 일정은 date와 같다(OPN-171).
    @field:Schema(description = "일정 종료일. 하루짜리 일정과 나이스 일정은 date와 같다", example = "2026-09-07")
    val endDate: LocalDate,
    val title: String,
    @field:Schema(types = ["string", "null"])
    val content: String?,
    val source: ScheduleSource,
) {
    companion object {
        fun from(schedule: Schedule) = ScheduleResponse(
            id = schedule.id!!,
            date = schedule.date,
            endDate = schedule.endDate,
            title = schedule.title,
            content = schedule.content,
            source = schedule.source,
        )
    }
}
