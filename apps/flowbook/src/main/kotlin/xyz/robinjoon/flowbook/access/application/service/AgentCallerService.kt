package xyz.robinjoon.flowbook.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.port.input.AgentCallerUseCase
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import java.time.Clock

/** 요청마다 저장된 연결을 다시 읽으므로 회수하면 다음 요청부터 막힌다. */
@Transactional
class AgentCallerService(
    private val connections: ConnectionRepository,
    private val settings: AccessSettings,
    private val clock: Clock,
) : AgentCallerUseCase {
    override fun callerFor(token: String): Caller? {
        val now = clock.instant()
        val connection = connections.findByAccess(TokenHash.of(token))?.takeIf { it.acceptsAccessAt(now) } ?: return null
        val (login, client, grant) = connection.delegation
        if (!settings.isOwner(login)) return null
        if (connection.shouldRecordUseAt(now)) connections.recordUse(connection.id, now)
        return Caller(
            kind = CallerKind.AGENT,
            login = login,
            permission = CallerPermission.valueOf(grant.permission.name),
            spaces = grant.spaces,
            connection = connection.id.value,
            client = client.label,
        )
    }
}
