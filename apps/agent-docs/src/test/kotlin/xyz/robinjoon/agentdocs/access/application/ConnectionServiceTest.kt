package xyz.robinjoon.agentdocs.access.application

import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.agentCaller
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.clock
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.connection
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.now
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.owner
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.space
import xyz.robinjoon.agentdocs.access.application.model.ScriptTokenRequest
import xyz.robinjoon.agentdocs.access.application.port.input.ConnectionNotFoundException
import xyz.robinjoon.agentdocs.access.application.port.input.OwnerOnlyException
import xyz.robinjoon.agentdocs.access.application.port.output.AgentAccountRepository
import xyz.robinjoon.agentdocs.access.application.port.output.ConnectionRepository
import xyz.robinjoon.agentdocs.access.application.port.output.SecretSource
import xyz.robinjoon.agentdocs.access.application.service.AccessJournal
import xyz.robinjoon.agentdocs.access.application.service.AgentAccounts
import xyz.robinjoon.agentdocs.access.application.service.ConnectionService
import xyz.robinjoon.agentdocs.access.domain.InvalidAccessException
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionId
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionKind
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.application.port.output.ActivityReporter
import java.time.Duration
import java.util.UUID

class ConnectionServiceTest {
    private val connections = mockk<ConnectionRepository>()
    private val secrets = mockk<SecretSource>()
    private val activity = mockk<ActivityReporter>()
    private val accounts = mockk<AgentAccountRepository>(relaxUnitFun = true)
    private val service = ConnectionService(connections, secrets, AccessJournal(activity, clock), AgentAccounts(accounts))

    init {
        every { accounts.find(any(), any()) } returns null
        every { activity.record(any()) } just runs
    }

    @Test
    fun `a script token is shown once and stored only as its hash for the whole lifetime`() {
        every { secrets.next() } returns "secret"
        every { connections.add(any()) } answers { firstArg() }

        val issued =
            service.issue(
                owner,
                ScriptTokenRequest(" backup script ", AccountGrant(mapOf(space to ConnectionScope.READ), false), 30),
            )

        assertThat(issued.token).isEqualTo("adt_s_secret")
        assertThat(issued.connection.credentials.accessHash).isEqualTo(TokenHash.of("adt_s_secret"))
        assertThat(issued.connection.credentials.refreshHash).isNull()
        assertThat(issued.connection.credentials.accessExpiresAt).isEqualTo(now.plus(Duration.ofDays(30)))
        assertThat(issued.connection.owner.kind).isEqualTo(ConnectionKind.SCRIPT)
        assertThat(issued.connection.owner.client.name).isEqualTo("backup script")
    }

    @Test
    fun `only a person manages connections, never an agent`() {
        assertThatThrownBy { service.list(agentCaller) }.isInstanceOf(OwnerOnlyException::class.java)
        assertThatThrownBy {
            service.issue(agentCaller, ScriptTokenRequest("x", AccountGrant(emptyMap(), false), 1))
        }.isInstanceOf(OwnerOnlyException::class.java)
    }

    @Test
    fun `revoking twice keeps the first revocation and narrowing replaces the grant`() {
        val active = connection("adt_a_t", "adt_r_t")
        every { connections.findByIdForUpdate(active.id) } returns active
        every { connections.update(any()) } answers { firstArg() }

        val revoked = service.revoke(owner, active.id)
        every { connections.findByIdForUpdate(active.id) } returns revoked
        val again = service.revoke(owner, active.id)
        val account =
            xyz.robinjoon.agentdocs.access.domain.account.AgentAccount(
                active.id.value,
                active.owner.userId,
                "Claude",
                setOf("client"),
                AccountGrant(
                    mapOf(space to ConnectionScope.EDIT),
                    false,
                ),
            )
        every { accounts.list(active.owner.userId) } returns listOf(account)
        val saved = io.mockk.slot<AccountGrant>()
        every { accounts.save(account, capture(saved)) } just runs
        service.change(owner, account.id, AccountGrant(emptyMap(), false))

        assertThat(revoked.term.revokedAt).isEqualTo(now)
        assertThat(again).isEqualTo(revoked)
        assertThat(saved.captured.spaces).isEmpty()
        assertThat(saved.captured.manageGlobalLibrary).isFalse()
    }

    @Test
    fun `an unknown connection and a lifetime outside a year are refused`() {
        val missing = ConnectionId(UUID.randomUUID())
        every { connections.findByIdForUpdate(missing) } returns null

        assertThatThrownBy { service.revoke(owner, missing) }.isInstanceOf(ConnectionNotFoundException::class.java)
        assertThatThrownBy { service.issue(owner, ScriptTokenRequest("x", AccountGrant(emptyMap(), false), 366)) }
            .isInstanceOf(InvalidAccessException::class.java)
            .hasMessage("a connection lasts 1 to 365 days")
    }
}
