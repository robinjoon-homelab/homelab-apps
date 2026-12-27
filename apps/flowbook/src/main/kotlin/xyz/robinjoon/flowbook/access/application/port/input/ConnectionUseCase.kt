package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId

interface ConnectionUseCase {
    /** 끝난 연결까지 최근에 만든 것부터 돌려준다. */
    fun list(): List<Connection>

    /** 이미 회수했으면 그대로 둔다. 없는 연결이면 [ConnectionNotFoundException]이다. */
    fun revoke(id: ConnectionId)
}
