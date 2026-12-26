package xyz.robinjoon.agentdocs.client.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.editor.flow.FlowBlocks
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow

fun document(
    blocks: FlowBlocks = newFlow("phone", "M"),
    revision: Long = 1,
    permission: String = "edit",
) = ClientDocument(ClientSummary("d1", "team", "guides/doc", "문서"), revision, revision, permission, blocks)

fun summary(path: String, title: String = path.substringAfterLast('/'), id: String = path) =
    ClientSummary(id = id, space = "team", path = path, title = title, updatedAt = "2026-12-20T00:00:00Z", updatedBy = "sample-editor")

/** A screen of a flow document as versions before 4 stored it, which history shows by its name. */
fun screenBlock(id: String, name: String) = buildJsonObject {
    put("id", id)
    put("type", "flowScreen")
    put("name", name)
}

/** The open screen's input and the server it is saved to: a save sends what was typed meanwhile too. */
class TypedInput(private val scope: CoroutineScope) {
    var text = ""
        private set
    val saves = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null

    /** The server refuses the save, as it does when the document changed elsewhere. */
    var refuses = false
    var failWith: Exception? = null
    private val lock = Mutex()

    fun type(next: String) {
        text = next
    }

    private suspend fun save(): Boolean = lock.withLock {
        while (text != saves.lastOrNull().orEmpty()) {
            val sent = text
            gate?.await()
            failWith?.let { throw it }
            if (refuses) return@withLock false
            saves += sent
        }
        true
    }

    val guard = InputGuard(save = ::save, startSave = { scope.launch { save() } }, problem = { "" }, copy = {})
}
