package app.xquare.xquareopenapi.domain.club.usecase

import app.xquare.xquareopenapi.domain.club.ClubRepository
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoStorage
import app.xquare.xquareopenapi.domain.club.logo.StoredClubLogo
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service

class ClubLogo(val fileName: String, val stored: StoredClubLogo)

@Service
class GetClubLogoUseCase(
    private val clubRepository: ClubRepository,
    private val clubLogoStorage: ClubLogoStorage,
) {

    // 키·토큰 없이 여는 API라, 동아리가 없을 때도 로고가 없을 때와 같은 CLUB_LOGO_NOT_FOUND로 응답해 동아리 id가 있는지 드러내지 않는다.
    // 파일을 보내는 동안 DB 연결을 잡지 않도록 트랜잭션으로 묶지 않는다.
    // 파일 이름을 읽은 직후 로고가 교체·삭제되면 그 파일이 지워져 이 요청만 실패한다(404, 또는 본문을 열기 직전이면 오류 응답).
    // 다시 요청하면 새 로고를 받는다. 본문을 이미 열었다면 파일이 지워져도 끝까지 보낸다.
    fun execute(clubId: Long): ClubLogo {
        val fileName = clubRepository.findLogoFileById(clubId) ?: throw XquareException(ErrorCode.CLUB_LOGO_NOT_FOUND)
        val stored = clubLogoStorage.find(fileName) ?: throw XquareException(ErrorCode.CLUB_LOGO_NOT_FOUND)
        return ClubLogo(fileName, stored)
    }
}
