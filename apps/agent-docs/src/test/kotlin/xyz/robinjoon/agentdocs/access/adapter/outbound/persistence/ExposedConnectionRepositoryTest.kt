package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.connection.ClientRef
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionId
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionKind
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionOwner
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionState
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionTerm
import xyz.robinjoon.agentdocs.access.domain.connection.Credentials
import xyz.robinjoon.agentdocs.access.domain.connection.Grant
import xyz.robinjoon.agentdocs.access.domain.user.GitHubAccount
import xyz.robinjoon.agentdocs.access.domain.user.User
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.access.domain.user.UserProfile
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.time.Duration
import java.time.Instant
import java.util.UUID

class ExposedConnectionRepositoryTest {
    private val database = MigratedH2Database()
    private val connections = ExposedConnectionRepository()
    private val at = Instant.parse("2026-10-18T09:00:00.123456Z")
    private val user =
        User.register(
            UserId(UUID.randomUUID()),
            GitHubAccount(42, "robinjoon"),
            UserProfile("Robin", "https://avatars.example/42"),
            at,
        )

    @AfterEach
    fun closeDatabase() = database.close()

    @Test
    fun `a connection round trips with its spaces and is found by either token hash`() {
        database.inTransaction { insertUser(user) }
        val connection = connection()
        database.inTransaction { connections.add(connection) }

        assertThat(database.inTransaction { connections.findByAccessHash(TokenHash.of("access")) }).isEqualTo(connection)
        assertThat(database.inTransaction { connections.findByRefreshHashForUpdate(TokenHash.of("refresh")) }?.id).isEqualTo(connection.id)
        val narrowed = database.inTransaction { connections.update(connection.regrant(Grant.of(emptySet(), ConnectionScope.READ))) }
        assertThat(narrowed.grant.spaces).isEmpty()
        assertThat(database.inTransaction { connections.findByUser(user.id) }).containsExactly(narrowed)
    }

    private fun connection(): Connection {
        val owner =
            ConnectionOwner(
                user.id,
                ConnectionKind.AGENT,
                ClientRef("https://claude.ai/oauth/claude-code-client-metadata", "Claude Code", "claude.ai"),
            )
        val term = ConnectionTerm(at, at.plus(Duration.ofDays(90)), null, null)
        val credentials = Credentials(TokenHash.of("access"), at.plus(Duration.ofHours(1)), TokenHash.of("refresh"))
        return Connection.issue(
            ConnectionId(UUID.randomUUID()),
            owner,
            Grant.of(setOf(UUID.randomUUID(), UUID.randomUUID()), ConnectionScope.COMMENT),
            ConnectionState(term, credentials),
        )
    }
}
