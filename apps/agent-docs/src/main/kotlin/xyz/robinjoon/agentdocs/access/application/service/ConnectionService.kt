package xyz.robinjoon.agentdocs.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.agentdocs.access.application.model.ApprovalRequest
import xyz.robinjoon.agentdocs.access.application.model.IssuedToken
import xyz.robinjoon.agentdocs.access.application.model.ScriptTokenRequest
import xyz.robinjoon.agentdocs.access.application.port.input.ConnectionNotFoundException
import xyz.robinjoon.agentdocs.access.application.port.input.ConnectionUseCase
import xyz.robinjoon.agentdocs.access.application.port.input.OwnerOnlyException
import xyz.robinjoon.agentdocs.access.application.port.output.ConnectionRepository
import xyz.robinjoon.agentdocs.access.application.port.output.SecretSource
import xyz.robinjoon.agentdocs.access.domain.account.AccountGrant
import xyz.robinjoon.agentdocs.access.domain.account.AgentAccount
import xyz.robinjoon.agentdocs.access.domain.connection.ClientRef
import xyz.robinjoon.agentdocs.access.domain.connection.Connection
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionId
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionKind
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionOwner
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionState
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionTerm
import xyz.robinjoon.agentdocs.access.domain.connection.Credentials
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import xyz.robinjoon.agentdocs.application.model.Caller
import java.util.UUID

@Transactional(readOnly = true)
class ConnectionService(
    private val connections: ConnectionRepository,
    private val secrets: SecretSource,
    private val journal: AccessJournal,
    private val agents: AgentAccounts,
) : ConnectionUseCase {
    override fun list(caller: Caller): List<Connection> {
        requirePerson(caller, "listing connections")
        return connections.findByUser(UserId(caller.userId))
    }

    // A script token is its own access token for the whole lifetime of the connection; it never refreshes.
    @Transactional
    override fun issue(
        caller: Caller,
        request: ScriptTokenRequest,
    ): IssuedToken {
        requirePerson(caller, "issuing a script token")
        val lifetime = ConnectionTerm.lifetimeOf(request.lifetimeDays)
        val now = journal.now()
        val (raw, hash) = Tokens.next(secrets, Tokens.SCRIPT)
        val owner = ConnectionOwner(UserId(caller.userId), ConnectionKind.SCRIPT, ClientRef(null, request.name.trim(), null))
        val term = ConnectionTerm(now, now.plus(lifetime), null, null)
        val state = ConnectionState(term, Credentials(hash, term.expiresAt, null))
        val connection =
            connections.add(
                Connection.issue(ConnectionId(UUID.randomUUID()), owner, state),
            )
        agents.connect(
            caller,
            "script:${connection.id.value}",
            owner.client.name,
            ApprovalRequest(null, request.grant, request.lifetimeDays),
        )
        journal.recordConnection(caller, "connection.issued", "스크립트 토큰 발급: ${connection.owner.client.name}", connection.id.value)
        return IssuedToken(connection, raw)
    }

    override fun accounts(caller: Caller): List<AgentAccount> {
        requirePerson(caller, "listing accounts")
        return agents.list(caller)
    }

    @Transactional
    override fun change(
        caller: Caller,
        id: UUID,
        grant: AccountGrant,
    ) {
        requirePerson(caller, "changing an account")
        agents.replace(caller, id, grant)
        journal.record(caller, "agent.changed", "에이전트 권한 변경 $id")
    }

    @Transactional
    override fun revoke(
        caller: Caller,
        id: ConnectionId,
    ): Connection {
        val connection = owned(caller, id, "revoking a connection")
        val revoked = connection.revoke(journal.now()) ?: return connection
        val saved = connections.update(revoked)
        journal.recordConnection(caller, "connection.revoked", "연결 회수: ${saved.owner.client.name}", saved.id.value)
        return saved
    }

    private fun owned(
        caller: Caller,
        id: ConnectionId,
        action: String,
    ): Connection {
        requirePerson(caller, action)
        return connections.findByIdForUpdate(id)?.takeIf { it.owner.userId.value == caller.userId } ?: throw ConnectionNotFoundException(id)
    }

    private fun requirePerson(
        caller: Caller,
        action: String,
    ) {
        if (caller.agent != null) throw OwnerOnlyException(action)
    }
}
