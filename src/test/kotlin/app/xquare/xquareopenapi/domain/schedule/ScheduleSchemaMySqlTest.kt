package app.xquare.xquareopenapi.domain.schedule

import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.core.io.FileSystemResource
import org.springframework.data.domain.Limit
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.init.DatabasePopulatorUtils
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.time.LocalDate
import javax.sql.DataSource
import kotlin.test.assertEquals

// 배포 DDL(docs/schema/schedules.sql)과 기존 DB용 변경 스크립트(2026-12-04-schedule-end-date.sql)가 일정 종료일(OPN-171)을 같은 스키마로 만드는지 본다.
// Hibernate가 만든 테이블이 아니라 운영에 적용하는 스크립트로 만든 테이블을 쓴다.
@DataJpaTest(properties = ["spring.jpa.hibernate.ddl-auto=none"])
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
class ScheduleSchemaMySqlTest @Autowired constructor(
    private val dataSource: DataSource,
    private val scheduleRepository: ScheduleRepository,
    private val entityManager: EntityManager,
) {

    @Test
    fun `배포 DDL로 만든 테이블에 여러 날 일정을 저장하고 조회 기간과 겹치는 일정만 읽는다`() {
        val jdbc = JdbcTemplate(dataSource)
        jdbc.execute("drop table if exists schedules")
        run(jdbc, "docs/schema/schedules.sql")

        val opening = scheduleRepository.saveAndFlush(Schedule(day(9, 1), "개학", null, ScheduleSource.NEIS)).id!!
        val trip = scheduleRepository.saveAndFlush(Schedule(day(8, 30), "수학여행", "2박 3일", ScheduleSource.SCHOOL, endDate = day(9, 1))).id!!
        scheduleRepository.saveAndFlush(Schedule(day(8, 1), "지난 행사", null, ScheduleSource.SCHOOL, endDate = day(8, 31)))
        entityManager.clear()

        val found = scheduleRepository.findAllOverlapping(day(9, 1).minusDays(Schedule.MAX_SPAN_DAYS - 1), day(9, 1), day(9, 30), Limit.of(10))

        assertEquals(listOf(trip to day(9, 1), opening to day(9, 1)), found.map { it.id to it.endDate })
    }

    @Test
    fun `기존 테이블에 변경 스크립트를 적용하면 기존 행과 이전 앱이 넣는 행은 하루짜리가 되고 배포 DDL과 같은 스키마가 된다`() {
        val jdbc = JdbcTemplate(dataSource)
        jdbc.execute("drop table if exists schedules")
        // 이 변경 이전의 배포 DDL
        jdbc.execute(
            """
            create table schedules (
                id bigint not null auto_increment, schedule_date date not null, title varchar(100) not null,
                content varchar(1000) null, source enum ('NEIS', 'SCHOOL') not null,
                primary key (id), index idx_schedules_source_date (source, schedule_date)
            ) engine = InnoDB default charset = utf8mb4
            """.trimIndent(),
        )
        jdbc.update("insert into schedules (schedule_date, title, source) values ('2026-09-01', '개학', 'NEIS')")

        run(jdbc, "docs/schema/migrations/2026-12-04-schedule-end-date.sql")
        // 새 앱으로 바뀌기 전의 이전 앱은 end_date 없이 넣는다.
        jdbc.update("insert into schedules (schedule_date, title, source) values ('2026-09-05', '체육대회', 'SCHOOL')")

        assertEquals(
            listOf(day(9, 1) to day(9, 1), day(9, 5) to day(9, 5)),
            jdbc.query("select schedule_date, end_date from schedules order by id") { rs, _ ->
                rs.getObject(1, LocalDate::class.java) to rs.getObject(2, LocalDate::class.java)
            },
        )

        // 이전 앱은 end_date를 몰라 날짜를 고쳐도 end_date가 옛 날짜로 남는다. 뒤로 옮긴 행(9/5 → 9/12)과 앞으로 옮긴 행(9/1 → 8/28) 둘 다
        // 변경 스크립트 끝의 확인 쿼리가 잡고, 머리말의 재동기화(새 앱이 뜨기 직전에 실행)가 하루짜리로 되돌린다. 두 쿼리는 그 파일의 문장 그대로다.
        jdbc.update("update schedules set schedule_date = '2026-09-12' where title = '체육대회'")
        jdbc.update("update schedules set schedule_date = '2026-08-28' where title = '개학'")
        val invalidRows = "select count(*) from schedules where end_date is null or end_date <> schedule_date"
        assertEquals(2, jdbc.queryForObject(invalidRows, Int::class.java))
        jdbc.update("update schedules set end_date = schedule_date where end_date <> schedule_date")
        assertEquals(0, jdbc.queryForObject(invalidRows, Int::class.java))
        assertEquals(
            listOf(day(8, 28) to day(8, 28), day(9, 12) to day(9, 12)),
            jdbc.query("select schedule_date, end_date from schedules order by id") { rs, _ ->
                rs.getObject(1, LocalDate::class.java) to rs.getObject(2, LocalDate::class.java)
            },
        )

        val migrated = createTable(jdbc)
        jdbc.execute("drop table schedules")
        run(jdbc, "docs/schema/schedules.sql")
        assertEquals(createTable(jdbc), migrated)
    }

    private fun run(jdbc: JdbcTemplate, path: String) =
        DatabasePopulatorUtils.execute(ResourceDatabasePopulator(FileSystemResource(path)), jdbc.dataSource!!)

    // 행 수에 따라 달라지는 AUTO_INCREMENT 값만 빼고 비교한다.
    private fun createTable(jdbc: JdbcTemplate): String =
        jdbc.queryForObject("show create table schedules") { rs, _ -> rs.getString(2) }!!.replace(Regex(" AUTO_INCREMENT=\\d+"), "")

    private fun day(month: Int, dayOfMonth: Int) = LocalDate.of(2026, month, dayOfMonth)

    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.4")
    }
}
