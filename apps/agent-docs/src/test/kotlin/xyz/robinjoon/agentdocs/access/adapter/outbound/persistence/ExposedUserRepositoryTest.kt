package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.user.GitHubAccount
import xyz.robinjoon.agentdocs.access.domain.user.User
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.access.domain.user.UserProfile
import xyz.robinjoon.agentdocs.support.persistence.MigratedH2Database
import java.time.Instant
import java.util.UUID

class ExposedUserRepositoryTest {
    private val database = MigratedH2Database()
    private val users = ExposedUserRepository()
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
    fun `a user is found by GitHub id and keeps a renamed login`() {
        database.inTransaction { users.add(user) }
        database.inTransaction { users.update(user.signedIn(GitHubAccount(42, "robin-joon"), user.profile, at.plusSeconds(1))) }

        assertThat(database.inTransaction { users.findByGithubId(42) }?.account?.login).isEqualTo("robin-joon")
        assertThat(database.inTransaction { users.findByGithubId(7) }).isNull()
        val owner = user.signedIn(GitHubAccount(42, "Owner"), user.profile, at.plusSeconds(2))
        database.inTransaction { users.update(owner) }
        assertThat(database.inTransaction { users.findByLogin("OWNER") }).isEqualTo(owner)
    }
}
