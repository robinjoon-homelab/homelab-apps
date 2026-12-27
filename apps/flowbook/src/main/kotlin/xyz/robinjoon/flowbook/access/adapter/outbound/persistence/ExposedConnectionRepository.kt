package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.domain.TokenHash
import xyz.robinjoon.flowbook.access.domain.connection.ClientRef
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionId
import xyz.robinjoon.flowbook.access.domain.connection.ConnectionTerm
import xyz.robinjoon.flowbook.access.domain.connection.Credentials
import xyz.robinjoon.flowbook.access.domain.connection.Delegation
import java.time.Instant

class ExposedConnectionRepository : ConnectionRepository {
    override fun add(connection: Connection) {
        val (login, client, grant) = connection.delegation
        ConnectionsTable.insert {
            it[id] = connection.id.value
            it[ConnectionsTable.login] = login
            it[clientId] = client.clientId
            it[clientName] = client.name
            it[clientHost] = client.host
            it[permission] = grant.permission
            it[spaces] = grant.spaces?.toList()
            it[createdAt] = connection.term.createdAt.utc()
            write(it, connection)
        }
    }

    override fun update(connection: Connection) {
        ConnectionsTable.update({ ConnectionsTable.id eq connection.id.value }) { write(it, connection) }
    }

    override fun recordUse(
        id: ConnectionId,
        at: Instant,
    ) {
        ConnectionsTable.update({ ConnectionsTable.id eq id.value }) { it[lastUsedAt] = at.utc() }
    }

    override fun find(id: ConnectionId): Connection? = select { ConnectionsTable.id eq id.value }.found()

    override fun findByAccess(hash: TokenHash): Connection? = select { ConnectionsTable.accessHash eq hash.value }.found()

    override fun findForUpdate(id: ConnectionId): Connection? = select { ConnectionsTable.id eq id.value }.forUpdate().found()

    override fun findByRefreshForUpdate(hash: TokenHash): Connection? =
        select { ConnectionsTable.refreshHash eq hash.value }.forUpdate().found()

    override fun findByTokenForUpdate(hash: TokenHash): Connection? =
        select { (ConnectionsTable.accessHash eq hash.value) or (ConnectionsTable.refreshHash eq hash.value) }.forUpdate().found()

    override fun list(): List<Connection> =
        ConnectionsTable.selectAll().orderBy(ConnectionsTable.createdAt to SortOrder.DESC).map { it.toConnection() }

    private fun select(condition: () -> Op<Boolean>): Query = ConnectionsTable.selectAll().where(condition)

    private fun Query.found(): Connection? = singleOrNull()?.toConnection()

    private fun write(
        statement: UpdateBuilder<*>,
        connection: Connection,
    ) {
        statement[ConnectionsTable.expiresAt] = connection.term.expiresAt.utc()
        statement[ConnectionsTable.revokedAt] = connection.term.revokedAt?.utc()
        statement[ConnectionsTable.lastUsedAt] = connection.term.lastUsedAt?.utc()
        statement[ConnectionsTable.accessHash] = connection.credentials.accessHash.value
        statement[ConnectionsTable.accessExpiresAt] = connection.credentials.accessExpiresAt.utc()
        statement[ConnectionsTable.refreshHash] = connection.credentials.refreshHash.value
    }

    private fun ResultRow.toConnection(): Connection =
        Connection.restore(
            ConnectionId(this[ConnectionsTable.id]),
            Delegation(
                this[ConnectionsTable.login],
                ClientRef(this[ConnectionsTable.clientId], this[ConnectionsTable.clientName], this[ConnectionsTable.clientHost]),
                grantOf(this[ConnectionsTable.permission], this[ConnectionsTable.spaces]),
            ),
            ConnectionTerm(
                this[ConnectionsTable.createdAt].toInstant(),
                this[ConnectionsTable.expiresAt].toInstant(),
                this[ConnectionsTable.revokedAt]?.toInstant(),
                this[ConnectionsTable.lastUsedAt]?.toInstant(),
            ),
            Credentials(
                TokenHash(this[ConnectionsTable.accessHash]),
                this[ConnectionsTable.accessExpiresAt].toInstant(),
                TokenHash(this[ConnectionsTable.refreshHash]),
            ),
        )
}
