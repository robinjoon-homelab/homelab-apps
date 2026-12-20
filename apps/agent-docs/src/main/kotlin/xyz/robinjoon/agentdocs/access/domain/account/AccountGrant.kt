package xyz.robinjoon.agentdocs.access.domain.account

import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import java.util.Collections
import java.util.UUID

class AccountGrant(
    spaces: Map<UUID, ConnectionScope>,
    val manageGlobalLibrary: Boolean,
) {
    val spaces: Map<UUID, ConnectionScope> = Collections.unmodifiableMap(LinkedHashMap(spaces))

    fun limitedTo(ceiling: Map<UUID, ConnectionScope>): AccountGrant {
        val allowed = spaces.filterKeys(ceiling::containsKey).mapValues { (space, scope) -> minOf(scope, ceiling.getValue(space)) }
        return AccountGrant(allowed, false)
    }

    override fun equals(other: Any?): Boolean =
        other is AccountGrant && spaces == other.spaces && manageGlobalLibrary == other.manageGlobalLibrary

    override fun hashCode(): Int = 31 * spaces.hashCode() + manageGlobalLibrary.hashCode()

    fun isEmpty(): Boolean = spaces.isEmpty() && !manageGlobalLibrary
}
