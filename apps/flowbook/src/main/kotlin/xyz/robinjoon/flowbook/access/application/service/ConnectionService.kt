package xyz.robinjoon.flowbook.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.access.application.port.input.ConnectionNotFoundException
import xyz.robinjoon.flowbook.access.application.port.input.ConnectionUseCase
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import java.time.Clock

@Transactional
class ConnectionService(
    private val connections: ConnectionRepository,
    private val clock: Clock,
) : ConnectionUseCase {
    @Transactional(readOnly = true)
    override fun list(): List<Connection> = connections.list()

    override fun revoke(id: ConnectionId) {
        val connection = connections.findForUpdate(id) ?: throw ConnectionNotFoundException(id)
        connections.update(connection.revoke(clock.instant()))
    }
}
