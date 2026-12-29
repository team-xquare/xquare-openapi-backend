package app.xquare.xquareopenapi.domain.club

import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClubRoomNameTest {

    // 제어 문자는 요청 검증(SafeText)이 먼저 거절하므로 뺀다.
    private val spaces = (Char.MIN_VALUE..Char.MAX_VALUE).filter { it.isWhitespace() && !it.isISOControl() }

    @Test
    fun `모든 유니코드 공백을 앞뒤에서는 지우고 가운데에서는 한 칸으로 줄인다`() {
        assertTrue(spaces.containsAll(listOf(' ', '\u00A0', '\u2007', '\u202F', '\u3000')))

        for (space in spaces) {
            val code = "U+%04X".format(space.code)
            assertEquals("세미나 2-3", normalizeClubRoom("$space${space}세미나$space$space${space}2-3$space"), code)
            assertEquals("", normalizeClubRoom("$space$space"), code)
        }
    }

    @Test
    fun `공백을 어떻게 섞어도 단어 순서를 지키고 두 번 정리해도 같다`() {
        val random = Random(170)
        val words = listOf("2-3", "세미나", "인공지능", "1실", "Lab", "A_B", "%")
        fun randomSpaces(min: Int) = (1..random.nextInt(min, 4)).map { spaces.random(random) }.joinToString("")

        repeat(1_000) {
            val picked = List(random.nextInt(1, 5)) { words.random(random) }
            val messy = randomSpaces(0) + picked.reduce { acc, word -> acc + randomSpaces(1) + word } + randomSpaces(0)
            val expected = picked.joinToString(" ")

            assertEquals(expected, normalizeClubRoom(messy))
            assertEquals(expected, normalizeClubRoom(expected))
        }
    }
}
