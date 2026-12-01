package app.xquare.xquareopenapi.global.error

import app.xquare.xquareopenapi.global.apiusage.ApiUsageAttributes
import jakarta.servlet.http.HttpServletRequest
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.web.WebProperties
import org.springframework.boot.webmvc.autoconfigure.error.BasicErrorController
import org.springframework.boot.webmvc.autoconfigure.error.ErrorViewResolver
import org.springframework.boot.webmvc.error.ErrorAttributes
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

// 컨트롤러·필터에서 처리기 없이 새어 나온 예외는 서블릿 컨테이너가 /error로 포워드한다. Spring Boot 기본 본문(timestamp, status, error, path)은
// 문서에 적은 500의 { code, message }와 달라서, 5xx만 ErrorResponse와 같은 모양으로 바꾼다. 예외 메시지와 스택은 본문에 넣지 않는다(서버 로그에만 남는다).
// 405·415·미매핑 404 같은 4xx는 지금까지처럼 Spring 기본 본문이다(docs/api-usage-logs.md).
@Controller
class ServerErrorController(
    errorAttributes: ErrorAttributes,
    webProperties: WebProperties,
    errorViewResolvers: ObjectProvider<ErrorViewResolver>,
) : BasicErrorController(errorAttributes, webProperties.error, errorViewResolvers.orderedStream().toList()) {

    @RequestMapping
    override fun error(request: HttpServletRequest): ResponseEntity<MutableMap<String, Any?>> {
        val status = getStatus(request)
        if (!status.is5xxServerError) return super.error(request)
        // 사용 기록은 오류 본문의 code를 이 속성으로 읽는다(MVC 처리기를 거치지 않은 응답이라 직접 남긴다).
        request.setAttribute(ApiUsageAttributes.ERROR_CODE, ErrorCode.INTERNAL_SERVER_ERROR.name)
        return ResponseEntity.status(status).body(
            linkedMapOf<String, Any?>(
                "code" to ErrorCode.INTERNAL_SERVER_ERROR.name,
                "message" to ErrorCode.INTERNAL_SERVER_ERROR.message,
            ),
        )
    }
}
