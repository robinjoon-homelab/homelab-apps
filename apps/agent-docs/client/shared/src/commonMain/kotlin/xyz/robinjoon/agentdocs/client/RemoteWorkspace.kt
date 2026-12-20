package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal class RemoteWorkspace(
    val server: Server,
    val login: String,
    val owner: Boolean,
) : ClientWorkspace {
    private fun key(id: String): String {
        require(id.matches(Regex("[a-zA-Z0-9_-]+"))) { "잘못된 식별자입니다." }
        return id
    }

    private fun path(id: String) = "/api/documents/${key(id)}"
    private fun navigation(id: String) = "/api/navigation/documents/${key(id)}"

    override suspend fun home() = server.list("/api/spaces").map { it.space() }

    override suspend fun createSpace(name: String, slug: String, description: String): ClientSpace {
        val data = buildJsonObject {
            put("name", name)
            put("slug", slug)
            put("description", description)
            put("links", JsonArray(emptyList()))
        }
        return server.send("/api/spaces", data).space()
    }

    override suspend fun documents(space: String, trashed: Boolean): List<ClientSummary> {
        val resource = if (trashed) "trash" else "documents"
        return server.list("/api/spaces/${key(space)}/$resource").map { it.summary(space) }.distinctBy { it.id }
    }

    override suspend fun search(query: String, space: String?): List<ClientSummary> {
        if (query.isBlank()) return emptyList()
        val filter = if (space == null) "" else "&space=${key(space)}"
        return server.list("/api/search?q=${query.encodeURLParameter()}$filter").map { it.summary() }
    }

    override suspend fun open(id: String) = server.get(path(id)).document()

    override suspend fun create(space: String, path: String, title: String): ClientDocument {
        val data = buildJsonObject {
            put("path", path)
            put("title", title)
            put("blocks", JsonArray(emptyList()))
        }
        return server.send("/api/spaces/${key(space)}/documents", data).document()
    }

    override suspend fun save(document: ClientDocument): ClientDocument {
        val previous = open(document.id)
        if (previous.version != document.version) throw ClientConflict()
        require(previous.canEdit && previous.summary.space == document.summary.space) { "문서를 편집할 수 없습니다." }
        val patch = buildJsonObject {
            put("baseVersion", previous.version)
            if (previous.title != document.title) put("title", document.title)
            if (previous.summary.path != document.summary.path) put("path", document.summary.path)
            if (previous.status != document.status) put("status", document.status)
            if (previous.tags != document.tags) put("tags", JsonArray(document.tags.map(::JsonPrimitive)))
            if (previous.assignee != document.assignee) put("assignee", document.assignee)
        }
        val current = if (patch.size == 1) previous else {
            val header = buildJsonObject {
                patch.forEach { (key, value) -> put(key, value) }
                document.inputTrace?.let { put("inputTrace", it.payload()) }
            }
            server.send(path(document.id), header, HttpMethod.Patch).document()
        }
        if (previous.blocks == document.blocks) return current
        val data = buildJsonObject {
            put("baseVersion", current.version)
            put("blocks", JsonArray(document.blocks.map { it.payload() }))
            if (patch.size == 1) document.inputTrace?.let { put("inputTrace", it.payload()) }
        }
        val result = server.send(path(document.id) + "/content", data, HttpMethod.Put)
        return current.copy(
            version = result.required("version").toLong(),
            revision = result.required("revision").toLong(),
            blocks = result.getValue("blocks").jsonArray.map { it.jsonObject.editorBlock() },
        )
    }

    override suspend fun finalizeDocument(document: ClientDocument) {
        server.send(path(document.id) + "/finalize?baseVersion=${document.version}")
    }

    override suspend fun trash(id: String) {
        server.send(path(id) + "/trash")
    }

    override suspend fun untrash(id: String) {
        server.send(path(id) + "/untrash")
    }

    override suspend fun destroy(id: String) {
        server.send(path(id), verb = HttpMethod.Delete)
    }

    override suspend fun threads(id: String) = server.list(path(id) + "/threads").map { it.thread() }

    override suspend fun comment(id: String, body: String, blockId: String?) {
        val data = buildJsonObject {
            put("body", body)
            putJsonObject("anchor") {
                put("kind", if (blockId == null) "document" else "block")
                if (blockId != null) put("blockId", blockId)
            }
        }
        server.send(path(id) + "/threads", data)
    }

    override suspend fun reply(threadId: String, body: String) {
        server.send("/api/threads/${key(threadId)}/comments", buildJsonObject { put("body", body) })
    }

    override suspend fun resolve(threadId: String, resolved: Boolean) {
        val data = buildJsonObject { put("status", if (resolved) "resolved" else "open") }
        server.send("/api/threads/${key(threadId)}", data, HttpMethod.Patch)
    }

    override suspend fun editComment(commentId: String, body: String) {
        server.send("/api/comments/${key(commentId)}", buildJsonObject { put("body", body) }, HttpMethod.Patch)
    }

    override suspend fun deleteComment(commentId: String) {
        server.send("/api/comments/${key(commentId)}", verb = HttpMethod.Delete)
    }

    override suspend fun history(id: String) = server.list(path(id) + "/revisions").map { it.toRevision() }

    override suspend fun snapshot(id: String, revision: Long): ClientDocument {
        val current = open(id)
        val snapshot = server.get(path(id) + "/revisions/$revision")
        return current.copy(
            summary = current.summary.copy(title = snapshot.required("title"), path = snapshot.required("path")),
            revision = snapshot.required("revision").toLong(),
            permission = "read",
            updatedBy = snapshot.actor("actor"),
            updatedAt = snapshot.required("createdAt"),
            blocks = snapshot.getValue("blocks").jsonArray.map { it.jsonObject.editorBlock() },
        )
    }

    override suspend fun restore(document: ClientDocument, revision: Long): ClientDocument {
        val data = buildJsonObject {
            put("baseVersion", document.version)
            put("revision", revision)
        }
        server.send(path(document.id) + "/restore", data)
        return open(document.id)
    }

    override suspend fun recent() = navigationPage("recent")
    override suspend fun favorites() = navigationPage("favorites")

    private suspend fun navigationPage(name: String) =
        server.get("/api/navigation/$name").getValue("documents").jsonArray.map { it.jsonObject.summary() }

    override suspend fun isFavorite(id: String) =
        server.get(navigation(id) + "/favorite").required("enabled").toBooleanStrict()

    override suspend fun favorite(id: String, enabled: Boolean) {
        server.send(navigation(id) + "/favorite", buildJsonObject { put("enabled", enabled) }, HttpMethod.Put)
    }

    override suspend fun recordView(id: String) {
        server.send(navigation(id) + "/view")
    }

    override suspend fun inbox(unreadOnly: Boolean) =
        server.list("/api/inbox?unread=$unreadOnly").map { it.notification() }

    override suspend fun markRead(id: String) {
        server.send("/api/inbox/${key(id)}/read")
    }

    override suspend fun markAllRead() {
        server.send("/api/inbox/read-all")
    }
}
