package app.xquare.xquareopenapi.domain.auth.repository

import java.time.Duration

interface RefreshTokenRepository {
    fun save(userId: Long, refreshToken: String, ttl: Duration)

    // 저장된 토큰이 expected일 때만 refreshToken으로 바꾸고 true를 돌려준다.
    fun replace(userId: Long, expected: String, refreshToken: String, ttl: Duration): Boolean

    // 비밀번호 재설정·로그아웃 후 기존 세션이 재발급하지 못하게 지운다. 키가 없어도 예외 없이 끝난다.
    fun delete(userId: Long)
}
