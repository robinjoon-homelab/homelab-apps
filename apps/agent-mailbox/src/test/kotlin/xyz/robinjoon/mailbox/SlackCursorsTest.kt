package xyz.robinjoon.mailbox

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import xyz.robinjoon.mailbox.delivery.adapter.outbound.persistence.SlackCursors
import java.util.UUID

class SlackCursorsTest {
    @Test
    fun `재시작해도 발송 ID와 완료한 조회 위치를 보존한다`() {
        EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start().use { db ->
            Flyway
                .configure()
                .dataSource(db.postgresDatabase)
                .load()
                .migrate()
            val jdbc = JdbcTemplate(db.postgresDatabase)
            val first = SlackCursors(jdbc)
            val post = UUID.randomUUID()
            jdbc.update(
                "insert into mailbox_post(id,channel,root,created,body) values (?, ?, ?, ?, ?)",
                post.toString(),
                "planning",
                post.toString(),
                0L,
                "{}",
            )
            val id = first.dispatchId(post)
            assertNotEquals(post, id)
            val scope = "T1:C1:UDOT"
            first.track(scope, "", "1700000000.000001")
            first.track(scope, "1700000000.000001", "1700000000.000001")
            first.advance(scope, "", "1700000001.000002")
            val restarted = SlackCursors(JdbcTemplate(db.postgresDatabase))
            restarted.track(scope, "", "1700000002.000003")
            restarted.advance(scope, "", "1700000000.000001")
            assertEquals(id, restarted.dispatchId(post))
            assertEquals("1700000001.000002", restarted.positions(scope)[""])
            assertEquals("1700000000.000001", restarted.positions(scope)["1700000000.000001"])
            assertEquals(emptyMap<String, String>(), restarted.positions("T1:C1:UMUSE"))
            jdbc.update("delete from mailbox_post where id = ?", post.toString())
            assertEquals(0, jdbc.queryForObject("select count(*) from slack_dispatch", Int::class.java))
        }
    }
}
