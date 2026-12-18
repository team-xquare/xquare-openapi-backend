package app.xquare.xquareopenapi.domain.apikey.presentation.dto

import app.xquare.xquareopenapi.domain.apikey.AccessLevel
import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProject
import app.xquare.xquareopenapi.domain.apikey.ApiProjectField
import app.xquare.xquareopenapi.domain.apikey.ApplicationStatus
import app.xquare.xquareopenapi.domain.apikey.ApplicationType
import app.xquare.xquareopenapi.domain.apikey.withSeoulOffset
import app.xquare.xquareopenapi.domain.user.User
import app.xquare.xquareopenapi.global.validation.CodePointLength
import app.xquare.xquareopenapi.global.validation.NotBlankText
import app.xquare.xquareopenapi.global.validation.SafeText
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size
import java.time.OffsetDateTime

data class ApiApplicationSearchRequest(
    // 없으면 모든 상태
    @field:Parameter(description = "신청 상태 필터 (생략 시 전체)")
    val status: ApplicationStatus? = null,

    @field:Parameter(description = "분야 필터 (생략 시 전체)")
    val field: ApiKeyField? = null,

    @field:Parameter(description = "단계 필터 (생략 시 전체). 분야 필터와 함께 주면 둘 다 맞는 신청만")
    val level: AccessLevel? = null,

    @field:Parameter(description = "구분 필터: FIRST(첫 신청) / ADDITIONAL(분야 추가). 생략 시 전체")
    val type: ApplicationType? = null,

    // 프로젝트 이름이나 신청자 이름의 부분 일치. %, _, !는 글자 그대로 찾는다.
    // 검색창이 비었을 때 그대로 붙여 보내는 `keyword=`(빈 값)와 공백뿐인 값은 거르지 않는 것으로 본다.
    @field:Parameter(description = "프로젝트 이름 또는 신청자 이름 부분 일치 검색 (최대 30자). 빈 값이나 공백만이면 거르지 않음", example = "급식")
    @field:Size(max = 30)
    val keyword: String? = null,

    // page × size(최대 100)가 int를 넘으면 Spring Data가 offset을 만들지 못하고 500을 낸다.
    @field:Parameter(description = "페이지 번호 (0 이상)", example = "0")
    @field:Min(0)
    @field:Max(Int.MAX_VALUE / 100L)
    val page: Int = 0,

    @field:Parameter(description = "페이지 크기 (1~100)", example = "20")
    @field:Min(1)
    @field:Max(100)
    val size: Int = 20,
)

data class ApiApplicationRejectRequest(
    // 사용자에게 그대로 보여 주는 반려 사유
    @field:NotBlankText
    @field:CodePointLength(max = 200)
    @field:SafeText(allowLineBreaks = true)
    @field:Schema(requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 200)
    val reason: String,
)

// 관리자 신청 목록의 항목. 시각은 한국 시간(+09:00)
data class ApiApplicationSummaryResponse(
    val applicationId: Long,
    val projectId: Long,
    val projectName: String,
    val userId: Long,
    // 신청자 이름. 사용자 행이 지워졌으면 null
    val applicantName: String?,
    val field: ApiKeyField,
    val level: AccessLevel,
    val status: ApplicationStatus,
    val applicationType: ApplicationType,
    // 이 분야를 쓰려는 목적(상세의 purpose와 같은 값)
    val purpose: String,
    // 반려 사유. 반려(REJECTED)가 아니면 null
    val rejectReason: String?,
    val appliedAt: OffsetDateTime,
    val decidedAt: OffsetDateTime?,
) {
    companion object {
        fun of(field: ApiProjectField, project: ApiProject, applicant: User?) = ApiApplicationSummaryResponse(
            applicationId = field.id!!,
            projectId = project.id!!,
            projectName = project.name,
            userId = project.userId,
            applicantName = applicant?.name,
            field = field.field,
            level = field.field.level,
            status = field.status,
            applicationType = field.applicationType,
            purpose = field.purpose,
            // 재신청은 사유를 지우지만, 다른 상태에 사유가 남은 행이 있어도 반려일 때만 보여 준다.
            rejectReason = if (field.status == ApplicationStatus.REJECTED) field.rejectReason else null,
            appliedAt = field.appliedAt.withSeoulOffset(),
            decidedAt = field.decidedAt?.withSeoulOffset(),
        )
    }
}

// 관리자 신청 상세. 신청 내용(구분·사용 목적)과 처리 기록, 프로젝트(분야 전체), 신청자를 함께 보여 준다. 시각은 한국 시간(+09:00)
data class ApiApplicationDetailResponse(
    val applicationId: Long,
    val field: ApiKeyField,
    val level: AccessLevel,
    val status: ApplicationStatus,
    val applicationType: ApplicationType,
    // 이 분야를 쓰려는 목적
    val purpose: String,
    val rejectReason: String?,
    val appliedAt: OffsetDateTime,
    val decidedAt: OffsetDateTime?,
    // 처리한 관리자의 userId. 대기 중이거나 자동 승인이면 null
    val decidedBy: Long?,
    val project: Project,
    val userId: Long,
    // api_projects.user_id에 외래 키가 없어서 사용자 행이 지워졌으면 null이다.
    val applicant: Applicant?,
) {
    data class Project(
        val projectId: Long,
        val name: String,
        val serviceUrl: String?,
        val keyIssued: Boolean,
        val createdAt: OffsetDateTime,
        // 이 프로젝트의 분야 전체(처음 신청한 순서)
        val fields: List<ProjectFieldResponse>,
    )

    data class Applicant(
        val username: String,
        val name: String,
        val email: String,
        val studentNumber: Int,
    )

    companion object {
        fun of(field: ApiProjectField, project: ApiProject, projectFields: List<ApiProjectField>, user: User?) =
            ApiApplicationDetailResponse(
                applicationId = field.id!!,
                field = field.field,
                level = field.field.level,
                status = field.status,
                applicationType = field.applicationType,
                purpose = field.purpose,
                rejectReason = field.rejectReason,
                appliedAt = field.appliedAt.withSeoulOffset(),
                decidedAt = field.decidedAt?.withSeoulOffset(),
                decidedBy = field.decidedBy,
                project = Project(
                    projectId = project.id!!,
                    name = project.name,
                    serviceUrl = project.serviceUrl,
                    keyIssued = project.keyIssued,
                    createdAt = project.createdAt.withSeoulOffset(),
                    fields = projectFields.map(ProjectFieldResponse::from),
                ),
                userId = project.userId,
                applicant = user?.let { Applicant(it.username, it.name, it.email, it.studentNumber) },
            )
    }
}
