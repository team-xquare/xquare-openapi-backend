package app.xquare.xquareopenapi.domain.user.usecase

import app.xquare.xquareopenapi.domain.user.UserRepository
import app.xquare.xquareopenapi.domain.user.presentation.dto.AdminUserResponse
import app.xquare.xquareopenapi.domain.user.presentation.dto.AdminUserSearchRequest
import app.xquare.xquareopenapi.global.dto.PageResponse
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetUsersUseCase(
    private val userRepository: UserRepository,
) {

    // 가입 순서(id 오름차순)로 보여 준다.
    @Transactional(readOnly = true)
    fun execute(request: AdminUserSearchRequest): PageResponse<AdminUserResponse> {
        val pageable = PageRequest.of(request.page, request.size, Sort.by("id"))
        return PageResponse.of(userRepository.findAll(pageable).map(AdminUserResponse::from))
    }
}
