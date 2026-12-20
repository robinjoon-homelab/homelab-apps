package xyz.robinjoon.agentdocs.access.application.service

import xyz.robinjoon.agentdocs.access.application.model.AccessSettings
import xyz.robinjoon.agentdocs.access.application.model.OAuthException
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.application.model.Caller

// Token issuance rechecks the delegator's current role, just as each authenticated request does.
class TokenPolicy(
    private val access: AgentAccess,
    private val settings: AccessSettings,
) {
    fun caller(connection: Connection): Caller =
        access.resolve(connection) ?: throw OAuthException("invalid_grant", "the agent account is not available")

    fun requireResource(resources: List<String>) {
        if (resources.any { it.trimEnd('/') != settings.resource }) {
            throw OAuthException("invalid_target", "resource must be ${settings.resource}")
        }
    }
}
