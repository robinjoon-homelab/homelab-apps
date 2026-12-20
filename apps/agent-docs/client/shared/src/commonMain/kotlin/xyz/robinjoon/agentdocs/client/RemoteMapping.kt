package xyz.robinjoon.agentdocs.client

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun JsonObject.actor(key: String): String {
    val actor = this[key] as? JsonObject ?: return ""
    return (actor["agent"] as? JsonObject)?.value("clientName") ?: actor.value("login").orEmpty()
}

internal fun JsonObject.summary(space: String? = null) = ClientSummary(
    value("documentId") ?: required("id"),
    space ?: value("spaceSlug") ?: getValue("space").jsonObject.required("slug"),
    required("path"),
    required("title"),
    value("type") ?: "doc",
    value("snippet").orEmpty(),
    value("kind") ?: "title",
    value("blockId"),
    value("threadId"),
    value("trashedAt") ?: value("updatedAt").orEmpty(),
    value("status") ?: "draft", items("tags").map { it.jsonPrimitive.content }, value("assignee"),
    value("revision")?.toLong() ?: 0, value("version")?.toLong() ?: 0, actor("updatedBy"),
    updatedByLogin = (this["updatedBy"] as? JsonObject)?.value("login").orEmpty(),
    updatedByAgent = (this["updatedBy"] as? JsonObject)?.value("kind") == "agent",
)

internal fun JsonObject.document(): ClientDocument = ClientDocument(
    summary(),
    required("version").toLong(),
    required("revision").toLong(),
    if (value("trashedAt") != null) "read" else value("permission") ?: "read",
    getValue("blocks").jsonArray.map { it.jsonObject.editorBlock() },
    required("status"),
    getValue("tags").jsonArray.map { it.jsonPrimitive.content },
    value("updatedAt").orEmpty(),
    actor("updatedBy"),
    value("assignee"),
    items("blockChanges").map { it.jsonObject.blockChange() },
)

private fun JsonObject.blockChange() = ClientBlockChange(
    required("blockId"), actor("actor"), getValue("actor").jsonObject.value("kind") == "agent",
    required("revision").toLong(), required("at"),
    actorLogin = getValue("actor").jsonObject.value("login").orEmpty(),
)

private fun JsonObject.items(key: String) = (this[key] as? JsonArray).orEmpty()

internal fun JsonObject.toRevision() = ClientRevision(
    required("revision").toLong(), actor("actor"), value("summary").orEmpty(), required("createdAt"),
    getValue("actor").jsonObject.value("kind") == "agent", value("name"), value("source").orEmpty(),
    items("changedBlockIds").map { it.jsonPrimitive.content }, items("threadIds").map { it.jsonPrimitive.content },
    items("codeReferences").flatMap { it.jsonObject.codeLinks() },
    (this["importProvenance"] as? JsonObject)?.value("tool"),
    (this["importProvenance"] as? JsonObject)?.value("originalPath"),
    actorLogin = getValue("actor").jsonObject.value("login").orEmpty(),
)

private fun JsonObject.codeLinks(): List<String> = buildList {
    val repository = value("repository") ?: return@buildList
    val segment = "[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}"
    if (!repository.matches(Regex("$segment/$segment"))) return@buildList
    val commit = value("commit")
    val number = value("pullRequest")?.toIntOrNull()
    if (commit != null && commit.matches(Regex("[a-fA-F0-9]{40}"))) add("https://github.com/$repository/commit/$commit")
    if (number != null && number > 0) add("https://github.com/$repository/pull/$number")
}

internal fun JsonObject.thread(): ClientThread {
    val source = getValue("anchor").jsonObject
    val resolution = this["resolution"] as? JsonObject
    val anchor = ClientAnchor(
        source.required("kind"), source.value("blockId"), source.value("quote"),
        (resolution?.value("start") ?: source.value("start"))?.toInt(),
        (resolution?.value("end") ?: source.value("end"))?.toInt(),
        source.value("rowId"), source.value("columnId"), source.value("viewedStateId"),
    )
    return ClientThread(
        required("id"), getValue("comments").jsonArray.map { it.jsonObject.comment() }, required("status"),
        anchor.blockId, anchor.quote, required("documentId"), value("own").toBoolean(),
        resolution?.value("state") == "detached", items("reactions").map { it.jsonObject.reaction() },
        items("linkedRevisions").map { it.jsonPrimitive.content.toLong() }, anchor,
        (this["claim"] as? JsonObject)?.actor("actor"), items("suggestions").map { it.jsonObject.suggestion() },
        value("updatedAt").orEmpty(),
        (this["context"] as? JsonObject)?.value("title").orEmpty(),
        (this["context"] as? JsonObject)?.value("path").orEmpty(),
    )
}

private fun JsonObject.reaction() = ClientReaction(actor("actor"), required("emoji"), value("own").toBoolean())

private fun JsonObject.suggestion(): ClientSuggestion {
    val decision = this["decision"] as? JsonObject
    return ClientSuggestion(
        required("commentId"), required("before"), required("after"),
        decision?.value("accepted")?.toBooleanStrict(), decision?.actor("actor"), decision?.value("revision")?.toLong(),
    )
}

private fun JsonObject.comment() = ClientComment(
    actor("author"), value("body").orEmpty(), required("id"), required("createdAt"),
    getValue("author").jsonObject.value("kind") == "agent", value("own").toBoolean(),
    value("editedAt"), value("deleted").toBoolean(),
    authorLogin = getValue("author").jsonObject.value("login").orEmpty(),
)

internal fun JsonObject.space() = ClientSpace(
    required("slug"), required("name"), value("permission") ?: "read", value("id").orEmpty(),
    value("description").orEmpty(), value("archivedAt"), value("documentCount")?.toInt() ?: 0, value("lastActivityAt"),
)

internal fun JsonObject.notification() = ClientNotification(
    required("id"),
    required("documentId"),
    value("threadId"),
    getValue("space").jsonObject.required("slug"),
    value("documentTitle").orEmpty(),
    actor("actor"),
    value("excerpt").orEmpty(),
    required("createdAt"),
    value("readAt") != null,
    kind = value("kind").orEmpty(),
    actorAgent = (getValue("actor").jsonObject["agent"] as? JsonObject)?.value("clientName"),
    actorLogin = getValue("actor").jsonObject.value("login").orEmpty(),
)
