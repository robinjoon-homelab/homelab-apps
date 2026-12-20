package xyz.robinjoon.agentdocs.access.application

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.owner
import xyz.robinjoon.agentdocs.access.application.AccessFixtures.space
import xyz.robinjoon.agentdocs.access.application.model.ApprovalRequest
import xyz.robinjoon.agentdocs.access.application.port.output.AgentAccountRepository
import xyz.robinjoon.agentdocs.access.application.service.AgentAccounts
import xyz.robinjoon.agentdocs.access.domain.InvalidAccessException
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.application.model.Caller
import xyz.robinjoon.agentdocs.application.model.CallerScope
import java.util.UUID

class AgentAccountsTest {
    private val repository = mockk<AgentAccountRepository>(relaxUnitFun = true)
    private val accounts = AgentAccounts(repository)
    private val user = UserId(owner.userId)
    private val read = AccountGrant(mapOf(space to ConnectionScope.READ), false)
    private val none = AccountGrant(emptyMap(), false)
    private val existing = AgentAccount(UUID.randomUUID(), user, "Claude", setOf("https://claude.ai/id"), read)

    init {
        every { repository.list(user) } returns listOf(existing)
        every { repository.find(user, any()) } returns null
        every { repository.find(user, "https://claude.ai/id") } returns existing
    }

    @Test
    fun `a new session cannot overwrite the current account or pick a foreign account`() {
        val newGrant = ApprovalRequest(existing.id, AccountGrant(mapOf(space to ConnectionScope.EDIT), true), 90)
        val reuse = ApprovalRequest(existing.id, none, 90)
        accounts.connect(owner, "https://claude.ai/id", "Claude", reuse)
        assertThatThrownBy { accounts.connect(owner, "adc_new", "Claude", ApprovalRequest(null, none, 90)) }
            .isInstanceOf(InvalidAccessException::class.java)
        assertThatThrownBy { accounts.connect(owner, "https://claude.ai/id", "Claude", newGrant) }
            .isInstanceOf(InvalidAccessException::class.java)
        assertThatThrownBy { accounts.connect(owner, "https://claude.ai/other", "Claude", reuse) }
            .isInstanceOf(InvalidAccessException::class.java)
        assertThatThrownBy { accounts.connect(owner, "adc_new", "Claude", reuse.copy(accountId = UUID.randomUUID())) }
            .isInstanceOf(InvalidAccessException::class.java)
    }

    @Test
    fun `only an unbound dynamic registration can use the account selected at approval`() {
        val reuse = ApprovalRequest(existing.id, none, 90)
        accounts.connect(owner, "adc_new", "Client", reuse)
        val bound = AgentAccount(UUID.randomUUID(), user, "Client", setOf("adc_new"), read)
        every { repository.find(user, "adc_new") } returns bound
        assertThatThrownBy { accounts.connect(owner, "adc_new", "Client", reuse) }.isInstanceOf(InvalidAccessException::class.java)
        assertThatThrownBy { accounts.connect(owner, "adc_new", "Client", ApprovalRequest(null, read, 90)) }
            .isInstanceOf(InvalidAccessException::class.java)
        assertThat(accounts.list(owner).single().grant).isEqualTo(read)
    }

    @Test
    fun `members can only grant their current spaces and never library management`() {
        val member = Caller(owner.userId, owner.login, false, null, mapOf(space to CallerScope.COMMENT), CallerScope.COMMENT)
        assertThat(accounts.list(member).single().grant).isEqualTo(read)
        for (invalid in listOf(
            AccountGrant(mapOf(space to ConnectionScope.EDIT), false),
            AccountGrant(mapOf(UUID.randomUUID() to ConnectionScope.READ), false),
            AccountGrant(emptyMap(), true),
        )) {
            assertThatThrownBy { accounts.replace(member, existing.id, invalid) }.isInstanceOf(InvalidAccessException::class.java)
            assertThatThrownBy { accounts.connect(member, "adc_new", "Claude", ApprovalRequest(null, invalid, 30)) }
                .isInstanceOf(InvalidAccessException::class.java)
        }
        assertThatThrownBy { accounts.replace(member, UUID.randomUUID(), read) }.isInstanceOf(InvalidAccessException::class.java)
    }
}
