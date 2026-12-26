package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.util.UUID

class ExposedAgentAccountRepositoryTest {
    private val user = UserId(UUID.randomUUID())
    private val other = UserId(UUID.randomUUID())
    private val plan = UUID.randomUUID()
    private val dev = UUID.randomUUID()
    private val accounts = ExposedAgentAccountRepository()

    @Test
    fun `four sessions become two independent accounts and expired access still contributes when refreshable`() {
        MigratedH2Database("36").use { db ->
            users(db)
            db.session("claude", plan, "EDIT", Options(true))
            db.session("claude", dev, "READ")
            db.session("codex", dev, "COMMENT")
            db.session("codex", dev, "READ")
            db.session("codex", plan, "EDIT", Options(true, expired = true))
            db.session("claude", dev, "EDIT", Options(revoked = true))
            db.session("codex", plan, "EDIT", Options(true, owner = other))
            db.migrate()
            db.inTransaction {
                val list = accounts.list(user)
                assertThat(list).hasSize(2)
                val claude = list.single { "claude" in it.clients }
                val codex = list.single { "codex" in it.clients }
                assertThat(claude.grant).isEqualTo(AccountGrant(mapOf(plan to ConnectionScope.EDIT, dev to ConnectionScope.READ)))
                assertThat(codex.grant).isEqualTo(AccountGrant(mapOf(dev to ConnectionScope.COMMENT)))
                accounts.save(claude, AccountGrant(emptyMap()))
                assertThat(accounts.find(user, "claude")?.grant?.isEmpty()).isTrue()
                assertThat(accounts.find(user, "codex")?.grant).isEqualTo(codex.grant)
                // 없어진 전역 라이브러리 권한은 공간 권한을 바꿔도 저장된 값 그대로 남는다.
                assertThat(libraryOf(claude.id)).isTrue()
                assertThat(libraryOf(codex.id)).isFalse()
            }
        }
    }

    @Test
    fun `a newly approved registration shares its selected account without changing another registration`() {
        MigratedH2Database("36").use { db ->
            users(db)
            db.session("adc_one", plan, "EDIT", Options(true))
            db.session("adc_two", dev, "READ")
            db.migrate()
            db.inTransaction {
                accounts.lock(user)
                val first = accounts.list(user).single { "adc_one" in it.clients }
                val second = accounts.list(user).single { "adc_two" in it.clients }
                accounts.attach(second, "adc_three")
                assertThat(accounts.list(user)).hasSize(2)
                assertThat(accounts.find(user, "adc_three")?.grant).isEqualTo(second.grant)
                assertThat(accounts.find(user, "adc_one")?.grant).isEqualTo(first.grant)
                assertThat(accounts.find(other, "adc_one")).isNull()
            }
        }
    }

    @Test
    fun `new accounts round trip without borrowing a matching name or a foreign client key`() {
        MigratedH2Database().use { db ->
            users(db)
            db.inTransaction {
                val grant = AccountGrant(mapOf(dev to ConnectionScope.COMMENT))
                val id = UUID.randomUUID()
                accounts.add(AgentAccount(id, user, "Claude", setOf("script:$id"), grant))
                assertThat(accounts.find(user, "script:$id")?.grant).isEqualTo(grant)
                assertThat(libraryOf(id)).isFalse()
                assertThat(accounts.find(other, "script:$id")).isNull()
                assertThat(accounts.find(user, "Claude")).isNull()
            }
        }
    }

    @Test
    fun `scripts with identical names keep distinct accounts and historical credentials`() {
        MigratedH2Database("36").use { db ->
            users(db)
            db.session("one", plan, "EDIT")
            db.session("two", dev, "READ")
            db.execute("UPDATE connections SET kind='SCRIPT', client_id=NULL, access_expires_at=expires_at, refresh_hash=NULL")
            db.migrate()
            db.inTransaction {
                val scripts = accounts.list(user)
                assertThat(scripts).hasSize(2)
                assertThat(scripts.map { it.grant.spaces }).containsExactlyInAnyOrder(
                    mapOf(plan to ConnectionScope.EDIT),
                    mapOf(dev to ConnectionScope.READ),
                )
                for (script in scripts) {
                    assertThat(script.clients.single()).isEqualTo("script:${script.id}")
                    val row = ConnectionsTable.selectAll().where { ConnectionsTable.id eq script.id }.single()
                    assertThat(row[ConnectionsTable.accessHash]).isEqualTo(script.id.toString())
                }
            }
        }
    }

    private fun libraryOf(account: UUID): Boolean =
        AgentAccountsTable.selectAll().where { AgentAccountsTable.id eq account }.single()[AgentAccountsTable.library]

    private fun users(db: MigratedH2Database) {
        db.execute(
            "INSERT INTO users VALUES ('${user.value}',1,'one',NULL,NULL,CURRENT_TIMESTAMP),('${other.value}',2,'two',NULL,NULL,CURRENT_TIMESTAMP)",
        )
    }

    private inner class Options(
        val library: Boolean = false,
        val expired: Boolean = false,
        val revoked: Boolean = false,
        val owner: UserId = user,
    )

    private fun MigratedH2Database.session(
        key: String,
        space: UUID,
        scope: String,
        options: Options = Options(),
    ) {
        val library = options.library
        val owner = options.owner
        val id = UUID.randomUUID()
        val end = if (options.expired) "2000-01-01" else "2099-01-01"
        val stopped = if (options.revoked) "CURRENT_TIMESTAMP" else "NULL"
        execute(
            """
            INSERT INTO connections(id,user_id,kind,client_id,client_name,grant_scope,created_at,expires_at,revoked_at,
            access_hash,access_expires_at,refresh_hash,manage_global_library)
            VALUES ('$id','${owner.value}','AGENT','$key','same','$scope',CURRENT_TIMESTAMP,'$end',$stopped,'$id','2000-01-01','$id',$library)
            """.trimIndent(),
        )
        execute("INSERT INTO connection_spaces VALUES ('$id','$space')")
    }
}
