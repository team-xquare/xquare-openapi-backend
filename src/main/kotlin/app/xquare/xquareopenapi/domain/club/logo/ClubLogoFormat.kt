package app.xquare.xquareopenapi.domain.club.logo

import org.springframework.http.MediaType

// 동아리 로고로 받는 이미지 형식. 파일 이름·Content-Type은 클라이언트가 마음대로 정하므로 믿지 않고 파일 앞부분(매직 바이트)으로 판별한다.
// extension은 저장 파일 이름의 확장자이고, 조회 응답의 Content-Type도 이 확장자로 정한다.
enum class ClubLogoFormat(val extension: String, val mediaType: MediaType) {
    PNG("png", MediaType.IMAGE_PNG),
    JPEG("jpg", MediaType.IMAGE_JPEG),
    WEBP("webp", MediaType.parseMediaType("image/webp")),
    ;

    companion object {
        private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        // WEBP는 RIFF 컨테이너다: "RIFF" + 4바이트 길이 + "WEBP".
        private val RIFF = "RIFF".toByteArray(Charsets.US_ASCII)
        private val WEBP_TAG = "WEBP".toByteArray(Charsets.US_ASCII)

        // 지원하지 않는 형식이면 null.
        fun detect(bytes: ByteArray): ClubLogoFormat? = when {
            bytes.startsWith(PNG_SIGNATURE, 0) -> PNG
            bytes.startsWith(JPEG_SIGNATURE, 0) -> JPEG
            bytes.startsWith(RIFF, 0) && bytes.startsWith(WEBP_TAG, 8) -> WEBP
            else -> null
        }

        fun ofExtension(extension: String): ClubLogoFormat? = entries.firstOrNull { it.extension == extension }

        private fun ByteArray.startsWith(prefix: ByteArray, offset: Int): Boolean {
            if (size < offset + prefix.size) return false
            return prefix.indices.all { this[offset + it] == prefix[it] }
        }
    }
}
