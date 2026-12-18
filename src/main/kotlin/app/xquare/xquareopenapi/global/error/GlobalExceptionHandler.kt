package app.xquare.xquareopenapi.global.error

import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.support.MissingServletRequestPartException

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(XquareException::class)
    fun handleXquareException(e: XquareException): ResponseEntity<ErrorResponse> {
        val response = ResponseEntity.status(e.errorCode.status)
        val retryAfter = e.retryAfter
        if (retryAfter != null) {
            // Retry-After는 초 단위 정수라 남은 시간을 올림한다. 내림하면 그 시각에 다시 요청해도 아직 막힌다.
            response.header(HttpHeaders.RETRY_AFTER, ((retryAfter.toMillis() + 999) / 1000).toString())
        }
        return response.body(ErrorResponse.of(e.errorCode, e.message))
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(e: MethodArgumentNotValidException): ResponseEntity<ErrorResponse> {
        // 쿼리 파라미터 타입 변환 실패(예: grade=abc)의 기본 메시지는 내부 타입 이름을 드러내서 바꾼다.
        val message = e.bindingResult.fieldErrors.joinToString(", ") {
            "${it.field}: ${if (it.isBindingFailure) TYPE_MISMATCH_MESSAGE else it.defaultMessage}"
        }
        return invalidInput(message)
    }

    // 경로 변수가 타입에 맞지 않을 때 난다(예: /students/abc).
    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatchException(e: MethodArgumentTypeMismatchException): ResponseEntity<ErrorResponse> =
        invalidInput(ErrorCode.INVALID_INPUT.message)

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleNotReadableException(e: HttpMessageNotReadableException): ResponseEntity<ErrorResponse> =
        invalidInput(ErrorCode.INVALID_INPUT.message)

    // spring.servlet.multipart 상한을 넘은 업로드. 파일을 받는 API는 동아리 로고뿐이라 그 에러 코드로 응답한다.
    // 처리하지 않으면 Spring 기본 본문(413)이 나간다.
    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleMaxUploadSize(e: MaxUploadSizeExceededException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(ErrorCode.CLUB_LOGO_TOO_LARGE.status).body(ErrorResponse.of(ErrorCode.CLUB_LOGO_TOO_LARGE))

    // multipart 요청에 file 파트가 없는 경우다.
    @ExceptionHandler(MissingServletRequestPartException::class)
    fun handleMissingPartException(e: MissingServletRequestPartException): ResponseEntity<ErrorResponse> =
        invalidInput(ErrorCode.INVALID_INPUT.message)

    // 본문을 multipart로 읽지 못한 경우다. 깨진 요청 외에 임시 업로드 디렉터리가 없거나 디스크가 찬 서버 쪽 원인도
    // 같은 예외로 감싸여 오므로, 400으로 응답하되 원인을 찾을 수 있게 로그를 남긴다.
    @ExceptionHandler(MultipartException::class)
    fun handleMultipartException(e: MultipartException): ResponseEntity<ErrorResponse> {
        log.warn("multipart 파싱 실패", e)
        return invalidInput(ErrorCode.INVALID_INPUT.message)
    }

    // 데드락이나 잠금 대기 시간 초과로 DB가 트랜잭션을 되돌린 경우다(CannotAcquireLockException 등).
    // 다시 보내면 처리되는 실패라 형식 없는 500 대신 409로 알려 준다.
    @ExceptionHandler(PessimisticLockingFailureException::class)
    fun handleLockFailure(e: PessimisticLockingFailureException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(ErrorCode.CONCURRENT_UPDATE.status).body(ErrorResponse.of(ErrorCode.CONCURRENT_UPDATE))

    // Redis·DB 장애(Spring이 DataAccessException으로 바꿔 던짐)도 기본 오류 응답 대신 {code, message} 형식의 500으로 응답한다.
    @ExceptionHandler(DataAccessException::class)
    fun handleDataAccessException(e: DataAccessException): ResponseEntity<ErrorResponse> {
        log.error("저장소 접근 실패", e)
        return ResponseEntity.status(ErrorCode.INTERNAL_SERVER_ERROR.status).body(ErrorResponse.of(ErrorCode.INTERNAL_SERVER_ERROR))
    }

    private fun invalidInput(message: String) =
        ResponseEntity.status(ErrorCode.INVALID_INPUT.status).body(ErrorResponse.of(ErrorCode.INVALID_INPUT, message))

    companion object {
        private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)
        private const val TYPE_MISMATCH_MESSAGE = "형식이 올바르지 않습니다."
    }
}
