package xyz.robinjoon.agentdocs.access.domain.account

import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.domain.AggregateRoot
import java.util.Collections
import java.util.UUID

@AggregateRoot
class AgentAccount(
    val id: UUID,
    val user: UserId,
    val name: String,
    clients: Set<String>,
    val grant: AccountGrant,
) {
    val clients: Set<String> = Collections.unmodifiableSet(LinkedHashSet(clients))
}
