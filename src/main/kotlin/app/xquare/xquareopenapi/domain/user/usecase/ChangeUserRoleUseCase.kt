package app.xquare.xquareopenapi.domain.user.usecase

import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.domain.user.UserRepository
import app.xquare.xquareopenapi.domain.user.presentation.dto.AdminUserResponse
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeUserRoleUseCase(
    private val userRepository: UserRepository,
) {

    // 자기 권한은 바꾸지 못하게 해서, 요청한 ADMIN은 항상 ADMIN으로 남는다(마지막 관리자가 스스로 내려가는 일을 막는다).
    // 액세스 토큰의 role은 만료(1시간)까지 그대로라, 이미 강등된 관리자의 토큰도 SecurityConfig를 통과한다.
    // 그래서 요청자와 대상 행을 id 순서로 잠그고 DB의 요청자 권한을 다시 확인한다. 관리자 둘이 서로를 동시에 강등해도
    // 늦은 쪽은 요청자가 이미 ADMIN이 아니게 되어 403이므로 관리자가 0명이 되지 않는다.
    @Transactional
    fun execute(adminId: Long, userId: Long, role: Role): AdminUserResponse {
        if (adminId == userId) throw XquareException(ErrorCode.CANNOT_CHANGE_OWN_ROLE)
        val locked = listOf(adminId, userId).sorted().associateWith { userRepository.findByIdForUpdate(it) }
        if (locked[adminId]?.role != Role.ADMIN) throw XquareException(ErrorCode.FORBIDDEN)
        val target = locked[userId] ?: throw XquareException(ErrorCode.TARGET_USER_NOT_FOUND)
        target.changeRole(role)
        return AdminUserResponse.from(target)
    }
}
