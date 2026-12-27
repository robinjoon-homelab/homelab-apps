package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

internal object WebSessionsTable : Table("web_sessions") {
    val tokenHash = text("token_hash")
    val login = text("login")
    val startedAt = timestampWithTimeZone("started_at")
    val lastUsedAt = timestampWithTimeZone("last_used_at")

    override val primaryKey = PrimaryKey(tokenHash)
}
