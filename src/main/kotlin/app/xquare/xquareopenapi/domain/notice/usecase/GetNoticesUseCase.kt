package app.xquare.xquareopenapi.domain.notice.usecase

import app.xquare.xquareopenapi.domain.notice.NoticeRepository
import app.xquare.xquareopenapi.domain.notice.presentation.dto.NoticeListResponse
import app.xquare.xquareopenapi.domain.notice.presentation.dto.NoticeSearchRequest
import app.xquare.xquareopenapi.domain.notice.presentation.dto.NoticeSummaryResponse
import app.xquare.xquareopenapi.global.jpa.escapeLike
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetNoticesUseCase(
    private val noticeRepository: NoticeRepository,
) {

    // 최신순은 작성일시 내림차순이다. 작성일시는 초 단위라 겹칠 수 있어서 id 내림차순을 더해 페이지를 넘겨도 순서가 흔들리지 않게 한다.
    // keyword가 있으면 제목 또는 본문에 들어 있는 공지만 같은 순서로 준다. 빈 값이나 공백뿐이면 거르지 않는다.
    @Transactional(readOnly = true)
    fun execute(request: NoticeSearchRequest): NoticeListResponse {
        val pageable = PageRequest.of(request.page, request.size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))
        val keyword = request.keyword.orEmpty().trim()
        val notices = if (keyword.isEmpty()) {
            noticeRepository.findPage(pageable)
        } else {
            noticeRepository.searchPage("%${keyword.escapeLike()}%", pageable)
        }
        return NoticeListResponse.of(notices.map(NoticeSummaryResponse::from))
    }
}
