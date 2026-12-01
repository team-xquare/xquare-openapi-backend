package app.xquare.xquareopenapi.domain.apikey

import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.core.io.FileSystemResource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.init.DatabasePopulatorUtils
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.mysql.MySQLContainer
import java.time.LocalDateTime
import javax.sql.DataSource
import kotlin.test.assertEquals

// 배포 DDL(docs/schema/api_projects.sql)과 기존 DB용 변경 스크립트가 시간표 TIMETABLE 분야를 MySQL enum에 담는지 확인한다.
// Hibernate가 만든 테이블이 아니라 운영에 적용하는 스크립트로 만든 테이블에 저장해 본다.
@DataJpaTest(properties = ["spring.jpa.hibernate.ddl-auto=none"])
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
class ApiProjectFieldSchemaMySqlTest @Autowired constructor(
    private val dataSource: DataSource,
    private val fieldRepository: ApiProjectFieldRepository,
    private val entityManager: EntityManager,
) {

    @Test
    fun `배포 DDL로 만든 테이블에 모든 분야(시간표 포함)를 저장하고 읽는다`() {
        val jdbc = JdbcTemplate(dataSource)
        jdbc.execute("drop table if exists api_project_fields")
        jdbc.execute("drop table if exists api_projects")
        run(jdbc, "docs/schema/api_projects.sql")

        ApiKeyField.entries.forEach { fieldRepository.saveAndFlush(ApiProjectField(1L, it, "테스트 목적", ApplicationType.FIRST, NOW)) }
        entityManager.clear()

        assertEquals(ApiKeyField.entries, fieldRepository.findAllByProjectIdOrderByIdAsc(1L).map { it.field })
        assertEquals(FIELD_ENUM, fieldColumnType(jdbc))
    }

    @Test
    fun `기존 테이블에 변경 스크립트를 적용하면 기존 행은 그대로 두고 시간표를 저장할 수 있다`() {
        val jdbc = JdbcTemplate(dataSource)
        jdbc.execute("drop table if exists api_project_fields")
        // 이 변경 이전의 배포 DDL
        jdbc.execute(
            """
            create table api_project_fields (
                id bigint not null auto_increment, project_id bigint not null,
                field enum ('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER') not null,
                purpose varchar(200) not null, application_type enum ('ADDITIONAL','FIRST') not null,
                status enum ('APPROVED','PENDING','REJECTED') not null, reject_reason varchar(200),
                applied_at datetime(6) not null, decided_at datetime(6), decided_by bigint,
                primary key (id), unique key uk_api_project_fields_project_id_field (project_id, field),
                index ix_api_project_fields_status_applied (status, applied_at, id)
            ) engine = InnoDB default charset = utf8mb4
            """.trimIndent(),
        )
        jdbc.update(
            "insert into api_project_fields (project_id, field, purpose, application_type, status, applied_at) values (1, 'MEAL', '급식 알림', 'FIRST', 'APPROVED', ?)",
            NOW,
        )

        run(jdbc, "docs/schema/migrations/2026-12-01-timetable-field.sql")
        fieldRepository.saveAndFlush(ApiProjectField(1L, ApiKeyField.TIMETABLE, "시간표 알림", ApplicationType.ADDITIONAL, NOW))
        entityManager.clear()

        assertEquals(listOf(ApiKeyField.MEAL, ApiKeyField.TIMETABLE), fieldRepository.findAllByProjectIdOrderByIdAsc(1L).map { it.field })
        // 변경 스크립트와 신규 DDL의 enum 값이 같아야 신규·기존 DB가 같은 스키마가 된다.
        assertEquals(FIELD_ENUM, fieldColumnType(jdbc))
    }

    private fun run(jdbc: JdbcTemplate, path: String) =
        DatabasePopulatorUtils.execute(ResourceDatabasePopulator(FileSystemResource(path)), jdbc.dataSource!!)

    private fun fieldColumnType(jdbc: JdbcTemplate): String? = jdbc.queryForObject(
        "select column_type from information_schema.columns where table_schema = database() and table_name = 'api_project_fields' and column_name = 'field'",
        String::class.java,
    )

    companion object {
        private val NOW = LocalDateTime.of(2026, 12, 1, 10, 0)
        private const val FIELD_ENUM = "enum('CLUB','MEAL','SCHEDULE','STUDENT','STUDY_SUPERVISOR','TEACHER','TIMETABLE')"

        @Container
        @ServiceConnection
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.4")
    }
}
