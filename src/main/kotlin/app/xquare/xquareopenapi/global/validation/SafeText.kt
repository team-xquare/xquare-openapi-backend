package app.xquare.xquareopenapi.global.validation

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import kotlin.reflect.KClass

// 관리자 화면에 그대로 보이는 자유 입력(프로젝트 이름, 사용 목적, 반려 사유)에서 화면을 속이거나 저장소를 깨는 문자를 막는다. 어기면 400 INVALID_INPUT.
// - 제어 문자(U+0000~U+001F, U+007F~U+009F): NUL은 MySQL·프런트의 표시와 검색을 깨고, 탭·줄바꿈은 한 줄짜리 값의 목록 표시를 흐트러뜨린다.
// - 방향 전환 문자(U+202A~U+202E, U+2066~U+2069, U+200E·U+200F, U+061C): 글자 순서를 뒤집어 다른 값처럼 보이게 한다(예: r1<U+202E>gnp.exe).
//   서비스 URL은 #69 보안 리뷰로 이미 막고 있다(ServiceUrl).
// allowLineBreaks를 켜면 줄바꿈(LF·CR)만 허용한다. 여러 줄로 쓸 수 있는 설명(사용 목적, 반려 사유)에 쓴다. null은 @NotNull이 따로 본다.
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [SafeTextValidator::class])
annotation class SafeText(
    val allowLineBreaks: Boolean = false,
    val message: String = "제어 문자와 방향 전환 문자는 넣을 수 없습니다.",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class SafeTextValidator : ConstraintValidator<SafeText, CharSequence> {
    private var allowLineBreaks = false

    override fun initialize(constraintAnnotation: SafeText) {
        allowLineBreaks = constraintAnnotation.allowLineBreaks
    }

    override fun isValid(value: CharSequence?, context: ConstraintValidatorContext?): Boolean =
        value == null || value.none { isForbidden(it) }

    private fun isForbidden(c: Char): Boolean {
        if (allowLineBreaks && (c == '\n' || c == '\r')) return false
        return Character.isISOControl(c) || c in BIDI_RANGE_1 || c in BIDI_RANGE_2 || c in BIDI_MARKS
    }

    companion object {
        private val BIDI_RANGE_1 = '\u202A'..'\u202E'
        private val BIDI_RANGE_2 = '\u2066'..'\u2069'
        private val BIDI_MARKS = setOf('\u200E', '\u200F', '\u061C')
    }
}

// 길이를 UTF-16 코드 단위(String.length)가 아니라 코드 포인트(글자) 수로 센다. @Size는 이모지를 2로 세어 DB 컬럼(utf8mb4 varchar)이 담는 글자 수보다 일찍 거절한다.
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [CodePointLengthValidator::class])
annotation class CodePointLength(
    val max: Int,
    val message: String = "{max}자 이하여야 합니다.",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class CodePointLengthValidator : ConstraintValidator<CodePointLength, CharSequence> {
    private var max = 0

    override fun initialize(constraintAnnotation: CodePointLength) {
        max = constraintAnnotation.max
    }

    override fun isValid(value: CharSequence?, context: ConstraintValidatorContext?): Boolean =
        value == null || Character.codePointCount(value, 0, value.length) <= max
}
