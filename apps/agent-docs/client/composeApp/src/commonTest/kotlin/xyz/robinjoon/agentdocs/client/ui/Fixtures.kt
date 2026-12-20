package xyz.robinjoon.agentdocs.client.ui

import kotlinx.coroutines.CompletableDeferred
import xyz.robinjoon.agentdocs.client.ClientConflict
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

fun paragraph(id: String, text: String) =
    EditorBlock(id, "paragraph", """{"id":"$id","type":"paragraph","text":"$text"}""")

fun document(
    blocks: List<EditorBlock>,
    version: Long = 1,
    permission: String = "edit",
    title: String = "문서",
    path: String = "guides/doc",
    status: String = "draft",
    tags: List<String> = emptyList(),
) = ClientDocument(
    summary = ClientSummary(id = "d1", space = "s", path = path, title = title),
    version = version,
    revision = version,
    permission = permission,
    blocks = blocks,
    status = status,
    tags = tags,
)

fun summary(path: String, title: String = path.substringAfterLast('/'), id: String = path) =
    ClientSummary(id = id, space = "s", path = path, title = title)

fun List<EditorBlock>.texts(): List<String> = map { it.text.substringAfter("\"text\":\"").substringBefore('"') }

/** Server stand-in: keeps the stored document and rejects saves whose base version is stale. */
class FakeServer(var stored: ClientDocument) {
    val saves = mutableListOf<ClientDocument>()
    var gate: CompletableDeferred<Unit>? = null
    var failWith: Exception? = null

    suspend fun save(document: ClientDocument): ClientDocument {
        gate?.await()
        failWith?.let { throw it }
        if (document.version != stored.version) throw ClientConflict()
        saves += document
        stored = document.copy(version = stored.version + 1, revision = stored.revision + 1)
        return stored
    }

    fun load(@Suppress("UNUSED_PARAMETER") id: String) = stored

    /** Another writer changes the document on the server. */
    fun changeElsewhere(change: (ClientDocument) -> ClientDocument) {
        stored = change(stored).copy(version = stored.version + 1)
    }
}
