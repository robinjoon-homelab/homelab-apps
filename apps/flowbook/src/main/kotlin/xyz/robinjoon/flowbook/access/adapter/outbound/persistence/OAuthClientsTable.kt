package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

internal object OAuthClientsTable : Table("oauth_clients") {
    val clientId = text("client_id")
    val name = text("name")
    val redirectUris = array("redirect_uris", TextColumnType())
    val registeredAt = timestampWithTimeZone("registered_at")
    val lastUsedAt = timestampWithTimeZone("last_used_at")

    override val primaryKey = PrimaryKey(clientId)
}
