package app.xquare.xquareopenapi.global.mail

import org.springframework.boot.context.properties.ConfigurationProperties

// 접속 정보(host, username, password, 시간 제한)는 Spring Boot의 spring.mail.*을 쓰고, 여기에는 발신인만 둔다.
@ConfigurationProperties(prefix = "mail")
data class OtpMailProperties(
    val from: String,
)
