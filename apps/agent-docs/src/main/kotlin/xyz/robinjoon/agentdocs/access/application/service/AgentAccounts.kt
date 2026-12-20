package xyz.robinjoon.agentdocs.access.application.service

import xyz.robinjoon.agentdocs.access.application.model.ApprovalRequest
import xyz.robinjoon.agentdocs.access.application.port.output.AgentAccountRepository
import xyz.robinjoon.agentdocs.access.domain.InvalidAccessException
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.application.model.Caller
import java.util.UUID

class AgentAccounts(
    private val accounts: AgentAccountRepository,
) {
    fun list(caller: Caller): List<AgentAccount> =
        accounts.list(UserId(caller.userId)).map {
            AgentAccount(it.id, it.user, it.name, it.clients, effective(caller, it.grant))
        }

    fun effective(
        caller: Caller,
        grant: AccountGrant,
    ): AccountGrant {
        val spaces = caller.spaces ?: return grant
        return grant.limitedTo(spaces.mapValues { ConnectionScope.valueOf(it.value.name) })
    }

    fun connect(
        caller: Caller,
        key: String,
        name: String,
        request: ApprovalRequest,
    ) {
        val target = request.accountId
        val grant = request.grant
        val user = UserId(caller.userId)
        accounts.lock(user)
        val existing = accounts.find(user, key)
        if (existing != null) {
            if (!grant.isEmpty() || target != existing.id) throw InvalidAccessException("review the existing agent account")
        } else if (target != null) {
            if (!grant.isEmpty() || !key.startsWith("adc_")) throw InvalidAccessException("only new dynamic registrations may join")
            accounts.attach(destination(user, target), key)
        } else {
            create(caller, key, name, grant)
        }
    }

    private fun create(
        caller: Caller,
        key: String,
        name: String,
        grant: AccountGrant,
    ) {
        if (grant.spaces.isEmpty()) throw InvalidAccessException("select at least one space")
        validate(caller, grant)
        accounts.add(AgentAccount(UUID.randomUUID(), UserId(caller.userId), name, setOf(key), grant))
    }

    fun replace(
        caller: Caller,
        id: UUID,
        grant: AccountGrant,
    ) {
        val user = UserId(caller.userId)
        accounts.lock(user)
        validate(caller, grant)
        accounts.save(owned(user, id), grant)
    }

    private fun destination(
        user: UserId,
        id: UUID,
    ): AgentAccount =
        owned(user, id).takeUnless { account -> account.clients.any { it.startsWith("script:") } }
            ?: throw InvalidAccessException("script accounts are independent")

    private fun owned(
        user: UserId,
        id: UUID,
    ): AgentAccount = accounts.list(user).singleOrNull { it.id == id } ?: throw InvalidAccessException("unknown agent account")

    private fun validate(
        caller: Caller,
        grant: AccountGrant,
    ) {
        val allowed = effective(caller, grant)
        if (allowed != grant) {
            throw InvalidAccessException("agent access exceeds your permissions")
        }
    }
}
