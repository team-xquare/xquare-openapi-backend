package app.xquare.xquareopenapi.domain.auth.usecase

import app.xquare.xquareopenapi.domain.auth.repository.RefreshTokenRepository
import app.xquare.xquareopenapi.global.dto.MessageResponse
import org.springframework.stereotype.Service

// 사용자의 리프레시 토큰을 지워 재발급을 막는다. 이미 없어도 그대로 성공한다(멱등).
// 액세스 토큰은 상태를 저장하지 않으므로 만료(최대 1시간)까지 유효하다. 블랙리스트는 두지 않았다.
@Service
class LogoutUseCase(
    private val refreshTokenRepository: RefreshTokenRepository,
) {

    fun execute(userId: Long): MessageResponse {
        refreshTokenRepository.delete(userId)
        return MessageResponse("로그아웃되었습니다.")
    }
}
