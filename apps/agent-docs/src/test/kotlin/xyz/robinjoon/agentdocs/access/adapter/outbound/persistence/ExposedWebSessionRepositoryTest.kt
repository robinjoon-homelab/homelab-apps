package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.session.WebSession
import xyz.robinjoon.agentdocs.access.domain.session.WebSessionId
import xyz.robinjoon.agentdocs.access.domain.user.GitHubAccount
import xyz.robinjoon.agentdocs.access.domain.user.User
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.access.domain.user.UserProfile
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.time.Duration
import java.time.Instant
import java.util.UUID

class ExposedWebSessionRepositoryTest {
    private val database = MigratedH2Database()
    private val sessions = ExposedWebSessionRepository()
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
    fun `a web sign-in is found by its token hash, keeps its latest use, and is gone once ended or unused`() {
        database.inTransaction { insertUser(user) }
        val kept = WebSession.start(WebSessionId(UUID.randomUUID()), user.id, TokenHash.of("adt_w_kept"), at)
        val ended = WebSession.start(WebSessionId(UUID.randomUUID()), user.id, TokenHash.of("adt_w_ended"), at)
        val unused = WebSession.start(WebSessionId(UUID.randomUUID()), user.id, TokenHash.of("adt_w_unused"), at.minus(Duration.ofDays(31)))
        database.inTransaction { listOf(kept, ended, unused).forEach(sessions::add) }

        val renewed = requireNotNull(kept.used(at.plus(Duration.ofDays(2))))
        database.inTransaction { sessions.update(renewed) }
        database.inTransaction { sessions.deleteByTokenHash(TokenHash.of("adt_w_ended")) }
        database.inTransaction { sessions.deleteUnusedBefore(at.minus(Duration.ofDays(30))) }

        assertThat(database.inTransaction { sessions.findByTokenHash(TokenHash.of("adt_w_kept")) }).isEqualTo(renewed)
        assertThat(database.inTransaction { sessions.findByTokenHash(TokenHash.of("adt_w_ended")) }).isNull()
        assertThat(database.inTransaction { sessions.findByTokenHash(TokenHash.of("adt_w_unused")) }).isNull()
    }
}
