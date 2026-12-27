package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId

class ConnectionNotFoundException(
    id: ConnectionId,
) : RuntimeException("connection not found: $id")
