package app.xquare.xquareopenapi.domain.club

import app.xquare.xquareopenapi.domain.user.Role
import app.xquare.xquareopenapi.global.jwt.JwtProvider
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

// MockMvc는 spring.servlet.multipart 상한을 적용하지 않아서(파일을 직접 넣는다) 실제 서버로 확인한다.
// 상한은 핸들러 전에 multipart를 읽을 때 걸리므로 없는 동아리 id로 보낸다. 상한 안이면 핸들러까지 가서 404다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClubLogoUploadLimitHttpTest @Autowired constructor(
    private val jwtProvider: JwtProvider,
) {

    @LocalServerPort
    private var port: Int = 0

    @Test
    fun `multipart 상한(2MB)을 넘으면 Tomcat 기본 응답이 아니라 413 CLUB_LOGO_TOO_LARGE JSON으로 응답한다`() {
        val response = upload(PNG_SIGNATURE + ByteArray(MAX_SIZE + 512 * 1024))

        assertEquals(413, response.statusCode())
        assertEquals("""{"code":"CLUB_LOGO_TOO_LARGE","message":"로고 파일은 2MB 이하여야 합니다."}""", response.body())
    }

    @Test
    fun `2MB 이하는 multipart 상한에 걸리지 않는다(Spring 기본 1MB가 아니다)`() {
        val response = upload(PNG_SIGNATURE + ByteArray(MAX_SIZE - 1024 - PNG_SIGNATURE.size))

        assertEquals(404, response.statusCode())
        assertEquals("""{"code":"CLUB_NOT_FOUND","message":"존재하지 않는 동아리입니다."}""", response.body())
    }

    private fun upload(bytes: ByteArray): HttpResponse<String> {
        val boundary = "xquare-logo-boundary"
        val body = ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"logo.png\"\r\nContent-Type: image/png\r\n\r\n".toByteArray())
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()
        val request = HttpRequest.newBuilder(URI("http://localhost:$port/clubs/999999/logo"))
            .header("Authorization", "Bearer ${jwtProvider.generateAccessToken(1L, Role.ADMIN)}")
            .header("Content-Type", "multipart/form-data; boundary=$boundary")
            .PUT(HttpRequest.BodyPublishers.ofByteArray(body))
            .build()
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    }

    companion object {
        private const val MAX_SIZE = 2 * 1024 * 1024
        private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}
