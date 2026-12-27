package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.access.application.port.input.ConnectionUseCase
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/connections")
class ConnectionController(
    private val connections: ConnectionUseCase,
) {
    @GetMapping
    fun list(): List<ConnectionResponse> = connections.list().map(::ConnectionResponse)

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun revoke(
        @PathVariable id: UUID,
    ) = connections.revoke(ConnectionId(id))
}

class ConnectionResponse(
    connection: Connection,
) {
    val id: UUID = connection.id.value
    val clientName: String = connection.delegation.client.name
    val clientHost: String? = connection.delegation.client.host
    val permission: String = connection.delegation.grant.permission.wire
    val spaces: Set<UUID>? = connection.delegation.grant.spaces
    val createdAt: Instant = connection.term.createdAt
    val lastUsedAt: Instant? = connection.term.lastUsedAt
    val expiresAt: Instant = connection.term.expiresAt
    val revokedAt: Instant? = connection.term.revokedAt
}
