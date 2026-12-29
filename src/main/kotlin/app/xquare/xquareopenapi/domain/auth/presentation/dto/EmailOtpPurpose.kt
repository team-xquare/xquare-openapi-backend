package app.xquare.xquareopenapi.domain.auth.presentation.dto

// 인증코드를 어디에 쓸지. 보내면 발송 전에 가입 여부를 확인해 바로 알려 준다.
enum class EmailOtpPurpose {
    // 회원가입: 이미 가입된 이메일이면 409 EMAIL_ALREADY_EXISTS
    SIGNUP,

    // 비밀번호 찾기: 가입되지 않은 이메일이면 404 USER_NOT_FOUND
    PASSWORD_RESET,
}
