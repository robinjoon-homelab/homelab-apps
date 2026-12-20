package xyz.robinjoon.agentdocs.access.application.service

import xyz.robinjoon.agentdocs.access.application.port.output.AgentAccountRepository
import xyz.robinjoon.agentdocs.access.application.port.output.SpaceMembershipRepository
import xyz.robinjoon.agentdocs.access.application.port.output.UserRepository
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.access.domain.user.Allowlist
import xyz.robinjoon.agentdocs.access.domain.user.UserRole
import xyz.robinjoon.agentdocs.application.model.Caller

class AgentAccess(
    private val accounts: AgentAccountRepository,
    private val users: UserRepository,
    private val memberships: SpaceMembershipRepository,
    private val allowlist: Allowlist,
) {
    fun resolve(
        connection: Connection,
        cliClientId: String? = null,
    ): Caller? {
        val id = connection.owner.userId
        val user = users.findById(id) ?: return null
        val role = allowlist.roleOf(user.account.login)
        val joined = if (role == UserRole.OWNER) emptyList() else memberships.findActiveByMember(id)
        if (role == null && joined.isEmpty()) return null
        val person = Callers.person(user, role ?: UserRole.MEMBER, joined)
        val key = connection.owner.client.clientId ?: "script:${connection.id.value}"
        val account = accounts.find(id, key) ?: return null
        val grant = AgentAccounts(accounts).effective(person, account.grant)
        return Callers.agent(connection, user.account.login, grant, cliClientId)
    }
}
