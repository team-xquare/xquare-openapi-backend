package app.xquare.xquareopenapi.domain.club.logo

import org.springframework.boot.context.properties.ConfigurationProperties

// storagePath: 로고 파일을 둘 디렉터리. 컨테이너에서는 볼륨을 붙인 경로여야 재배포해도 파일이 남는다(docs/deploy.md).
@ConfigurationProperties(prefix = "club-logo")
data class ClubLogoProperties(
    val storagePath: String,
)
