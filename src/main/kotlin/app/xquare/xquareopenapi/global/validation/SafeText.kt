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
    val message: String = "넣을 수 없는 문자(제어·방향 전환·줄 구분·폭 없는 문자)가 있습니다.",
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
        // U+2028·U+2029는 유니코드 줄·문단 구분자다. 줄바꿈 정책(LF·CR만)을 우회하므로 어느 정책에서도 거절한다.
        if (c == '\u2028' || c == '\u2029') return true
        // 폭 없는 문자는 이름처럼 한 줄에 보이는 값에서만 거절한다. 여러 줄 설명에서는 이모지 결합(ZWJ) 등이 정상 입력이다.
        if (!allowLineBreaks && c in INVISIBLE) return true
        return Character.isISOControl(c) || c in BIDI_RANGE_1 || c in BIDI_RANGE_2 || c in BIDI_MARKS
    }

    companion object {
        private val BIDI_RANGE_1 = '\u202A'..'\u202E'
        private val BIDI_RANGE_2 = '\u2066'..'\u2069'
        private val BIDI_MARKS = setOf('\u200E', '\u200F', '\u061C')
        private val INVISIBLE = setOf('\u200B', '\u200C', '\u200D', '\u2060', '\uFEFF')
    }
}

// 보이는 글자가 하나도 없는 값을 거절한다. 다음은 모두 "빈 글자"로 본다.
// - 유니코드 공백(NBSP U+00A0, U+2007 등). Hibernate의 @NotBlank는 Character.isWhitespace만 써서 NBSP를 공백으로 보지 않으므로,
//   trim()이 비워 버릴 값이 통과해 빈 값으로 저장됐다. Kotlin의 trim()·isBlank()와 같은 기준(Character.isWhitespace 또는 isSpaceChar)이다.
// - 서식 문자(Character.getType == FORMAT: 폭 없는 공백·결합 문자, 방향 표시 등)
// - 화면에 아무것도 그리지 않는 채움 문자: 한글 채움 U+115F·U+1160·U+3164·U+FFA0, 점자 빈칸 U+2800
// 이런 문자만 있는 이름·사용 목적·반려 사유는 관리자 화면에서 빈 칸으로 보이므로 거절한다. 다른 글자와 섞여 있으면 통과한다. null은 @NotNull이 따로 본다.
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [NotBlankTextValidator::class])
annotation class NotBlankText(
    val message: String = "공백만 있을 수 없습니다.",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class NotBlankTextValidator : ConstraintValidator<NotBlankText, CharSequence> {
    override fun isValid(value: CharSequence?, context: ConstraintValidatorContext?): Boolean =
        value == null || value.codePoints().anyMatch { !isInvisible(it) }

    private fun isInvisible(codePoint: Int): Boolean =
        Character.isWhitespace(codePoint) ||
            Character.isSpaceChar(codePoint) ||
            Character.getType(codePoint) == Character.FORMAT.toInt() ||
            codePoint in FILLERS ||
            DEFAULT_IGNORABLE.any { codePoint in it }

    companion object {
        private val FILLERS = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)

        // 유니코드 Default_Ignorable_Code_Point 속성(DerivedCoreProperties). 화면에 그리지 않는 것이 기본이다.
        // Character.FORMAT(Cf)이 아닌 것(Mn인 변형 선택자 U+FE00~FE0F·U+E0100~E01EF, 결합 자소 결합 방지 U+034F, 크메르 고유 모음 U+17B4·17B5,
        // 몽골어 변형 선택자 U+180B~180F)과 아직 배정되지 않은 코드 포인트(U+2065, U+FFF0~FFF8, U+E0000~E0FFF의 빈 곳)까지 포함하려고 범위를 직접 둔다.
        // 이모지 뒤에 붙는 변형 선택자(❤️, 키캡)는 앞의 보이는 글자가 있으므로 값 전체는 통과한다.
        private val DEFAULT_IGNORABLE = listOf(
            0x00AD..0x00AD, 0x034F..0x034F, 0x061C..0x061C, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180F,
            0x200B..0x200F, 0x202A..0x202E, 0x2060..0x206F, 0x3164..0x3164, 0xFE00..0xFE0F, 0xFEFF..0xFEFF,
            0xFFA0..0xFFA0, 0xFFF0..0xFFF8, 0x1BCA0..0x1BCA3, 0x1D173..0x1D17A, 0xE0000..0xE0FFF,
        )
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
