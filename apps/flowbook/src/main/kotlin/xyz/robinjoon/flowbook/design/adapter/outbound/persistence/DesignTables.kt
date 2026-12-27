package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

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
