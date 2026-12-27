package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import xyz.robinjoon.flowbook.access.application.port.output.OAuthClientRepository
import xyz.robinjoon.flowbook.access.domain.client.ClientMetadata
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import java.time.Instant

class ExposedOAuthClientRepository : OAuthClientRepository {
    override fun find(clientId: String): OAuthClient? =
        OAuthClientsTable
            .selectAll()
            .where { OAuthClientsTable.clientId eq clientId }
            .singleOrNull()
            ?.let {
                OAuthClient.restore(
                    it[OAuthClientsTable.clientId],
                    ClientMetadata.of(it[OAuthClientsTable.name], it[OAuthClientsTable.redirectUris]),
                    it[OAuthClientsTable.registeredAt].toInstant(),
                    it[OAuthClientsTable.lastUsedAt].toInstant(),
                )
            }

    override fun save(client: OAuthClient) {
        OAuthClientsTable.upsert {
            it[clientId] = client.clientId
            it[name] = client.metadata.name
            it[redirectUris] = client.metadata.redirectUris
            it[registeredAt] = client.registeredAt.utc()
            it[lastUsedAt] = client.lastUsedAt.utc()
        }
    }

    // 다른 요청이 쓰고 있는 행은 건너뛴다. 기다리면 등록이 서로를 막는다.
    override fun deleteUnusedSince(
        cutoff: Instant,
        limit: Int,
    ) {
        val requested = AuthorizationRequestsTable.selectAll().where { AuthorizationRequestsTable.clientId eq OAuthClientsTable.clientId }
        val connected = ConnectionsTable.selectAll().where { ConnectionsTable.clientId eq OAuthClientsTable.clientId }
        val unused =
            OAuthClientsTable
                .select(OAuthClientsTable.clientId)
                .where { (OAuthClientsTable.lastUsedAt less cutoff.utc()) and notExists(requested) and notExists(connected) }
                .limit(limit)
                .forUpdate(skipLocked)
                .map { it[OAuthClientsTable.clientId] }
        OAuthClientsTable.deleteWhere { clientId inList unused }
    }
}
