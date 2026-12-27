package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.integer

internal object SpacesTable : Table("spaces") {
    val id = javaUUID("id")
    val name = text("name")
    val slug = text("slug")
    val remotes = array<String>("remotes")
}

internal object KitsTable : Table("kits") {
    val space = javaUUID("space_id")
    val draft = text("draft")
    val format = integer("draft_format")
    val revision = integer("revision")
    val released = integer("released")
    val releasedRevision = integer("released_revision")
}

internal object KitReleasesTable : Table("kit_releases") {
    val space = javaUUID("space_id")
    val version = integer("version")
    val design = text("design")
    val format = integer("design_format")
    val summary = text("summary").nullable()
    val author = text("author")
    val client = text("client").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

internal object FlowsTable : Table("flows") {
    val id = javaUUID("id")
    val space = javaUUID("space_id")
    val title = text("title")
    val path = text("path")
    val body = text("body")
    val format = integer("body_format")
    val version = integer("version")
    val kitVersion = integer("kit_version").nullable()
    val stage = text("stage")
    val trashedAt = timestampWithTimeZone("trashed_at").nullable()
    val discussion = integer("discussion").default(0)
}

internal object FlowVersionsTable : Table("flow_versions") {
    val flow = javaUUID("flow_id")
    val version = integer("version")
    val body = text("body")
    val format = integer("body_format")
    val kitVersion = integer("kit_version").nullable()
    val summary = text("summary").nullable()
    val author = text("author")
    val client = text("client").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

internal object OperationsTable : Table("operations") {
    val requester = text("requester")
    val opId = text("op_id")
    val fingerprint = text("fingerprint")
    val result = text("result").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

internal object ThreadsTable : Table("threads") {
    val id = javaUUID("id")
    val flow = javaUUID("flow_id")
    val version = integer("version")
    val node = text("node_id").nullable()
    val element = text("element_id").nullable()
    val byAgent = bool("by_agent")
    val status = text("status")
    val answers = array<Int>("answers")
    val createdAt = timestampWithTimeZone("created_at")
    val changedAt = timestampWithTimeZone("changed_at")
}

internal object CommentsTable : Table("comments") {
    val id = javaUUID("id")
    val thread = javaUUID("thread_id")
    val position = integer("position")
    val authorKey = text("author_key")
    val author = text("author")
    val client = text("client").nullable()
    val body = text("body")
    val createdAt = timestampWithTimeZone("created_at")
    val editedAt = timestampWithTimeZone("edited_at").nullable()

    override val primaryKey = PrimaryKey(id)
}

internal object AssetContentsTable : Table("asset_contents") {
    val sha256 = text("sha256")
    val bytes = binary("bytes")
}

internal object AssetsTable : Table("assets") {
    val id = javaUUID("id")
    val space = javaUUID("space_id")
    val sha256 = text("sha256")
    val format = text("format")
    val width = integer("width")
    val height = integer("height")
    val description = text("description")
    val author = text("author")
    val client = text("client").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

internal object UploadGrantsTable : Table("upload_grants") {
    val secretHash = text("secret_hash")
    val space = javaUUID("space_id")
    val connection = javaUUID("connection_id")
    val description = text("description")
    val author = text("author")
    val client = text("client").nullable()
    val expiresAt = timestampWithTimeZone("expires_at")
}
