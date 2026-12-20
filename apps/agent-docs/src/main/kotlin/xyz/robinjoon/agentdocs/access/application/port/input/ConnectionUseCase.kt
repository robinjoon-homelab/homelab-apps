package xyz.robinjoon.agentdocs.access.application.port.input

import xyz.robinjoon.agentdocs.access.application.model.IssuedToken
import xyz.robinjoon.agentdocs.access.application.model.ScriptTokenRequest
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionId
import xyz.robinjoon.agentdocs.application.model.Caller
import java.util.UUID

interface ConnectionUseCase {
    // Newest first, revoked ones included.
    fun list(caller: Caller): List<Connection>

    fun issue(
        caller: Caller,
        request: ScriptTokenRequest,
    ): IssuedToken

    fun accounts(caller: Caller): List<AgentAccount>

    fun change(
        caller: Caller,
        id: UUID,
        grant: AccountGrant,
    )

    fun revoke(
        caller: Caller,
        id: ConnectionId,
    ): Connection
}
