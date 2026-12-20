package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

@Serializable
data class ClientAnchor(
    val kind: String, val blockId: String? = null, val quote: String? = null,
    val start: Int? = null, val end: Int? = null,
    val rowId: String? = null, val columnId: String? = null, val viewedStateId: String? = null,
)

@Serializable
data class ClientReaction(val actor: String, val emoji: String, val own: Boolean)

@Serializable
data class ClientSuggestion(
    val commentId: String, val before: String, val after: String, val accepted: Boolean?,
    val actor: String?, val revision: Long?,
)

data class ClientActivity(
    val id: String, val kind: String, val actor: String, val actorKind: String,
    val documentId: String?, val documentTitle: String?, val threadId: String?,
    val revision: Long?, val summary: String, val at: String,
    val actorLogin: String = "",
)

data class ClientCellRef(val rowId: String, val columnId: String)

data class ClientBlockDiff(
    val blockId: String, val change: String, val before: EditorBlock?, val after: EditorBlock?,
    val changedCells: List<ClientCellRef>,
)

data class ClientDiff(val from: Long, val to: Long, val unified: String, val changes: List<ClientBlockDiff>)

data class ClientDocumentEvent(val type: String, val permission: String? = null, val reason: String? = null)

private fun key(id: String): String {
    require(id.matches(Regex("[a-zA-Z0-9_-]+"))) { "잘못된 식별자입니다." }
    return id
}

private fun documentPath(id: String) = "/api/documents/${key(id)}"
private fun threadPath(id: String) = "/api/threads/${key(id)}"

private fun query(vararg params: Pair<String, String?>): String {
    val result = params.mapNotNull { (name, value) ->
        value?.takeIf { it.isNotBlank() }?.let { "$name=${it.encodeURLParameter()}" }
    }
    return if (result.isEmpty()) "" else result.joinToString("&", "?")
}

suspend fun ClientStore.transfer(document: ClientDocument, space: String, path: String): ClientDocument {
    return withRemote {
        val result = send(documentPath(document.id) + "/transfer", buildJsonObject {
            put("space", space)
            put("path", path)
            put("baseVersion", document.version)
        })
        get(documentPath(result.required("documentId"))).document()
    }
}

suspend fun ClientStore.backlinks(id: String): List<ClientSummary> = withRemote {
    get("/api/navigation/documents/${key(id)}/backlinks").getValue("documents").jsonArray.map { it.jsonObject.summary() }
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

suspend fun ClientStore.revisions(id: String, actor: String? = null, from: String? = null, to: String? = null): List<ClientRevision> =
    withRemote {
        list(documentPath(id) + "/revisions" + query("actor" to actor, "from" to from, "to" to to)).map { it.toRevision() }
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

suspend fun ClientStore.unifiedDiff(id: String, from: Long, to: Long? = null): String = withRemote {
    get(documentPath(id) + "/diff" + query("from" to from.toString(), "to" to to?.toString())).required("unified")
}

suspend fun ClientStore.diff(id: String, from: Long, to: Long? = null): ClientDiff = withRemote {
    val result = get(documentPath(id) + "/diff" + query("from" to from.toString(), "to" to to?.toString()))
    ClientDiff(
        result.required("from").toLong(), result.required("to").toLong(), result.required("unified"),
        result.getValue("changes").jsonArray.map { it.jsonObject.toBlockDiff() },
    )
}

private fun JsonObject.toBlockDiff() = ClientBlockDiff(
    required("blockId"), required("change"),
    (this["before"] as? JsonObject)?.editorBlock(), (this["after"] as? JsonObject)?.editorBlock(),
    (this["changedCells"] as? JsonArray).orEmpty().map {
        ClientCellRef(it.jsonObject.required("rowId"), it.jsonObject.required("columnId"))
    },
)

private fun ClientAnchor.payload() = buildJsonObject {
    put("kind", kind)
    blockId?.let { put("blockId", it) }
    start?.let { put("start", it) }
    end?.let { put("end", it) }
    quote?.let { put("quote", it) }
    rowId?.let { put("rowId", it) }
    columnId?.let { put("columnId", it) }
    viewedStateId?.let { put("viewedStateId", it) }
}

suspend fun ClientStore.commentAt(id: String, body: String, anchor: ClientAnchor): ClientThread = withRemote {
    send(documentPath(id) + "/threads", buildJsonObject {
        put("body", body)
        put("anchor", anchor.payload())
    }).thread()
}

suspend fun ClientStore.reattach(threadId: String, anchor: ClientAnchor): ClientThread = withRemote {
    send(threadPath(threadId), buildJsonObject { put("anchor", anchor.payload()) }, HttpMethod.Patch).thread()
}

suspend fun ClientStore.react(threadId: String, emoji: String, add: Boolean): ClientThread = withRemote {
    send(threadPath(threadId) + "/reactions", buildJsonObject {
        put("emoji", emoji)
        put("action", if (add) "add" else "remove")
    }).thread()
}

suspend fun ClientStore.claim(threadId: String, action: String): ClientThread = withRemote {
    send(threadPath(threadId) + "/claim", buildJsonObject { put("action", action) }).thread()
}

suspend fun ClientStore.suggest(threadId: String, anchor: ClientAnchor, before: String, after: String): ClientThread = withRemote {
    send(threadPath(threadId) + "/suggestions", buildJsonObject {
        put("anchor", anchor.payload())
        put("before", before)
        put("after", after)
    }).thread()
}

suspend fun ClientStore.decideSuggestion(commentId: String, accept: Boolean): ClientThread = withRemote {
    send("/api/comments/${key(commentId)}/suggestion-decision", buildJsonObject {
        put("action", if (accept) "accept" else "reject")
    }).thread()
}

suspend fun ClientStore.unreadCount(): Int =
    if (login == null) 0 else withRemote { get("/api/inbox/count").required("unread").toInt() }
