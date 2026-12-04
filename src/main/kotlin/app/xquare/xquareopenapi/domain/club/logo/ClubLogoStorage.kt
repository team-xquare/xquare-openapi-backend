package app.xquare.xquareopenapi.domain.club.logo

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.UUID

class StoredClubLogo(val path: Path, val format: ClubLogoFormat)

// 동아리 로고를 서버 로컬 디스크(club-logo.storage-path)에 둔다.
// 파일 이름은 "{동아리 id}-{UUID}.{확장자}"로 서버가 만든다. 사용자가 보낸 파일 이름은 쓰지 않으므로 경로 조작(../)이 끼어들 수 없다.
// 교체할 때마다 새 이름으로 쓰므로, 조회 중인 파일을 덮어쓰지 않고 응답의 ETag로도 이 이름을 쓴다.
@Component
class ClubLogoStorage(properties: ClubLogoProperties) {
    private val directory: Path = Path.of(properties.storagePath).toAbsolutePath().normalize()

    init {
        Files.createDirectories(directory)
    }

    // 저장한 파일 이름을 돌려준다.
    fun save(clubId: Long, bytes: ByteArray, format: ClubLogoFormat): String {
        val fileName = "$clubId-${UUID.randomUUID()}.${format.extension}"
        val path = directory.resolve(fileName)
        try {
            Files.write(path, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        } catch (e: FileAlreadyExistsException) {
            // UUID라 사실상 일어나지 않는다. 남의 파일이므로 지우지 않는다.
            throw e
        } catch (e: IOException) {
            // 쓰다 실패한 조각이 남지 않게 지운다. 지우기 실패는 원래 예외를 가리지 않게 무시한다.
            runCatching { Files.deleteIfExists(path) }
            throw e
        }
        return fileName
    }

    // 파일이 없거나 이 클래스가 만든 이름이 아니면 null.
    // 내용은 읽지 않고 위치와 형식만 돌려준다. 본문은 응답을 쓸 때 디스크에서 흘려보내 요청마다 파일 전체를 메모리에 올리지 않는다.
    fun find(fileName: String): StoredClubLogo? {
        val format = formatOf(fileName) ?: return null
        val path = directory.resolve(fileName)
        if (!Files.isRegularFile(path)) {
            log.warn("DB에는 있지만 디스크에 없는 동아리 로고 파일: {}", fileName)
            return null
        }
        return StoredClubLogo(path, format)
    }

    // 실패해도 요청은 성공으로 끝낸다. 남은 파일은 어떤 행도 가리키지 않아 조회되지 않고 디스크만 차지한다.
    fun delete(fileName: String) {
        if (formatOf(fileName) == null) return
        try {
            Files.deleteIfExists(directory.resolve(fileName))
        } catch (e: IOException) {
            log.warn("동아리 로고 파일 삭제 실패: {}", fileName, e)
        }
    }

    // 지금 트랜잭션이 커밋되면 지운다. 되돌려지면 DB가 아직 이 파일을 가리키므로 남긴다.
    fun deleteAfterCommit(fileName: String) {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = delete(fileName)
        })
    }

    // 지금 트랜잭션이 되돌려지면 지운다. 커밋 전에 쓴 새 파일을 어떤 행도 가리키지 않게 되므로 정리한다.
    // 커밋 결과를 모를 때(STATUS_UNKNOWN)는 남긴다. 실제로 커밋됐다면 행이 이 파일을 가리키므로, 지우면 로고 조회가 404가 된다.
    // 남기는 쪽의 손해는 조회되지 않는 파일 하나다.
    fun deleteOnRollback(fileName: String) {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCompletion(status: Int) {
                if (status == TransactionSynchronization.STATUS_ROLLED_BACK) delete(fileName)
            }
        })
    }

    private fun formatOf(fileName: String): ClubLogoFormat? {
        val match = FILE_NAME.matchEntire(fileName) ?: return null
        return ClubLogoFormat.ofExtension(match.groupValues[1])
    }

    companion object {
        private val log = LoggerFactory.getLogger(ClubLogoStorage::class.java)
        private val FILE_NAME = Regex("""\d+-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.([a-z]+)""")
    }
}
