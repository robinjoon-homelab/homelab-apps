package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import org.springframework.security.core.Authentication
import xyz.robinjoon.agentdocs.application.model.Caller
import xyz.robinjoon.agentdocs.application.model.CallerScope
import xyz.robinjoon.agentdocs.workspace.application.model.WriteContext
import xyz.robinjoon.agentdocs.workspace.domain.Access
import xyz.robinjoon.agentdocs.workspace.domain.Actor
import xyz.robinjoon.agentdocs.workspace.domain.AgentIdentity
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.SpaceScope
import xyz.robinjoon.agentdocs.workspace.domain.document.ChangeSource
import java.security.Principal

// Read the principal once so the write source and its permissions describe the same caller.
object CallerAccess {
    fun of(principal: Principal?): Access = accessOf(callerOf(principal))

    fun write(
        principal: Principal?,
        operationId: String?,
        summary: String?,
    ): WriteContext {
        val caller = callerOf(principal)
        val source =
            when (caller.agent?.cli) {
                true -> ChangeSource.CLI
                false -> ChangeSource.REST
                null -> ChangeSource.WEB
            }
        return WriteContext(accessOf(caller), source, operationId, summary)
    }

    private fun callerOf(principal: Principal?): Caller =
        (principal as? Authentication)?.principal as? Caller ?: throw UnauthenticatedException()

    private fun accessOf(caller: Caller): Access {
        val agent = caller.agent
        val actor =
            if (agent == null) {
                Actor.human(caller.userId, caller.login)
            } else {
                Actor.agent(caller.userId, caller.login, AgentIdentity(agent.connectionId, agent.clientName))
            }
        val spaces =
            caller.spaces?.let { grants -> SpaceScope.Listed(grants.mapKeys { SpaceId(it.key) }.mapValues { permissionOf(it.value) }) }
                ?: SpaceScope.AllSpaces
        return Access(actor, spaces, permissionOf(caller.scope), agent?.manageGlobalLibrary == true)
    }

    private fun permissionOf(scope: CallerScope): Permission =
        when (scope) {
            CallerScope.READ -> Permission.READ
            CallerScope.COMMENT -> Permission.COMMENT
            CallerScope.EDIT -> Permission.EDIT
            CallerScope.OWNER -> Permission.OWNER
        }
}
