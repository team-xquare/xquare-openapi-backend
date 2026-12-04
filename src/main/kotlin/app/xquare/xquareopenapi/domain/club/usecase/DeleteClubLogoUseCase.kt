package app.xquare.xquareopenapi.domain.club.usecase

import app.xquare.xquareopenapi.domain.club.ClubRepository
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoStorage
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteClubLogoUseCase(
    private val clubRepository: ClubRepository,
    private val clubLogoStorage: ClubLogoStorage,
) {

    // 업로드처럼 동아리 행을 잠그고 바꾼 뒤, 파일은 커밋 뒤에 지운다.
    @Transactional
    fun execute(clubId: Long) {
        val club = clubRepository.findByIdForUpdate(clubId) ?: throw XquareException(ErrorCode.CLUB_NOT_FOUND)
        val logoFile = club.logoFile ?: throw XquareException(ErrorCode.CLUB_LOGO_NOT_FOUND)
        club.changeLogoFile(null)
        clubLogoStorage.deleteAfterCommit(logoFile)
    }
}
