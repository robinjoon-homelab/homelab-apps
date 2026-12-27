package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.UUIDColumnType
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import xyz.robinjoon.flowbook.access.domain.Permission

internal object AuthorizationRequestsTable : Table("authorization_requests") {
    val id = javaUUID("id")
    val clientId = text("client_id")
    val redirectUri = text("redirect_uri")
    val state = text("state").nullable()
    val codeChallenge = text("code_challenge")
    val requestedPermission = enumerationByName("requested_permission", 10, Permission::class).nullable()
    val decision = text("decision")
    val approver = text("approver").nullable()
    val permission = enumerationByName("permission", 10, Permission::class).nullable()
    val spaces = array("spaces", UUIDColumnType()).nullable()
    val codeHash = text("code_hash").nullable()
    val expiresAt = timestampWithTimeZone("expires_at")

    override val primaryKey = PrimaryKey(id)
}
