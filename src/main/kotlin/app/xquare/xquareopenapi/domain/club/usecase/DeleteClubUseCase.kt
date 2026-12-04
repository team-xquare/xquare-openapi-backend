package app.xquare.xquareopenapi.domain.club.usecase

import app.xquare.xquareopenapi.domain.club.ClubRepository
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoStorage
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteClubUseCase(
    private val clubRepository: ClubRepository,
    private val clubLogoStorage: ClubLogoStorage,
) {

    // 학생·교직원은 지우지 않는다. 구성원의 소속은 DB가 null로 바꾼다.
    // 로고 파일도 커밋 뒤에 지운다(실패해도 삭제는 성공). 로고 업로드와 겹쳐 새 파일 이름을 놓치지 않게 동아리 행을 먼저 잠그고 읽는다.
    // 동시 삭제는 늦은 쪽이 잠금을 기다린 뒤 행을 찾지 못해 404다.
    @Transactional
    fun execute(clubId: Long) {
        val club = clubRepository.findByIdForUpdate(clubId) ?: throw XquareException(ErrorCode.CLUB_NOT_FOUND)
        val logoFile = club.logoFile
        if (clubRepository.deleteByIdReturningCount(clubId) == 0) {
            throw XquareException(ErrorCode.CLUB_NOT_FOUND)
        }
        if (logoFile != null) clubLogoStorage.deleteAfterCommit(logoFile)
    }
}
