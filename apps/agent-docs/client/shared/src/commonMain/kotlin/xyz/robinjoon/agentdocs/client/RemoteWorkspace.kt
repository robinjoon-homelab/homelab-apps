package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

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

    override suspend fun spaceOverview(slug: String): SpaceOverview {
        val data = server.get("/api/spaces/${slug.encodeURLParameter()}")
        val links = (data["links"] as? JsonArray).orEmpty().map {
            SpaceHomeLink(it.jsonObject.required("kind"), it.jsonObject.required("value"))
        }
        val space = data.space()
        val fallback = data.value("permission") == null && owner
        return SpaceOverview(if (fallback) space.copy(permission = "owner") else space, links)
    }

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

    override suspend fun reply(threadId: String, body: String) {
        server.send("/api/threads/${key(threadId)}/comments", buildJsonObject { put("body", body) })
    }

    override suspend fun resolve(threadId: String, resolved: Boolean) {
        val data = buildJsonObject { put("status", if (resolved) "resolved" else "open") }
        server.send("/api/threads/${key(threadId)}", data, HttpMethod.Patch)
    }

    override suspend fun revisions(id: String, actor: String?, from: String?, to: String?) =
        server.list(path(id) + "/revisions" + query("actor" to actor, "from" to from, "to" to to)).map { it.toRevision() }

    override suspend fun snapshot(id: String, revision: Long): ClientDocument {
        val current = open(id)
        val snapshot = server.get(path(id) + "/revisions/$revision")
        return current.copy(
            summary = current.summary.copy(title = snapshot.required("title"), path = snapshot.required("path")),
            revision = snapshot.required("revision").toLong(),
            permission = "read",
            blocks = snapshot.getValue("blocks").jsonArray.map { it.jsonObject.block() },
        )
    }

    override suspend fun diff(id: String, from: Long, to: Long?): ClientDiff {
        val result = server.get(path(id) + "/diff" + query("from" to from.toString(), "to" to to?.toString()))
        return ClientDiff(
            result.required("from").toLong(), result.required("to").toLong(), result.required("unified"),
            result.getValue("changes").jsonArray.map { it.jsonObject.blockDiff() },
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
