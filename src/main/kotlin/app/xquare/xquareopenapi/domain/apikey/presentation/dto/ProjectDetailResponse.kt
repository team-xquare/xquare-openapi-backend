package app.xquare.xquareopenapi.domain.apikey.presentation.dto

import app.xquare.xquareopenapi.domain.apikey.ApiProject
import app.xquare.xquareopenapi.domain.apikey.ApiProjectField
import app.xquare.xquareopenapi.domain.apikey.withSeoulOffset
import java.time.OffsetDateTime

// 내 프로젝트 상세. 목록 항목에 만든 시각을 더한다. 사용 목적은 분야마다 fields에 있다.
data class ProjectDetailResponse(
    val projectId: Long,
    val name: String,
    // 서비스 URL. 없으면 null
    val serviceUrl: String?,
    // 한국 시간(+09:00)
    val createdAt: OffsetDateTime,
    val keyIssued: Boolean,
    // 지금 키 원문의 앞 11글자. 목록과 같은 규칙(발급 전·이전 발급 키는 null)
    val keyPrefix: String?,
    val issuedAt: OffsetDateTime?,
    val expiresAt: OffsetDateTime?,
    val fields: List<ProjectFieldResponse>,
) {
    companion object {
        fun of(project: ApiProject, fields: List<ApiProjectField>) = ProjectDetailResponse(
            projectId = project.id!!,
            name = project.name,
            serviceUrl = project.serviceUrl,
            createdAt = project.createdAt.withSeoulOffset(),
            keyIssued = project.keyIssued,
            keyPrefix = project.keyPrefix,
            issuedAt = project.issuedAt?.withSeoulOffset(),
            expiresAt = project.expiresAt?.withSeoulOffset(),
            fields = fields.map(ProjectFieldResponse::from),
        )
    }
}
