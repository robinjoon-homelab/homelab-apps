package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import xyz.robinjoon.flowbook.access.application.port.output.OAuthClientRepository
import xyz.robinjoon.flowbook.access.domain.client.ClientMetadata
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient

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
                )
            }

    override fun save(client: OAuthClient) {
        OAuthClientsTable.upsert {
            it[clientId] = client.clientId
            it[name] = client.metadata.name
            it[redirectUris] = client.metadata.redirectUris
            it[registeredAt] = client.registeredAt.utc()
        }
    }
}
