package app.xquare.xquareopenapi.domain.club

import app.xquare.xquareopenapi.domain.student.Student
import app.xquare.xquareopenapi.domain.student.StudentRepository
import app.xquare.xquareopenapi.global.error.ErrorCode
import app.xquare.xquareopenapi.global.error.XquareException
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.core.io.FileSystemResource
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.init.DatabasePopulatorUtils
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator
import org.springframework.jdbc.datasource.init.ScriptStatementFailedException
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

// 배포 DDL(docs/schema/clubs.sql)과 기존 DB용 변경 스크립트 두 개가 교실을 문자열로 저장하는 같은 스키마를 만드는지 본다(OPN-170).
// Hibernate가 만든 테이블이 아니라 운영에 적용하는 스크립트로 만든 테이블을 쓴다.
@DataJpaTest(properties = ["spring.jpa.hibernate.ddl-auto=none"])
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
class ClubRoomSchemaMySqlTest @Autowired constructor(
    private val jdbc: JdbcTemplate,
    private val clubRepository: ClubRepository,
    private val studentRepository: StudentRepository,
    private val entityManager: EntityManager,
) {

    @BeforeEach
    fun createTables() {
        jdbc.execute("set foreign_key_checks = 0")
        jdbc.execute("drop table if exists clubs, students, teachers")
        jdbc.execute("set foreign_key_checks = 1")
        listOf("students", "teachers", "clubs").forEach { run("docs/schema/$it.sql") }
    }

    @Test
    fun `배포 DDL로 만든 테이블에 교실 이름을 20글자까지 저장하고 같은 이름은 ROOM_ALREADY_IN_USE로 막는다`() {
        // 이모지는 UTF-16으로 2자지만 MySQL varchar(20)은 글자 수로 센다. 요청 검증(CodePointLength)과 같은 기준이다.
        val rooms = listOf("2-3", "세미나 2-3", "\uD83C\uDFB5".repeat(20))
        val manager = studentRepository.saveAndFlush(Student(2345, "홍길동", LocalDate.of(2000, 1, 1), "s2345@dsm.hs.kr"))
        rooms.forEach { clubRepository.saveAndFlush(Club("동아리", null, it, manager, null)) }
        entityManager.clear()

        assertEquals(rooms, clubRepository.findAll().sortedBy { it.id }.map { it.room })
        assertTrue(clubRepository.existsByRoomExcept("세미나 2-3", null))
        assertFalse(clubRepository.existsByRoomExcept("세미나", null))
        val violation = assertFailsWith<DataIntegrityViolationException> {
            clubRepository.saveAndFlush(Club("동아리", null, "2-3", entityManager.getReference(Student::class.java, manager.id), null))
        }
        assertEquals(ErrorCode.ROOM_ALREADY_IN_USE, assertIs<XquareException>(Club.conflictOf(violation)).errorCode)
    }

    @Test
    fun `기존 테이블에 두 스크립트를 차례로 적용하면 ROOM_2_3은 2-3이 되고 배포 DDL과 같은 스키마가 된다`() {
        val fresh = createTable()
        toEnumColumn()
        insert("ROOM_2_3", "ROOM_5_9")

        run(VARCHAR_SCRIPT)
        // 값은 그대로라 아직 떠 있는 이전 앱이 읽을 수 있다. 이전 앱이 그 사이 넣는 값도 들어간다.
        assertEquals(listOf("ROOM_2_3", "ROOM_5_9"), rooms())
        insert("ROOM_1_1")
        // 새 앱이 뜬 뒤 저장한 이름은 바꾸지 않는다.
        insert("세미나 2-4", "ROOM_A")
        run(VALUES_SCRIPT)

        val converted = listOf("2-3", "5-9", "1-1", "세미나 2-4", "ROOM_A")
        assertEquals(converted, rooms())
        assertEquals(fresh, createTable())

        // 프론트 배포 뒤 한 번 더 실행한다. 그 사이 이전 화면이 넣은 값만 바뀐다.
        insert("ROOM_3_4")
        run(VALUES_SCRIPT)
        assertEquals(converted + "3-4", rooms())
    }

    @Test
    fun `이미 2-3을 쓰는 동아리가 있으면 값 변환은 한 행도 바꾸지 않고 실패한다`() {
        insert("ROOM_1_1", "2-3", "ROOM_2_3")

        assertFailsWith<ScriptStatementFailedException> { run(VALUES_SCRIPT) }

        assertEquals(listOf("ROOM_1_1", "2-3", "ROOM_2_3"), rooms())
    }

    // 이 변경 이전의 room 컬럼. 나머지 컬럼과 제약은 배포 DDL과 같다.
    private fun toEnumColumn() {
        val values = (1..5).flatMap { floor -> (1..9).map { "'ROOM_${floor}_$it'" } }
        jdbc.execute("alter table clubs modify column room enum (${values.joinToString(",")}) not null")
    }

    private fun insert(vararg rooms: String) = rooms.forEach { jdbc.update("insert into clubs (name, room) values ('동아리', ?)", it) }

    private fun rooms(): List<String> = jdbc.queryForList("select room from clubs order by id", String::class.java).map { it!! }

    private fun run(path: String) =
        DatabasePopulatorUtils.execute(ResourceDatabasePopulator(FileSystemResource(path)), jdbc.dataSource!!)

    // 행 수에 따라 달라지는 AUTO_INCREMENT 값만 빼고 비교한다.
    private fun createTable(): String =
        jdbc.queryForObject("show create table clubs") { rs, _ -> rs.getString(2) }!!.replace(Regex(" AUTO_INCREMENT=\\d+"), "")

    companion object {
        private const val VARCHAR_SCRIPT = "docs/schema/migrations/2026-12-29-club-room-varchar.sql"
        private const val VALUES_SCRIPT = "docs/schema/migrations/2026-12-29-club-room-values-after-deploy.sql"

        @Container
        @ServiceConnection
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.4")
    }
}
