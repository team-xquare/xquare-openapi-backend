package app.xquare.xquareopenapi.domain.club

import app.xquare.xquareopenapi.domain.apikey.ApiKeyField
import app.xquare.xquareopenapi.domain.apikey.ApiProjectFieldRepository
import app.xquare.xquareopenapi.domain.apikey.ApiProjectRepository
import app.xquare.xquareopenapi.domain.apikey.saveApiKey
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoFormat
import app.xquare.xquareopenapi.domain.club.logo.ClubLogoStorage
import app.xquare.xquareopenapi.domain.club.usecase.UploadClubLogoUseCase
import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.student.StudentRepository
import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpMethod
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.head
import org.springframework.test.web.servlet.multipart
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import kotlin.io.path.listDirectoryEntries
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

// 로고 파일은 클래스마다 새로 만든 임시 디렉터리에 쓴다. 디렉터리의 파일 수로 교체·삭제 때 이전 파일이 지워졌는지 본다.
@SpringBootTest
@AutoConfigureMockMvc
class ClubLogoTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val clubRepository: ClubRepository,
    private val studentRepository: StudentRepository,
    private val apiProjectRepository: ApiProjectRepository,
    private val apiProjectFieldRepository: ApiProjectFieldRepository,
    private val uploadClubLogoUseCase: UploadClubLogoUseCase,
    private val clubLogoStorage: ClubLogoStorage,
    private val transactionManager: PlatformTransactionManager,
    jwtProvider: JwtProvider,
) {
    private val adminToken = jwtProvider.generateAccessToken(1L, Role.ADMIN)
    private val userToken = jwtProvider.generateAccessToken(2L, Role.USER)

    @BeforeEach
    fun setUp() {
        saveApiKey(apiProjectRepository, apiProjectFieldRepository, 2L, RAW_API_KEY, ApiKeyField.STUDENT, ApiKeyField.CLUB)
    }

    @AfterEach
    fun tearDown() {
        apiProjectFieldRepository.deleteAll()
        apiProjectRepository.deleteAll()
        clubRepository.deleteAll()
        studentRepository.deleteAll()
        storedFiles().forEach(Files::delete)
    }

    @Test
    fun `PNG를 올리면 200과 logoUrl을 주고 동아리 조회·목록·학생 조회에 logoUrl이 나온다`() {
        val club = club()

        upload(club.id!!, PNG).andExpect {
            status { isOk() }
            jsonPath("$.logoUrl") { value("/clubs/${club.id}/logo") }
        }

        mockMvc.get("/clubs/${club.id}") { apiKey() }.andExpect {
            status { isOk() }
            jsonPath("$.logoUrl") { value("/clubs/${club.id}/logo") }
            // 요청으로 받는 기존 logo 값은 그대로다.
            jsonPath("$.logo") { value("logo.png") }
        }
        mockMvc.get("/clubs") { apiKey() }.andExpect {
            jsonPath("$.content[0].logoUrl") { value("/clubs/${club.id}/logo") }
        }
        mockMvc.get("/students/${club.manager!!.id}") { apiKey() }.andExpect {
            jsonPath("$.club.logoUrl") { value("/clubs/${club.id}/logo") }
        }
        assertEquals(1, storedFiles().size)
    }

    @Test
    fun `로고가 없으면 logoUrl은 null이고 로고 조회는 404 CLUB_LOGO_NOT_FOUND`() {
        val club = club()

        mockMvc.get("/clubs/${club.id}") { apiKey() }.andExpect {
            jsonPath("$.logoUrl") { value(null as Any?) }
        }
        mockMvc.get("/clubs/${club.id}/logo").andExpectLogoNotFound()
    }

    @Test
    fun `로고 조회는 키·토큰 없이 이미지 바이트와 Content-Type, 캐시 헤더를 준다`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }

        val response = mockMvc.get("/clubs/${club.id}/logo").andExpect {
            status { isOk() }
            content { contentType("image/png") }
            header { string("Cache-Control", containsString("max-age=300")) }
            header { string("Cache-Control", containsString("public")) }
            // 형식 검사는 앞부분 서명만 보므로, 브라우저가 내용을 HTML 등으로 추측해 실행하지 않게 하는 이 헤더가 빠지면 안 된다.
            header { string("X-Content-Type-Options", "nosniff") }
        }.andReturn().response

        assertContentEquals(PNG, response.contentAsByteArray)
        val eTag = response.getHeader("ETag")!!
        // HEAD도 키·토큰 없이 열린다.
        mockMvc.head("/clubs/${club.id}/logo").andExpect { status { isOk() } }
        // 같은 ETag로 다시 물으면 본문 없이 304.
        mockMvc.get("/clubs/${club.id}/logo") { header("If-None-Match", eTag) }.andExpect { status { isNotModified() } }
    }

    @Test
    fun `토큰이나 API 키를 보내도 로고 조회는 그대로 열린다`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }

        mockMvc.get("/clubs/${club.id}/logo") { bearer(userToken) }.andExpect { status { isOk() } }
        mockMvc.get("/clubs/${club.id}/logo") { apiKey() }.andExpect { status { isOk() } }
        mockMvc.get("/clubs/${club.id}/logo") { bearer("invalid-token") }.andExpect { status { isOk() } }
    }

    @Test
    fun `JPEG와 WEBP도 받고 내용에 맞는 Content-Type으로 돌려준다`() {
        val club = club()

        // 파일 이름·Content-Type을 일부러 틀리게 보내도 내용으로 판별한다.
        upload(club.id!!, JPEG, fileName = "logo.png", contentType = "image/png").andExpect { status { isOk() } }
        mockMvc.get("/clubs/${club.id}/logo").andExpect { content { contentType("image/jpeg") } }

        upload(club.id!!, WEBP, fileName = "logo.jpg", contentType = "image/jpeg").andExpect { status { isOk() } }
        mockMvc.get("/clubs/${club.id}/logo").andExpect { content { contentType("image/webp") } }
    }

    @Test
    fun `이미지가 아니면 확장자·Content-Type이 이미지여도 400 INVALID_CLUB_LOGO`() {
        val club = club()

        listOf(
            "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray(),
            "GIF89a".toByteArray(),
            // RIFF지만 WEBP가 아닌 파일(WAV)
            "RIFF\u0000\u0000\u0000\u0000WAVEfmt ".toByteArray(),
            // PNG 서명의 앞부분만 있는 파일
            PNG.copyOf(7),
            ByteArray(0),
        ).forEach { bytes ->
            upload(club.id!!, bytes, fileName = "logo.png", contentType = "image/png").andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_CLUB_LOGO") }
                jsonPath("$.message") { value("로고는 PNG, JPEG, WEBP 이미지만 올릴 수 있습니다.") }
            }
        }
        assertNull(clubRepository.findById(club.id!!).get().logoFile)
        assertEquals(0, storedFiles().size)
    }

    @Test
    fun `2MB를 넘으면 413 CLUB_LOGO_TOO_LARGE이고 2MB까지는 받는다`() {
        val club = club()

        upload(club.id!!, PNG.copyOf(MAX_SIZE + 1)).andExpect {
            status { isPayloadTooLarge() }
            jsonPath("$.code") { value("CLUB_LOGO_TOO_LARGE") }
            jsonPath("$.message") { value("로고 파일은 2MB 이하여야 합니다.") }
        }
        assertEquals(0, storedFiles().size)

        upload(club.id!!, PNG.copyOf(MAX_SIZE)).andExpect { status { isOk() } }
    }

    @Test
    fun `file 파트가 없으면 400 INVALID_INPUT`() {
        val club = club()

        mockMvc.multipart(HttpMethod.PUT, "/clubs/${club.id}/logo") {
            bearer(adminToken)
            file(MockMultipartFile("other", "logo.png", "image/png", PNG))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_INPUT") }
        }
    }

    @Test
    fun `USER 토큰이면 업로드·삭제가 403 FORBIDDEN이고 토큰이 없으면 401 INVALID_TOKEN`() {
        val club = club()

        upload(club.id!!, PNG, token = userToken).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        mockMvc.delete("/clubs/${club.id}/logo") { bearer(userToken) }.andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("FORBIDDEN") }
        }
        upload(club.id!!, PNG, token = null).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_TOKEN") }
        }
        // API 키로는 업로드할 수 없다(키 체인은 조회만 가져간다).
        mockMvc.multipart(HttpMethod.PUT, "/clubs/${club.id}/logo") {
            apiKey()
            file(MockMultipartFile("file", "logo.png", "image/png", PNG))
        }.andExpect { status { isUnauthorized() } }
        assertEquals(0, storedFiles().size)
    }

    @Test
    fun `없는 동아리면 업로드·삭제는 404 CLUB_NOT_FOUND, 조회는 404 CLUB_LOGO_NOT_FOUND`() {
        upload(999_999, PNG).andExpectClubNotFound()
        mockMvc.delete("/clubs/999999/logo") { bearer(adminToken) }.andExpectClubNotFound()
        mockMvc.get("/clubs/999999/logo").andExpectLogoNotFound()
        assertEquals(0, storedFiles().size)
    }

    @Test
    fun `교체하면 새 이미지를 주고 이전 파일은 지운다`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }
        val first = storedFiles().single()

        upload(club.id!!, JPEG).andExpect { status { isOk() } }

        val second = storedFiles().single()
        assertEquals(false, first == second)
        val response = mockMvc.get("/clubs/${club.id}/logo").andReturn().response
        assertContentEquals(JPEG, response.contentAsByteArray)
    }

    @Test
    fun `로고를 지우면 조회가 404이고 logoUrl이 null이며 파일도 지운다`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }

        mockMvc.delete("/clubs/${club.id}/logo") { bearer(adminToken) }.andExpect {
            status { isOk() }
            jsonPath("$.message") { value("삭제되었습니다.") }
        }

        mockMvc.get("/clubs/${club.id}/logo").andExpectLogoNotFound()
        mockMvc.get("/clubs/${club.id}") { apiKey() }.andExpect { jsonPath("$.logoUrl") { value(null as Any?) } }
        assertEquals(0, storedFiles().size)
        // 다시 지우면 지울 로고가 없다.
        mockMvc.delete("/clubs/${club.id}/logo") { bearer(adminToken) }.andExpectLogoNotFound()
    }

    @Test
    fun `동아리를 지우면 로고 파일도 지운다`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }

        mockMvc.delete("/clubs/${club.id}") { bearer(adminToken) }.andExpect { status { isOk() } }

        assertEquals(0, storedFiles().size)
        mockMvc.get("/clubs/${club.id}/logo").andExpectLogoNotFound()
    }

    @Test
    fun `DB에는 있지만 디스크에서 사라진 로고는 404 CLUB_LOGO_NOT_FOUND`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }
        storedFiles().forEach(Files::delete)

        mockMvc.get("/clubs/${club.id}/logo").andExpectLogoNotFound()
    }

    @Test
    fun `첫 업로드가 되돌려지면 새 파일을 지우고 logoFile은 null로 남는다`() {
        val club = club()

        TransactionTemplate(transactionManager).executeWithoutResult { status ->
            uploadClubLogoUseCase.execute(club.id!!, MockMultipartFile("file", "logo.png", "image/png", PNG))
            assertEquals(1, storedFiles().size)
            status.setRollbackOnly()
        }

        assertEquals(0, storedFiles().size)
        assertNull(clubRepository.findLogoFileById(club.id!!))
    }

    @Test
    fun `교체가 되돌려지면 새 파일만 지우고 이전 파일과 DB 값은 그대로다`() {
        val club = club()
        upload(club.id!!, PNG).andExpect { status { isOk() } }
        val previous = storedFiles().single()

        TransactionTemplate(transactionManager).executeWithoutResult { status ->
            uploadClubLogoUseCase.execute(club.id!!, MockMultipartFile("file", "logo.jpg", "image/jpeg", JPEG))
            assertEquals(2, storedFiles().size)
            status.setRollbackOnly()
        }

        assertEquals(previous, storedFiles().single())
        assertEquals(previous.fileName.toString(), clubRepository.findLogoFileById(club.id!!))
        assertContentEquals(PNG, mockMvc.get("/clubs/${club.id}/logo").andReturn().response.contentAsByteArray)
    }

    @Test
    fun `커밋 결과를 모르면(STATUS_UNKNOWN) 새 파일을 남기고, 되돌려졌을 때만 지운다`() {
        val unknown = clubLogoStorage.save(1L, PNG, ClubLogoFormat.PNG)
        val rolledBack = clubLogoStorage.save(1L, PNG, ClubLogoFormat.PNG)

        completeWith(TransactionSynchronization.STATUS_UNKNOWN) { clubLogoStorage.deleteOnRollback(unknown) }
        completeWith(TransactionSynchronization.STATUS_ROLLED_BACK) { clubLogoStorage.deleteOnRollback(rolledBack) }

        assertEquals(listOf(unknown), storedFiles().map { it.fileName.toString() })
    }

    // 등록한 동기화 콜백을 주어진 트랜잭션 결과로 실행한다. 실제 DB에서는 STATUS_UNKNOWN을 만들 수 없어 직접 부른다.
    private fun completeWith(status: Int, register: () -> Unit) {
        TransactionSynchronizationManager.initSynchronization()
        try {
            register()
            TransactionSynchronizationManager.getSynchronizations().forEach { it.afterCompletion(status) }
        } finally {
            TransactionSynchronizationManager.clearSynchronization()
        }
    }

    private fun upload(
        clubId: Long,
        bytes: ByteArray,
        fileName: String = "logo.png",
        contentType: String = "image/png",
        token: String? = adminToken,
    ) = mockMvc.multipart(HttpMethod.PUT, "/clubs/$clubId/logo") {
        if (token != null) bearer(token)
        file(MockMultipartFile("file", fileName, contentType, bytes))
    }

    private fun club(): Club {
        val manager = studentRepository.save(Student(2345, "학생2345", LocalDate.of(2000, 1, 1), "s2345@dsm.hs.kr"))
        val club = clubRepository.save(Club("DMS", "logo.png", ClubRoom.ROOM_2_1, manager, null))
        manager.joinClub(club)
        studentRepository.save(manager)
        return club
    }

    private fun storedFiles(): List<Path> = storageDir.listDirectoryEntries()

    private fun ResultActionsDsl.andExpectLogoNotFound() = andExpect {
        status { isNotFound() }
        jsonPath("$.code") { value("CLUB_LOGO_NOT_FOUND") }
        jsonPath("$.message") { value("등록된 동아리 로고가 없습니다.") }
    }

    private fun ResultActionsDsl.andExpectClubNotFound() = andExpect {
        status { isNotFound() }
        jsonPath("$.code") { value("CLUB_NOT_FOUND") }
    }

    private fun MockHttpServletRequestDsl.bearer(token: String) = header("Authorization", "Bearer $token")

    private fun MockHttpServletRequestDsl.apiKey() = header("X-API-Key", RAW_API_KEY)

    companion object {
        private const val RAW_API_KEY = "xq_test-logo-api-key"
        private const val MAX_SIZE = 2 * 1024 * 1024

        private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52)
        private val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0x10, 0x4A, 0x46, 0x49, 0x46)
        private val WEBP = "RIFF$\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.US_ASCII)

        private val storageDir: Path = Files.createTempDirectory("club-logo-test")

        @JvmStatic
        @DynamicPropertySource
        fun storagePath(registry: DynamicPropertyRegistry) {
            registry.add("club-logo.storage-path") { storageDir.toString() }
        }
    }
}
