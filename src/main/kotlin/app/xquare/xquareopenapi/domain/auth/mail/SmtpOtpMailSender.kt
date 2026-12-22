package app.xquare.xquareopenapi.domain.auth.mail

import app.xquare.xquareopenapi.global.mail.OtpMailProperties
import jakarta.mail.MessagingException
import org.eclipse.angus.mail.smtp.SMTPSendFailedException
import org.slf4j.LoggerFactory
import org.springframework.boot.mail.autoconfigure.MailProperties
import org.springframework.mail.MailSendException
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.MimeMessageHelper
import org.springframework.stereotype.Component
import org.thymeleaf.TemplateEngine
import org.thymeleaf.context.Context
import java.io.IOException

@Component
class SmtpOtpMailSender(
    private val mailSender: JavaMailSender,
    private val credentials: MailProperties,
    private val properties: OtpMailProperties,
    private val templateEngine: TemplateEngine,
) : OtpMailSender {
    override fun send(email: String, otp: String) {
        if (credentials.username.isNullOrBlank() || credentials.password.isNullOrBlank() || properties.from.isBlank()) {
            throw IllegalStateException("메일 발송 설정(MAIL_USERNAME, MAIL_PASSWORD, MAIL_FROM)이 비어 있습니다.")
        }
        val context = Context()
        context.setVariable("otp", otp)
        val message = mailSender.createMimeMessage()
        val helper = MimeMessageHelper(message, "UTF-8")
        helper.setFrom(properties.from)
        helper.setTo(email)
        helper.setSubject("[XQUARE] 이메일 인증코드")
        helper.setText(templateEngine.process("email/otp", context), true)
        try {
            mailSender.send(message)
        } catch (e: MailSendException) {
            // 한 통만 보내므로 메일별 실패는 많아야 하나다. 없으면 서버가 메일을 접수(250)한 뒤 연결을 닫다가 난 오류다.
            // 메일은 나갔으므로 성공으로 본다.
            val failure = e.messageExceptions.firstOrNull()
            if (failure == null) {
                log.warn("메일 접수 뒤 SMTP 연결 종료 실패", e)
                return
            }
            // 접속·로그인 실패는 같은 예외가 cause에도 들어 있다. 이때는 메일을 보내기 전이라 '알 수 없음'이 아니다.
            if (failure !== e.cause && isMaybeSent(failure)) throw OtpMailMaybeSentException(e)
            throw e
        }
    }

    // 서버의 거절 응답(4xx·5xx)을 받았으면 메일이 나가지 않았다. 응답을 못 받았으면(읽기 타임아웃, 연결 끊김)
    // 서버가 메일을 접수한 뒤일 수 있다. 연결이 끊겨 읽을 응답이 없으면 응답 코드가 -1이다.
    private fun isMaybeSent(e: Exception): Boolean =
        (e is MessagingException && e.nextException is IOException) || (e is SMTPSendFailedException && e.returnCode == -1)

    companion object {
        private val log = LoggerFactory.getLogger(SmtpOtpMailSender::class.java)
    }
}
