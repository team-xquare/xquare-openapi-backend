package app.xquare.xquareopenapi.domain.apikey.presentation.dto

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import java.net.URI
import java.net.URISyntaxException
import kotlin.reflect.KClass

const val SERVICE_URL_MAX_LENGTH = 255

// 서비스 URL 검증 규칙. 프로젝트 생성·수정과 분야 신청이 같이 쓴다. null은 통과한다(선택 입력).
// 관리자가 제한 분야 승인 여부를 정할 때 보는 값이라, 보이는 주소와 실제 호스트가 달라지는 값을 막는다(#69 보안 리뷰).
// - 출력 가능한 ASCII(0x21~0x7E)만 받는다. 제어 문자, 방향 전환 문자(U+202E), 공백·줄 바꿈 없는 공백(U+00A0)을 막고, 한글 도메인은 퓨니코드로 받는다.
// - java.net.URI로 읽어 스킴이 http·https(소문자)이고 호스트가 있으며 사용자 정보(xquare.app@다른-호스트)가 없어야 한다.
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [ServiceUrlValidator::class])
annotation class ServiceUrl(
    val message: String = "호스트가 있는 http·https 주소여야 하고, 사용자 정보·공백·ASCII 밖 문자는 넣을 수 없습니다.",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class ServiceUrlValidator : ConstraintValidator<ServiceUrl, String> {
    override fun isValid(value: String?, context: ConstraintValidatorContext?): Boolean {
        if (value == null) return true
        if (value.any { it !in '!'..'~' }) return false
        val uri = try {
            URI(value)
        } catch (_: URISyntaxException) {
            return false
        }
        return (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null
    }
}
