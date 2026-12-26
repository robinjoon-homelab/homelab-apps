package xyz.robinjoon.agentdocs.client

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

data class ClientAnchor(
    val kind: String, val blockId: String? = null, val quote: String? = null, val viewedStateId: String? = null,
)

data class ClientActivity(
    val id: String, val kind: String, val actor: String, val actorKind: String,
    val documentId: String?, val documentTitle: String?, val threadId: String?,
    val revision: Long?, val summary: String, val at: String,
    val actorLogin: String = "",
)

data class ClientBlockDiff(val blockId: String, val change: String, val before: JsonObject?, val after: JsonObject?)

data class ClientDiff(val from: Long, val to: Long, val unified: String, val changes: List<ClientBlockDiff>)

data class ClientDocumentEvent(val type: String, val permission: String? = null, val reason: String? = null)

private fun key(id: String): String {
    require(id.matches(Regex("[a-zA-Z0-9_-]+"))) { "잘못된 식별자입니다." }
    return id
}

private fun documentPath(id: String) = "/api/documents/${key(id)}"

internal fun query(vararg params: Pair<String, String?>): String {
    val result = params.mapNotNull { (name, value) ->
        value?.takeIf { it.isNotBlank() }?.let { "$name=${it.encodeURLParameter()}" }
    }
    return if (result.isEmpty()) "" else result.joinToString("&", "?")
}

suspend fun ClientStore.searchTitles(query: String): List<ClientSummary> = withRemote {
    list("/api/search/titles?q=${query.encodeURLParameter()}").map { it.summary() }
}

suspend fun ClientStore.spaceThreads(spaceId: String): List<ClientThread> = withRemote {
    list("/api/threads?space=${key(spaceId)}&status=open&status=answered").map { it.thread() }
}

suspend fun ClientStore.activity(
    space: String?, kind: String? = null, actorKind: String? = null, since: String? = null, limit: Int = 50,
): List<ClientActivity> = withRemote {
    val params = query("space" to space, "kind" to kind, "actorKind" to actorKind, "since" to since, "limit" to limit.toString())
    list("/api/activity$params").map {
        ClientActivity(
            it.required("id"), it.required("kind"), it.actor("actor"), it.getValue("actor").jsonObject.required("kind"),
            it.value("documentId"), it.value("documentTitle"), it.value("threadId"), it.value("revision")?.toLong(),
            it.value("summary").orEmpty(), it.required("at"),
            actorLogin = it.getValue("actor").jsonObject.value("login").orEmpty(),
        )
    }
}

suspend fun ClientStore.nameRevision(id: String, revision: Long, name: String): String? = withRemote {
    send(documentPath(id) + "/revisions/$revision/name", buildJsonObject { put("name", name) }).value("name")
}

suspend fun ClientStore.restoreBlock(document: ClientDocument, revision: Long, blockId: String): ClientDocument =
    withRemote {
        val path = documentPath(document.id)
        send("$path/restore-block", buildJsonObject {
            put("revision", revision)
            put("blockId", blockId)
            put("baseVersion", document.version)
        })
        get(path).document()
    }

internal fun JsonObject.blockDiff() = ClientBlockDiff(
    required("blockId"), required("change"),
    (this["before"] as? JsonObject)?.block(), (this["after"] as? JsonObject)?.block(),
)

suspend fun ClientStore.unreadCount(): Int = withRemote { get("/api/inbox/count").required("unread").toInt() }
