package app.xquare.xquareopenapi.domain.club.presentation

import app.xquare.xquareopenapi.domain.club.presentation.dto.ClubLogoResponse
import app.xquare.xquareopenapi.domain.club.usecase.DeleteClubLogoUseCase
import app.xquare.xquareopenapi.domain.club.usecase.GetClubLogoUseCase
import app.xquare.xquareopenapi.domain.club.usecase.UploadClubLogoUseCase
import app.xquare.xquareopenapi.global.dto.MessageResponse
import app.xquare.xquareopenapi.global.error.ErrorResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.extensions.Extension
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirements
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.Resource
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.time.Duration

// 권한(조회는 공개, 업로드·삭제는 ADMIN)은 SecurityConfig에서 검사한다.
// 조회를 공개로 두는 이유: <img src>는 X-API-Key 같은 헤더를 보낼 수 없다.
@Tag(name = "동아리")
@RestController
@RequestMapping("/clubs/{clubId}/logo")
class ClubLogoController(
    private val uploadClubLogoUseCase: UploadClubLogoUseCase,
    private val getClubLogoUseCase: GetClubLogoUseCase,
    private val deleteClubLogoUseCase: DeleteClubLogoUseCase,
) {

    @PutMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "uploadClubLogo",
        summary = "동아리 로고 업로드",
        description = "multipart/form-data의 file 파트로 로고 이미지(PNG, JPEG, WEBP, 2MB 이하)를 올립니다. 형식은 파일 내용으로 판별합니다. 이미 있으면 교체합니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "200", description = "저장됨")
    @ApiResponse(responseCode = "400", description = "INVALID_CLUB_LOGO / INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "CLUB_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "409", description = "CONCURRENT_UPDATE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "413", description = "CLUB_LOGO_TOO_LARGE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun uploadLogo(
        @Parameter(description = "로고를 올릴 동아리의 id", example = "1") @PathVariable clubId: Long,
        @RequestPart("file") file: MultipartFile,
    ): ClubLogoResponse = ClubLogoResponse(uploadClubLogoUseCase.execute(clubId, file))

    @SecurityRequirements
    @GetMapping
    @Operation(
        operationId = "getClubLogo",
        summary = "동아리 로고 조회",
        description = "업로드한 로고 이미지를 그대로 반환합니다. <img src>로 쓸 수 있게 키·토큰 없이 열려 있습니다. 동아리가 없거나 로고가 없으면 404입니다. 권한: ALL.",
    )
    @ApiResponse(
        responseCode = "200",
        description = "로고 이미지",
        content = [
            Content(mediaType = "image/png", schema = Schema(type = "string", format = "binary")),
            Content(mediaType = "image/jpeg", schema = Schema(type = "string", format = "binary")),
            Content(mediaType = "image/webp", schema = Schema(type = "string", format = "binary")),
        ],
    )
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "CLUB_LOGO_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun getLogo(@Parameter(description = "로고를 조회할 동아리의 id", example = "1") @PathVariable clubId: Long): ResponseEntity<Resource> {
        val logo = getClubLogoUseCase.execute(clubId)
        // 주소는 교체해도 같으므로 오래 캐시하지 않는다. ETag는 업로드마다 바뀌는 파일 이름이다.
        // If-None-Match가 이 ETag와 같으면 Spring(HttpEntityMethodProcessor)이 본문을 쓰기 전에 304로 끝내므로 파일을 열지 않는다.
        // 본문은 FileSystemResource라 응답을 쓸 때 디스크에서 버퍼 단위로 흘려보낸다.
        return ResponseEntity.ok()
            .contentType(logo.stored.format.mediaType)
            .cacheControl(CacheControl.maxAge(CACHE_MAX_AGE).cachePublic())
            .eTag(logo.fileName)
            .body(FileSystemResource(logo.stored.path))
    }

    @DeleteMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "deleteClubLogo",
        summary = "동아리 로고 삭제",
        description = "업로드한 로고를 지웁니다. 이후 logoUrl은 null이고 로고 조회는 404입니다. 권한: ADMIN.",
        extensions = [Extension(properties = [ExtensionProperty(name = "required-role", value = "ADMIN")])],
    )
    @ApiResponse(responseCode = "200", description = "삭제됨")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "401", description = "INVALID_TOKEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "403", description = "FORBIDDEN", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "404", description = "CLUB_NOT_FOUND / CLUB_LOGO_NOT_FOUND", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "409", description = "CONCURRENT_UPDATE", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    @ApiResponse(responseCode = "500", description = "INTERNAL_SERVER_ERROR", content = [Content(schema = Schema(implementation = ErrorResponse::class))])
    fun deleteLogo(@Parameter(description = "로고를 지울 동아리의 id", example = "1") @PathVariable clubId: Long): MessageResponse {
        deleteClubLogoUseCase.execute(clubId)
        return MessageResponse("삭제되었습니다.")
    }

    companion object {
        private val CACHE_MAX_AGE = Duration.ofMinutes(5)
    }
}
