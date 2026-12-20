package xyz.robinjoon.agentdocs.access.application.service

import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.access.domain.membership.SpaceMembership
import xyz.robinjoon.agentdocs.access.domain.membership.SpaceRole
import xyz.robinjoon.agentdocs.access.domain.user.User
import xyz.robinjoon.agentdocs.access.domain.user.UserRole
import xyz.robinjoon.agentdocs.application.model.Caller
import xyz.robinjoon.agentdocs.application.model.CallerAgent
import xyz.robinjoon.agentdocs.application.model.CallerScope

internal object Callers {
    // A member sees exactly the spaces of its joined memberships, each with its role; a pending invitation grants
    // nothing. The ceiling is the highest role, so it never reaches OWNER. A member of the members setting with no
    // membership sees nothing, as before invitations existed.
    fun person(
        user: User,
        role: UserRole,
        memberships: List<SpaceMembership> = emptyList(),
    ): Caller {
        if (role == UserRole.OWNER) return Caller(user.id.value, user.account.login, true, null, null, CallerScope.OWNER)
        val grants = memberships.filter(SpaceMembership::isActive).associate { it.spaceId to scopeOf(it.role) }
        return Caller(user.id.value, user.account.login, false, null, grants, grants.values.maxOrNull() ?: CallerScope.READ)
    }

    fun agent(
        connection: Connection,
        login: String,
        grant: AccountGrant,
        cliClientId: String? = null,
    ): Caller {
        val spaces = grant.spaces.mapValues { CallerScope.valueOf(it.value.name) }
        val scope = spaces.values.maxOrNull() ?: CallerScope.READ
        // A client's own name is self-declared and anyone can claim it, so records show it with the client_id host when
        // there is one: "Claude Code (claude.ai)".
        val client = connection.owner.client
        val label = client.host?.let { "${client.name} ($it)" } ?: client.name
        val agent =
            CallerAgent(
                connection.id.value,
                label.take(MAX_LABEL_LENGTH),
                cliClientId != null && client.clientId == cliClientId,
                grant.manageGlobalLibrary,
            )
        return Caller(connection.owner.userId.value, login, false, agent, spaces, scope)
    }

    private fun scopeOf(role: SpaceRole): CallerScope =
        when (role) {
            SpaceRole.EDITOR -> CallerScope.EDIT
            SpaceRole.COMMENTER -> CallerScope.COMMENT
        }

    // The width of the actor client name columns.
    private const val MAX_LABEL_LENGTH = 200
}
