package app.xquare.xquareopenapi.domain.auth

import app.xquare.xquareopenapi.domain.auth.FakeSmtpServer.Companion.DROP
import app.xquare.xquareopenapi.domain.auth.FakeSmtpServer.Companion.STALL
import app.xquare.xquareopenapi.domain.auth.mail.OtpMailMaybeSentException
import app.xquare.xquareopenapi.domain.auth.mail.SmtpOtpMailSender
import app.xquare.xquareopenapi.domain.auth.presentation.dto.EmailOtpSendRequest
import app.xquare.xquareopenapi.domain.auth.usecase.SendEmailOtpUseCase
import app.xquare.xquareopenapi.domain.user.UserRepository
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import app.xquare.xquareopenapi.global.mail.OtpMailProperties
import jakarta.mail.Message
import jakarta.mail.Session
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.boot.mail.autoconfigure.MailProperties
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.io.FileSystemResource
import org.springframework.mail.MailAuthenticationException
import org.springframework.mail.MailException
import org.springframework.mail.MailSendException
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.thymeleaf.TemplateEngine
import org.thymeleaf.context.Context
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import java.net.ServerSocket
import java.security.SecureRandom
import java.util.Base64
import java.util.Properties
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SmtpOtpMailSenderTest {
    @Test
    fun `템플릿은 실제 OTP와 유효시간을 HTML로 렌더링한다`() {
        val context = Context()
        context.setVariable("otp", "987654")
        val html = engine().process("email/otp", context)
        assertTrue(html.contains("<strong>987654</strong>"))
        assertTrue(html.contains("5분"))
        assertFalse(html.contains("123456"))
    }

    @Test
    fun `앱 비밀번호로 로그인해 발신인 수신인 제목 HTML을 전송한다`() {
        FakeSmtpServer().use { server ->
            sender(server.port).send(EMAIL, "987654")

            val login = server.commands.single { it.startsWith("AUTH") }.removePrefix("AUTH PLAIN ")
            // AUTH PLAIN은 "권한 ID, 계정, 비밀번호"를 NUL로 이어 보낸다.
            assertEquals(listOf(USERNAME, PASSWORD), String(Base64.getDecoder().decode(login)).split('\u0000').drop(1))
            assertEquals(listOf("RCPT TO:<$EMAIL>"), server.commands.filter { it.startsWith("RCPT") })
            val message = received(server)
            assertEquals(listOf(InternetAddress(FROM)), message.from.toList())
            assertEquals("XQUARE", (message.from.single() as InternetAddress).personal)
            assertEquals(listOf(InternetAddress(EMAIL)), message.getRecipients(Message.RecipientType.TO).toList())
            assertEquals("[XQUARE] 이메일 인증코드", message.subject)
            assertEquals("text/html;charset=UTF-8", message.contentType.replace(" ", ""))
            val html = message.content as String
            assertContains(html, "<strong>987654</strong>")
            assertContains(html, "5분")
        }
    }

    @Test
    fun `계정 앱 비밀번호 발신인 중 하나라도 비어 있으면 접속하지 않고 거부한다`() {
        FakeSmtpServer().use { server ->
            for (blank in listOf("", " ")) {
                for (sender in listOf(
                    sender(server.port, username = blank),
                    sender(server.port, password = blank),
                    sender(server.port, from = blank),
                )) {
                    val error = assertFailsWith<IllegalStateException> { sender.send(EMAIL, "123456") }
                    assertEquals("메일 발송 설정(MAIL_USERNAME, MAIL_PASSWORD, MAIL_FROM)이 비어 있습니다.", error.message)
                    assertSendFails(sender, otpKept = false)
                }
            }
            // 설정 키 자체가 없으면 빈 문자열이 아니라 null이다.
            for (sender in listOf(sender(server.port, username = null), sender(server.port, password = null))) {
                assertFailsWith<IllegalStateException> { sender.send(EMAIL, "123456") }
            }
            assertEquals(emptyList(), server.commands.toList())
        }
    }

    @Test
    fun `로그인 거부는 발송 실패로 바꾸고 OTP를 정리한다`() {
        FakeSmtpServer(mapOf("AUTH" to "535 5.7.8 Username and Password not accepted")).use { server ->
            assertFailsWith<MailAuthenticationException> { sender(server.port).send(EMAIL, "123456") }
            assertSendFails(sender(server.port), otpKept = false)
            assertTrue(server.messages.isEmpty())
        }
    }

    @Test
    fun `서버가 거절 응답을 준 메일은 나가지 않았으므로 OTP를 정리한다`() {
        for ((step, reply) in listOf(
            "MAIL" to "550 5.4.5 Daily user sending limit exceeded",
            "RCPT" to "550 5.1.1 The email account does not exist",
            "DATA" to "451 4.3.0 Try again later",
            "." to "552 5.7.0 Message blocked",
            "." to "421 4.7.0 Try again later",
        )) {
            FakeSmtpServer(mapOf(step to reply)).use { server ->
                assertFailsWith<MailSendException>("$step $reply") { sender(server.port).send(EMAIL, "123456") }
                assertSendFails(sender(server.port), otpKept = false)
            }
        }
    }

    // 로그인까지 끝나야 메일을 보내기 시작하므로, 그 전의 시간 초과나 연결 끊김은 메일이 나가지 않은 게 확실하다.
    @Test
    fun `접속과 로그인 단계의 실패는 메일이 나가지 않았으므로 OTP를 정리한다`() {
        for (step in listOf("CONNECT", "EHLO", "AUTH")) {
            for (failure in listOf(STALL, DROP)) {
                FakeSmtpServer(mapOf(step to failure)).use { server ->
                    assertFailsWith<MailException>("$step $failure") { sender(server.port).send(EMAIL, "123456") }
                    assertSendFails(sender(server.port), otpKept = false)
                    assertTrue(server.messages.isEmpty())
                }
            }
        }
        val closedPort = ServerSocket(0).use { it.localPort }
        assertFailsWith<MailSendException> { sender(closedPort).send(EMAIL, "123456") }
        assertSendFails(sender(closedPort), otpKept = false)
    }

    @Test
    fun `본문을 다 보낸 뒤 응답을 못 받으면 발송 여부를 알 수 없음으로 던지고 OTP는 남긴다`() {
        for (failure in listOf(STALL, DROP)) {
            FakeSmtpServer(mapOf("." to failure)).use { server ->
                val error = assertFailsWith<OtpMailMaybeSentException>(failure) { sender(server.port).send(EMAIL, "123456") }
                assertTrue(error.cause is MailSendException, failure)
            }
            FakeSmtpServer(mapOf("." to failure)).use { server ->
                // 받은 메일의 코드로 검증할 수 있어야 하므로, 남긴 OTP가 메일에 적힌 값과 같은지 본다.
                val otp = assertSendFails(sender(server.port), otpKept = true)
                assertContains(received(server).content as String, "<strong>$otp</strong>")
            }
        }
    }

    // 연결이 이미 끊긴 Transport는 메일을 보내기 전에 IllegalStateException을 던진다(jakarta.mail.Service, SMTPTransport.checkConnected).
    @Test
    fun `메일을 보내기 전에 난 다른 예외는 알 수 없음이 아니므로 그대로 던진다`() {
        val failure = MailSendException(mapOf<Any, Exception>("message" to IllegalStateException("Not connected")))
        val mailSender = object : JavaMailSenderImpl() {
            override fun doSend(mimeMessages: Array<MimeMessage>, originalMessages: Array<out Any>?) = throw failure
        }
        val credentials = MailProperties()
        credentials.username = USERNAME
        credentials.password = PASSWORD
        val sender = SmtpOtpMailSender(mailSender, credentials, OtpMailProperties(FROM), engine())
        assertSame(failure, assertFailsWith<MailSendException> { sender.send(EMAIL, "123456") })
        assertSendFails(sender, otpKept = false)
    }

    @Test
    fun `서버가 접수한 뒤 연결 종료에서 난 실패는 발송 성공으로 본다`() {
        FakeSmtpServer(mapOf("QUIT" to STALL)).use { server ->
            sender(server.port).send(EMAIL, "987654")
            assertContains(server.commands, "QUIT")
            assertContains(received(server).content as String, "<strong>987654</strong>")
        }
    }

    // 테스트용 application.yaml이 main 설정을 통째로 대신하므로, 운영에서 쓰는 파일을 직접 읽어 확인한다.
    @Test
    fun `운영 설정은 구글 SMTP에 STARTTLS와 시간 제한을 걸고 환경변수로 계정을 받는다`() {
        mainConfig("MAIL_USERNAME=$USERNAME", "MAIL_PASSWORD=$PASSWORD", "MAIL_FROM=$FROM").run { context ->
            val sender = context.getBean(JavaMailSenderImpl::class.java)
            assertEquals("smtp.gmail.com", sender.host)
            assertEquals(587, sender.port)
            assertEquals(USERNAME, sender.username)
            assertEquals(PASSWORD, sender.password)
            assertEquals(FROM, context.environment.getProperty("mail.from"))
            assertEquals<Map<*, *>>(
                mapOf(
                    "mail.smtp.auth" to "true",
                    "mail.smtp.starttls.enable" to "true",
                    "mail.smtp.starttls.required" to "true",
                    "mail.smtp.connectiontimeout" to "5000",
                    "mail.smtp.timeout" to "10000",
                    "mail.smtp.writetimeout" to "10000",
                ),
                sender.javaMailProperties,
            )
        }
    }

    @Test
    fun `운영 설정은 환경변수가 없어도 뜨고 발송할 때 거부한다`() {
        mainConfig().run { context ->
            assertEquals("", context.environment.getProperty("mail.from"))
            val sender = SmtpOtpMailSender(
                context.getBean(JavaMailSender::class.java),
                context.getBean(MailProperties::class.java),
                OtpMailProperties(FROM),
                engine(),
            )
            assertFailsWith<IllegalStateException> { sender.send(EMAIL, "123456") }
        }
    }

    @Test
    fun `운영 설정은 STARTTLS를 지원하지 않는 서버에 계정과 메일을 보내지 않는다`() {
        FakeSmtpServer().use { server ->
            mainConfig(
                "MAIL_USERNAME=$USERNAME", "MAIL_PASSWORD=$PASSWORD",
                "spring.mail.host=127.0.0.1", "spring.mail.port=${server.port}",
            ).run { context ->
                val sender = SmtpOtpMailSender(
                    context.getBean(JavaMailSender::class.java),
                    context.getBean(MailProperties::class.java),
                    OtpMailProperties(FROM),
                    engine(),
                )
                assertFailsWith<MailSendException> { sender.send(EMAIL, "123456") }
            }
            assertTrue(server.commands.any { it.startsWith("EHLO") })
            assertTrue(server.commands.none { it.startsWith("AUTH") || it.startsWith("MAIL") })
        }
    }

    private fun mainConfig(vararg properties: String) = ApplicationContextRunner()
        .withPropertyValues(*properties)
        .withInitializer { context ->
            YamlPropertySourceLoader().load("main", FileSystemResource("src/main/resources/application.yaml"))
                .forEach(context.environment.propertySources::addLast)
        }
        .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration::class.java))

    private fun received(server: FakeSmtpServer) =
        MimeMessage(Session.getInstance(Properties()), server.messages.single().byteInputStream())

    // 발송 실패가 EMAIL_SEND_FAILED로 바뀌는지와 OTP를 남겼는지 확인하고, 남긴 OTP를 돌려준다.
    private fun assertSendFails(sender: SmtpOtpMailSender, otpKept: Boolean): String? {
        val repository = FakeEmailOtpRepository(TEST_OTP_PROPERTIES)
        val error = assertFailsWith<XquareException> {
            // purpose를 보내지 않으므로 가입 여부는 조회하지 않는다.
            SendEmailOtpUseCase(repository, sender, SecureRandom(), mock(UserRepository::class.java))
                .execute(EmailOtpSendRequest(EMAIL), "127.0.0.1")
        }
        assertEquals(ErrorCode.EMAIL_SEND_FAILED, error.errorCode)
        assertEquals(if (otpKept) setOf(EMAIL) else emptySet(), repository.otps.keys)
        return repository.otps[EMAIL]
    }

    // 가짜 서버는 TLS를 하지 않으므로 STARTTLS는 켜지 않는다. 운영 설정의 STARTTLS는 위의 '운영 설정' 테스트가 본다.
    private fun sender(
        port: Int,
        username: String? = USERNAME,
        password: String? = PASSWORD,
        from: String = FROM,
    ): SmtpOtpMailSender {
        val credentials = MailProperties()
        credentials.username = username
        credentials.password = password
        val mailSender = JavaMailSenderImpl()
        mailSender.host = "127.0.0.1"
        mailSender.port = port
        mailSender.username = username
        mailSender.password = password
        mailSender.defaultEncoding = "UTF-8"
        mailSender.javaMailProperties = Properties().apply {
            put("mail.smtp.auth", "true")
            put("mail.smtp.connectiontimeout", "300")
            put("mail.smtp.timeout", "300")
            put("mail.smtp.writetimeout", "300")
        }
        return SmtpOtpMailSender(mailSender, credentials, OtpMailProperties(from), engine())
    }

    private fun engine(): TemplateEngine {
        val resolver = ClassLoaderTemplateResolver()
        resolver.prefix = "templates/"
        resolver.suffix = ".html"
        resolver.characterEncoding = "UTF-8"
        val engine = SpringTemplateEngine()
        engine.setTemplateResolver(resolver)
        return engine
    }

    companion object {
        private const val EMAIL = "example@dsm.hs.kr"
        private const val USERNAME = "sender@example.com"
        private const val PASSWORD = "test-app-password"
        private const val FROM = "XQUARE <sender@example.com>"
    }
}
