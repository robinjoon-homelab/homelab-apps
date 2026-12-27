package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.UUIDColumnType
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import xyz.robinjoon.flowbook.access.domain.Permission

internal object ConnectionsTable : Table("connections") {
    val id = javaUUID("id")
    val login = text("login")
    val clientId = text("client_id")
    val clientName = text("client_name")
    val clientHost = text("client_host").nullable()
    val permission = enumerationByName("permission", 10, Permission::class)
    val spaces = array("spaces", UUIDColumnType()).nullable()
    val createdAt = timestampWithTimeZone("created_at")
    val expiresAt = timestampWithTimeZone("expires_at")
    val revokedAt = timestampWithTimeZone("revoked_at").nullable()
    val lastUsedAt = timestampWithTimeZone("last_used_at").nullable()
    val accessHash = text("access_hash")
    val accessExpiresAt = timestampWithTimeZone("access_expires_at")
    val refreshHash = text("refresh_hash")

    override val primaryKey = PrimaryKey(id)
}
