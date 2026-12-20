package xyz.robinjoon.agentdocs.access.application

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.clock
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.connection
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.now
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.ownerId
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.space
import xyz.robinjoon.agentdocs.access.application.port.output.AgentAccountRepository
import xyz.robinjoon.agentdocs.access.application.port.output.ConnectionRepository
import xyz.robinjoon.agentdocs.access.application.port.output.SpaceMembershipRepository
import xyz.robinjoon.agentdocs.access.application.port.output.UserRepository
import xyz.robinjoon.agentdocs.access.application.service.AgentAccess
import xyz.robinjoon.agentdocs.access.application.service.CallerService
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionId
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.access.domain.user.Allowlist
import xyz.robinjoon.agentdocs.access.domain.user.GitHubAccount
import xyz.robinjoon.agentdocs.access.domain.user.User
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.access.domain.user.UserProfile
import xyz.robinjoon.agentdocs.application.model.Caller
import xyz.robinjoon.agentdocs.application.model.CallerScope
import xyz.robinjoon.agentdocs.application.model.UploadToken
import java.util.UUID

class CallerServiceTest {
    private val connections = mockk<ConnectionRepository>()
    private val accounts = mockk<AgentAccountRepository>()
    private val memberships = mockk<SpaceMembershipRepository>()
    private val users = mockk<UserRepository>()

    private fun access(allowlist: Allowlist) = AgentAccess(accounts, users, memberships, allowlist)

    private fun account(grant: AccountGrant) =
        AgentAccount(UUID.randomUUID(), UserId(ownerId), "Claude", setOf(AccessFixtures.CLAUDE_CODE), grant)

    init {
        every { accounts.find(UserId(ownerId), any()) } returns account(AccountGrant(mapOf(space to ConnectionScope.EDIT), false))
        every { memberships.findActiveByMember(UserId(ownerId)) } returns emptyList()
    }

    private val service = CallerService(connections, access(Allowlist("robinjoon", emptySet())), clock)
    private val user = User.restore(UserId(ownerId), GitHubAccount(42, "robinjoon"), UserProfile(null, null), now)

    @Test
    fun `CLI source requires exact configured client id rather than a self declared name`() {
        val existing = connection("adt_a_cli", null)
        val id = "https://docs.example.com/oauth/clients/adocs"
        val owner =
            existing.owner.copy(
                client =
                    xyz.robinjoon.agentdocs.access.domain.connection
                        .ClientRef(id, "adocs", "docs.example.com"),
            )
        val cli =
            Connection.restore(existing.id, owner, existing.state)
        every { connections.findByAccessHash(TokenHash.of("adt_a_cli")) } returns cli
        every { users.findById(UserId(ownerId)) } returns user
        every { connections.recordUse(any(), any()) } returns Unit
        val configured = CallerService(connections, access(Allowlist("robinjoon", emptySet())), clock, id)
        val foreign =
            CallerService(connections, access(Allowlist("robinjoon", emptySet())), clock, "https://other.example/oauth/clients/adocs")
        assertThat(configured.callerFor("adt_a_cli")?.agent?.cli).isTrue()
        assertThat(foreign.callerFor("adt_a_cli")?.agent?.cli).isFalse()
    }

    @Test
    fun `access script and upload respect current membership after demotion or removal`() {
        val active = connection("adt_a_token", "adt_r_token")
        every { connections.findByAccessHash(TokenHash.of("adt_a_token")) } returns active
        every { connections.findByAccessHash(TokenHash.of("adt_s_token")) } returns active
        every { connections.findById(active.id) } returns active
        every { users.findById(UserId(ownerId)) } returns user
        val removed = CallerService(connections, access(Allowlist("new-owner", emptySet())), clock)
        val demoted = CallerService(connections, access(Allowlist("new-owner", setOf("robinjoon"))), clock)

        every { connections.recordUse(any(), any()) } returns Unit
        assertThat(demoted.callerFor("adt_a_token")?.spaces).isEmpty()
        val joined =
            AccessFixtures.membership(
                space,
                "robinjoon",
                xyz.robinjoon.agentdocs.access.domain.membership.SpaceRole.COMMENTER,
                ownerId,
            )
        every { memberships.findActiveByMember(UserId(ownerId)) } returns listOf(joined)
        assertThat(demoted.callerFor("adt_s_token")?.spaces).isEqualTo(mapOf(space to CallerScope.COMMENT))
        assertThat(demoted.callerForUpload(UploadToken.of(active.id.value, "secret"))?.scope).isEqualTo(CallerScope.COMMENT)
        every { memberships.findActiveByMember(UserId(ownerId)) } returns emptyList()
        assertThat(removed.callerFor("adt_a_token")).isNull()
        assertThat(removed.callerFor("adt_s_token")).isNull()
        assertThat(removed.callerForUpload(UploadToken.of(active.id.value, "secret"))).isNull()
    }

    @Test
    fun `a valid token resolves to the agent, named with its client host, with exactly its granted spaces and scope`() {
        val active = connection("adt_a_token", null)
        every { connections.findByAccessHash(TokenHash.of("adt_a_token")) } returns active
        every { users.findById(UserId(ownerId)) } returns user
        every { connections.recordUse(any(), any()) } returns Unit

        val caller = requireNotNull(service.callerFor("adt_a_token"))

        assertThat(caller.agent?.connectionId).isEqualTo(active.id.value)
        assertThat(caller.agent?.clientName).isEqualTo("Claude Code (claude.ai)")
        assertThat(caller.spaces).containsExactlyEntriesOf(mapOf(space to CallerScope.EDIT))
        assertThat(caller.scope).isEqualTo(CallerScope.EDIT)
        assertThat(caller.owner).isFalse()
    }

    @Test
    fun `an unknown, foreign, or revoked token resolves to nobody`() {
        val revoked = requireNotNull(connection("adt_a_revoked", null).revoke(now.minusSeconds(1)))
        every { connections.findByAccessHash(TokenHash.of("adt_a_unknown")) } returns null
        every { connections.findByAccessHash(TokenHash.of("adt_a_revoked")) } returns revoked

        assertThat(service.callerFor("adt_a_unknown")).isNull()
        assertThat(service.callerFor("adt_a_revoked")).isNull()
        assertThat(service.callerFor("ghp_github_token")).isNull()
    }

    @Test
    fun `an upload token acts for its connection as it is now`() {
        val active = connection("adt_a_token", null)
        every { connections.findById(active.id) } returns active
        every { users.findById(UserId(ownerId)) } returns user

        val caller = requireNotNull(service.callerForUpload(UploadToken.of(active.id.value, "secret")))

        assertThat(caller.agent?.connectionId).isEqualTo(active.id.value)
        assertThat(caller.spaces).containsExactlyEntriesOf(mapOf(space to CallerScope.EDIT))
        assertThat(caller.scope).isEqualTo(CallerScope.EDIT)
    }

    @Test
    fun `both token types pick up a reduced grant and revocation on the next request`() {
        val token = "adt_a_agent"
        val active = connection(token, null)
        val upload = UploadToken.of(active.id.value, "secret")
        val revoked = requireNotNull(active.revoke(now))
        every { users.findById(UserId(ownerId)) } returns user
        every { connections.recordUse(any(), any()) } returns Unit

        fun currentCaller(current: Connection): Caller? {
            every { connections.findByAccessHash(TokenHash.of(token)) } returns current
            every { connections.findById(active.id) } returns current
            val caller = service.callerFor(token)
            assertThat(service.callerForUpload(upload)).isEqualTo(caller)
            return caller
        }

        val initialGrant = AccountGrant(mapOf(space to ConnectionScope.EDIT, AccessFixtures.otherSpace to ConnectionScope.EDIT), true)
        every { accounts.find(UserId(ownerId), any()) } returns account(initialGrant)
        val initial = requireNotNull(currentCaller(active))
        assertThat(initial.agent?.manageGlobalLibrary).isTrue()
        assertThat(initial.spaces).containsOnlyKeys(space, AccessFixtures.otherSpace)
        assertThat(initial.scope).isEqualTo(CallerScope.EDIT)
        every { accounts.find(UserId(ownerId), any()) } returns account(AccountGrant(mapOf(space to ConnectionScope.COMMENT), false))
        val reduced = requireNotNull(currentCaller(active))
        assertThat(reduced.agent?.manageGlobalLibrary).isFalse()
        assertThat(reduced.spaces).containsExactlyEntriesOf(mapOf(space to CallerScope.COMMENT))
        assertThat(reduced.scope).isEqualTo(CallerScope.COMMENT)
        assertThat(currentCaller(revoked)).isNull()
    }

    @Test
    fun `an upload token of an ended or unknown connection, or something else entirely, acts for nobody`() {
        val revoked = requireNotNull(connection("adt_a_revoked", null).revoke(now.minusSeconds(1)))
        val unknown = UUID.randomUUID()
        every { connections.findById(revoked.id) } returns revoked
        every { connections.findById(ConnectionId(unknown)) } returns null

        assertThat(service.callerForUpload(UploadToken.of(revoked.id.value, "secret"))).isNull()
        assertThat(service.callerForUpload(UploadToken.of(unknown, "secret"))).isNull()
        assertThat(service.callerForUpload("adt_a_token")).isNull()
    }

    @Test
    fun `Claude and Codex have two sessions each and narrowing only changes Claude on both sessions`() {
        val claude = AccessFixtures.CLAUDE_CODE
        val codex = "https://chatgpt.com/codex"
        val clients = listOf(claude, claude, codex, codex)
        val sessions =
            clients.mapIndexed { index, key ->
                val c = connection("adt_a_$index", null)
                val owner = c.owner.copy(client = c.owner.client.copy(clientId = key))
                val session = Connection.restore(c.id, owner, c.state)
                every { connections.findByAccessHash(session.credentials.accessHash) } returns session
                session
            }
        every { users.findById(UserId(ownerId)) } returns user
        every { connections.recordUse(any(), any()) } returns Unit
        val mixed = mapOf(space to ConnectionScope.EDIT, AccessFixtures.otherSpace to ConnectionScope.READ)
        every { accounts.find(UserId(ownerId), claude) } returns
            AgentAccount(UUID.randomUUID(), UserId(ownerId), "Claude", setOf(claude), AccountGrant(mixed, true))
        every { accounts.find(UserId(ownerId), codex) } returns account(AccountGrant(mapOf(space to ConnectionScope.COMMENT), false))

        fun callers() = sessions.indices.map { requireNotNull(service.callerFor("adt_a_$it")) }
        val before = callers()
        assertThat(before.map { it.agent?.connectionId }).isEqualTo(sessions.map { it.id.value })
        assertThat(before.take(2).map { it.spaces }).containsOnly(
            mapOf(
                space to CallerScope.EDIT,
                AccessFixtures.otherSpace to CallerScope.READ,
            ),
        )
        assertThat(before.drop(2).map { it.spaces }).containsOnly(mapOf(space to CallerScope.COMMENT))
        every { accounts.find(UserId(ownerId), claude) } returns account(AccountGrant(mapOf(space to ConnectionScope.READ), false))
        val after = callers()
        assertThat(after.take(2).map { it.spaces }).containsOnly(mapOf(space to CallerScope.READ))
        assertThat(after.drop(2)).isEqualTo(before.drop(2))
    }

    @Test
    fun `an upload token opens nothing but the upload`() {
        assertThat(service.callerFor(UploadToken.of(UUID.randomUUID(), "secret"))).isNull()
    }
}
