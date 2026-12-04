package app.xquare.xquareopenapi.domain.club.usecase

import app.xquare.xquareopenapi.domain.club.ClubRepository
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoFormat
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoStorage
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.multipart.MultipartFile

@Service
class UploadClubLogoUseCase(
    private val clubRepository: ClubRepository,
    private val clubLogoStorage: ClubLogoStorage,
) {

    // 로고를 저장하거나 교체하고, 응답에 내려줄 로고 주소를 돌려준다.
    // 순서: 동아리 행 잠금 → 새 파일 쓰기 → 행 변경 → 커밋 → 이전 파일 삭제.
    // 같은 동아리의 업로드·삭제가 겹쳐도 행 잠금으로 하나씩 처리돼, 커밋된 행이 가리키는 파일은 지워지지 않는다.
    // 새 파일은 커밋 전에 쓰고, 되돌려지면 지운다. 이전 파일은 커밋 뒤에 지우므로 커밋 전에는 조회가 이전 로고를 계속 받는다.
    // 커밋 뒤 삭제나 롤백 뒤 정리가 실패하면(디스크 오류, 프로세스 종료) 어떤 행도 가리키지 않는 파일이 남는다. 조회되지 않고 디스크만 차지한다.
    @Transactional
    fun execute(clubId: Long, file: MultipartFile): String {
        if (file.size > MAX_SIZE) throw XquareException(ErrorCode.CLUB_LOGO_TOO_LARGE)
        val bytes = file.bytes
        val format = ClubLogoFormat.detect(bytes) ?: throw XquareException(ErrorCode.INVALID_CLUB_LOGO)
        val club = clubRepository.findByIdForUpdate(clubId) ?: throw XquareException(ErrorCode.CLUB_NOT_FOUND)
        val previous = club.logoFile
        val saved = clubLogoStorage.save(clubId, bytes, format)
        clubLogoStorage.deleteOnRollback(saved)
        club.changeLogoFile(saved)
        if (previous != null) clubLogoStorage.deleteAfterCommit(previous)
        return club.logoUrl()!!
    }

    companion object {
        // application.yaml의 spring.servlet.multipart.max-file-size와 같은 값이다. 그 상한은 실제 서버에서만 걸리고
        // MockMvc에서는 걸리지 않아서 여기서도 검사한다.
        const val MAX_SIZE = 2L * 1024 * 1024
    }
}
