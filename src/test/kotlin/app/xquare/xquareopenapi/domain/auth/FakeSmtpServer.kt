package app.xquare.xquareopenapi.domain.auth

import java.io.BufferedReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// 루프백에서 SMTP 대화를 받는 서버. 접속 한 건씩 차례로 처리한다.
// 단계 이름은 명령의 첫 단어(EHLO, AUTH, MAIL, RCPT, DATA, QUIT)이고, 접속 직후 인사말은 "CONNECT", 본문 끝의 점은 "."이다.
// replies로 단계별 응답을 바꾼다. DROP은 응답 없이 연결을 끊고, STALL은 닫을 때까지 응답하지 않는다.
class FakeSmtpServer(private val replies: Map<String, String> = emptyMap()) : AutoCloseable {
    val commands = CopyOnWriteArrayList<String>()

    // 서버가 250으로 접수했는지와 상관없이, 끝의 점까지 받은 메일 원문.
    val messages = CopyOnWriteArrayList<String>()
    private val release = CountDownLatch(1)
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = server.localPort

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (e: java.io.IOException) {
                    return@thread
                }
                try {
                    socket.use { talk(it) }
                } catch (e: java.io.IOException) {
                    // 클라이언트가 먼저 끊은 경우. 다음 접속을 받는다.
                }
            }
        }
    }

    private fun talk(socket: Socket) {
        val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
        if (!answer(socket, "CONNECT")) return
        while (true) {
            val line = reader.readLine() ?: return
            commands.add(line)
            val step = line.substringBefore(' ').uppercase()
            if (!answer(socket, step) || step == "QUIT") return
            if (step == "DATA" && !replies.containsKey("DATA")) {
                messages.add(readMessage(reader))
                if (!answer(socket, ".")) return
            }
        }
    }

    private fun readMessage(reader: BufferedReader): String =
        generateSequence { reader.readLine() }.takeWhile { it != "." }.joinToString("\r\n") { it.removePrefix(".") }

    private fun answer(socket: Socket, step: String): Boolean {
        val reply = replies[step] ?: DEFAULT_REPLIES[step] ?: "250 OK"
        if (reply == STALL) release.await(10, TimeUnit.SECONDS)
        if (reply == STALL || reply == DROP) return false
        socket.getOutputStream().write("$reply\r\n".toByteArray())
        return true
    }

    override fun close() {
        release.countDown()
        server.close()
    }

    companion object {
        const val DROP = "<drop>"
        const val STALL = "<stall>"
        private val DEFAULT_REPLIES = mapOf(
            "CONNECT" to "220 localhost ESMTP",
            "EHLO" to "250-localhost\r\n250 AUTH PLAIN",
            "AUTH" to "235 Accepted",
            "DATA" to "354 Go ahead",
            "QUIT" to "221 Bye",
        )
    }
}
