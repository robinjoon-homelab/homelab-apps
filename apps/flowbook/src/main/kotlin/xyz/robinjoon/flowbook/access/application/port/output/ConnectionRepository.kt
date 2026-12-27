package xyz.robinjoon.flowbook.access.application.port.output

import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import java.time.Instant

interface ConnectionRepository {
    fun add(connection: Connection)

    /** 기간과 토큰만 바꾼다. 맡긴 권한은 연결을 만들 때 정해진다. */
    fun update(connection: Connection)

    /** 잠그지 않고 사용 시각만 바꿔서 동시에 진행되는 갱신이나 회수를 덮어쓰지 않는다. */
    fun recordUse(
        id: ConnectionId,
        at: Instant,
    )

    fun find(id: ConnectionId): Connection?

    fun findByAccess(hash: TokenHash): Connection?

    fun findForUpdate(id: ConnectionId): Connection?

    /** 같은 갱신 토큰을 동시에 써도 한 번만 성공하도록 행을 잠근다. */
    fun findByRefreshForUpdate(hash: TokenHash): Connection?

    /** 접근 토큰이나 갱신 토큰 어느 쪽이든 찾는다. */
    fun findByTokenForUpdate(hash: TokenHash): Connection?

    fun list(): List<Connection>
}
