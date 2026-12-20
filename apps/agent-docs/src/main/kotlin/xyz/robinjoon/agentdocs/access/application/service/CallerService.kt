package xyz.robinjoon.agentdocs.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.agentdocs.access.application.port.input.CallerUseCase
import xyz.robinjoon.agentdocs.access.application.port.output.ConnectionRepository
import xyz.robinjoon.agentdocs.access.domain.TokenHash
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionId
import xyz.robinjoon.agentdocs.application.model.Caller
import xyz.robinjoon.agentdocs.application.model.UploadToken
import java.time.Clock

// 매 요청에서 연결 수명과 현재 에이전트 계정의 권한을 함께 확인한다.
@Transactional(readOnly = true)
class CallerService(
    private val connections: ConnectionRepository,
    private val access: AgentAccess,
    private val clock: Clock,
    private val cliClientId: String? = null,
) : CallerUseCase {
    @Transactional
    override fun callerFor(token: String): Caller? {
        if (!token.startsWith(Tokens.ACCESS) && !token.startsWith(Tokens.SCRIPT)) return null
        val now = clock.instant()
        val connection = connections.findByAccessHash(TokenHash.of(token))?.takeIf { it.acceptsAccessAt(now) } ?: return null
        val caller = access.resolve(connection, cliClientId) ?: return null
        if (connection.used(now) != null) connections.recordUse(connection.id, now)
        return caller
    }

    override fun callerForUpload(token: String): Caller? {
        val id = UploadToken.connectionOf(token) ?: return null
        val connection = connections.findById(ConnectionId(id))?.takeIf { it.isActiveAt(clock.instant()) } ?: return null
        return access.resolve(connection, cliClientId)
    }
}
