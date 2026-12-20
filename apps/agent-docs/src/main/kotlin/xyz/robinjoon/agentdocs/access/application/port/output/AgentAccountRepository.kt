package xyz.robinjoon.agentdocs.access.application.port.output

import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.user.UserId

interface AgentAccountRepository {
    fun list(user: UserId): List<AgentAccount>

    fun find(
        user: UserId,
        key: String,
    ): AgentAccount?

    fun lock(user: UserId)

    fun add(account: AgentAccount)

    fun save(
        account: AgentAccount,
        grant: AccountGrant,
    )

    fun attach(
        target: AgentAccount,
        client: String,
    )
}
