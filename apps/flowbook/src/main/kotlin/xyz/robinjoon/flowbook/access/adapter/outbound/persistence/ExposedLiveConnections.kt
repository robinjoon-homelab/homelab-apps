package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import xyz.robinjoon.flowbook.application.port.output.LiveConnections
import java.time.Clock
import java.util.UUID

class ExposedLiveConnections(
    private val connections: ConnectionRepository,
    private val settings: AccessSettings,
    private val clock: Clock,
) : LiveConnections {
    override fun isLive(connection: UUID): Boolean {
        val found = connections.find(ConnectionId(connection)) ?: return false
        return found.isActiveAt(clock.instant()) && settings.isOwner(found.delegation.login)
    }
}
