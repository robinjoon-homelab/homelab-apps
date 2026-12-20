package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.util.UUID

class AgentAccountMigrationTest {
    @Test
    fun `a clean schema stores permissions only on accounts`() {
        MigratedH2Database().use { db ->
            verifySchema(db)
            assertThat(count(db, "agent_accounts")).isZero()
        }
    }

    @Test
    fun `upgrade keeps credentials authorization state and history while discarding old permission storage`() {
        MigratedH2Database(target = "36").use { db ->
            val user = UUID.randomUUID()
            val id = UUID.randomUUID()
            val space = UUID.randomUUID()
            db.execute("INSERT INTO users VALUES ('$user',42,'person',NULL,NULL,CURRENT_TIMESTAMP)")
            db.execute(
                """
                INSERT INTO connections(id,user_id,kind,client_id,client_name,grant_scope,created_at,expires_at,
                    access_hash,access_expires_at,refresh_hash,manage_global_library)
                VALUES ('$id','$user','AGENT','adc_one','client','COMMENT',CURRENT_TIMESTAMP,'2099-01-01',
                    'sample-access','2000-01-01','sample-refresh',TRUE)
                """.trimIndent(),
            )
            db.execute("INSERT INTO connection_spaces VALUES ('$id','$space')")
            db.execute(
                """
                INSERT INTO authorization_requests(id,client_id,redirect_uri,code_challenge,resource_uri,requested_scope,
                    decision,approver_id,granted_scope,granted_spaces,lifetime_seconds,code_hash,expires_at,manage_global_library)
                VALUES ('$id','adc_one','http://localhost/callback','challenge','https://example.test/mcp','EDIT',
                    'APPROVED','$user','READ','$space',86400,'sample-code','2099-01-01',FALSE)
                """.trimIndent(),
            )
            db.execute(
                """
                INSERT INTO activities(kind, actor_kind, actor_login, target_connection_id, summary, occurred_at)
                VALUES ('connection.issued','HUMAN','person','$id','issued',CURRENT_TIMESTAMP)
                """.trimIndent(),
            )
            db.migrate(target = "37")
            verifySchema(db)
            assertThat(count(db, "connections WHERE id='$id' AND access_hash='sample-access' AND refresh_hash='sample-refresh'")).isOne()
            assertThat(count(db, "agent_accounts WHERE id='$id' AND manage_global_library")).isOne()
            assertThat(count(db, "agent_spaces WHERE account_id='$id' AND space_id='$space' AND grant_scope='COMMENT'")).isOne()
            assertThat(count(db, "activities WHERE target_connection_id='$id'")).isOne()
            assertThat(
                count(
                    db,
                    "authorization_requests WHERE id='$id' AND requested_scope='EDIT' AND decision='APPROVED' " +
                        "AND code_hash='sample-code' AND code_challenge='challenge' AND approver_id='$user' AND lifetime_seconds=86400",
                ),
            ).isOne()
        }
    }

    private fun verifySchema(db: MigratedH2Database) {
        assertThat(count(db, "information_schema.tables WHERE table_name IN ('CONNECTION_SPACES','INITIAL_AGENT_SESSIONS')")).isZero()
        assertThat(count(db, "information_schema.table_constraints WHERE constraint_name='CK_CONNECTIONS_SCOPE'")).isZero()
        assertThat(
            count(
                db,
                "information_schema.columns WHERE table_name IN ('CONNECTIONS','AUTHORIZATION_REQUESTS') " +
                    "AND column_name IN ('GRANT_SCOPE','GRANTED_SCOPE','GRANTED_SPACES','MANAGE_GLOBAL_LIBRARY')",
            ),
        ).isZero()
        assertThat(
            count(db, "information_schema.columns WHERE table_name='AUTHORIZATION_REQUESTS' AND column_name='REQUESTED_SCOPE'"),
        ).isOne()
    }

    private fun count(
        db: MigratedH2Database,
        query: String,
    ): Int =
        db.inTransaction {
            checkNotNull(
                TransactionManager.current().exec("SELECT COUNT(*) FROM $query") { rows ->
                    rows.next()
                    rows.getInt(1)
                },
            )
        }
}
