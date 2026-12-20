package xyz.robinjoon.agentdocs.client

import kotlinx.serialization.Serializable
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

@Serializable
data class ClientSpace(
    val slug: String,
    val name: String,
    val permission: String,
    val id: String = "",
    val description: String = "",
    val archivedAt: String? = null,
    val documentCount: Int = 0,
    val lastActivityAt: String? = null,
) {
    val archived get() = archivedAt != null
    val canEdit get() = permission in setOf("edit", "owner")
}

@Serializable
data class ClientSummary(
    val id: String,
    val space: String,
    val path: String,
    val title: String,
    val type: String = "doc",
    val snippet: String = "",
    val kind: String = "title",
    val blockId: String? = null,
    val threadId: String? = null,
    val updatedAt: String = "",
    val status: String = "draft",
    val tags: List<String> = emptyList(),
    val assignee: String? = null,
    val revision: Long = 0,
    val version: Long = 0,
    val updatedBy: String = "",
    val updatedByLogin: String = "",
    val updatedByAgent: Boolean = false,
)

@Serializable
data class ClientBlockChange(
    val blockId: String, val actor: String, val agent: Boolean, val revision: Long, val at: String,
    /** The person's GitHub login; for an agent, the login it acted for. Empty when unknown. */
    val actorLogin: String = "",
)

@Serializable
data class ClientDocument(
    val summary: ClientSummary,
    val version: Long,
    val revision: Long,
    val permission: String,
    val blocks: List<@Serializable(with = StoredBlock::class) EditorBlock>,
    val status: String = "draft",
    val tags: List<String> = emptyList(),
    val updatedAt: String = "",
    val updatedBy: String = "",
    val assignee: String? = null,
    val blockChanges: List<ClientBlockChange> = emptyList(),
    @kotlinx.serialization.Transient val inputTrace: DataTrace? = null,
) {
    val id get() = summary.id
    val title get() = summary.title
    val canEdit get() = permission in setOf("edit", "owner") && summary.type == "doc"
    val canComment get() = permission in setOf("comment", "edit", "owner")
}

@Serializable
data class ClientComment(
    val author: String, val body: String, val id: String, val createdAt: String = "", val agent: Boolean = false,
    val own: Boolean = true, val editedAt: String? = null, val deleted: Boolean = false,
    /** The author's GitHub login; for an agent, the login it wrote for. Empty when unknown, as in the local sample. */
    val authorLogin: String = "",
)

@Serializable
data class ClientThread(
    val id: String, val comments: List<ClientComment>, val status: String,
    val blockId: String? = null, val quote: String? = null, val documentId: String = "",
    val own: Boolean = true, val detached: Boolean = false,
    val reactions: List<ClientReaction> = emptyList(), val linkedRevisions: List<Long> = emptyList(),
    val anchor: ClientAnchor = ClientAnchor("document"), val claim: String? = null,
    val suggestions: List<ClientSuggestion> = emptyList(), val updatedAt: String = "",
    val documentTitle: String = "", val documentPath: String = "",
)

@Serializable
data class ClientRevision(
    val revision: Long, val author: String, val summary: String, val createdAt: String,
    val agent: Boolean = false, val name: String? = null, val source: String = "",
    val changedBlockIds: List<String> = emptyList(), val threadIds: List<String> = emptyList(),
    val codeLinks: List<String> = emptyList(), val importTool: String? = null, val originalPath: String? = null,
    val actorLogin: String = "",
)

@Serializable
data class ClientNotification(
    val id: String, val documentId: String, val threadId: String?, val space: String, val title: String,
    val actor: String, val body: String, val createdAt: String, val read: Boolean,
    val kind: String = "", val actorAgent: String? = null, val actorLogin: String = "",
)

class ClientConflict(val membershipId: String? = null) : Exception("문서가 변경됐습니다. 초안을 보존하고 최신 내용을 확인하세요.")
class BrowserLogin internal constructor(
    val authorizationUrl: String,
    internal val redirectUri: String,
    internal val state: String,
)

fun ClientStore(directory: String): ClientStore = Store(directory)

class RemoteOperation<T> internal constructor(internal val block: suspend Server.() -> T)

internal suspend fun <T> ClientStore.withRemote(block: suspend Server.() -> T): T =
    execute(RemoteOperation(block))

interface ClientStore : ClientWorkspace {
    suspend fun <T> execute(operation: RemoteOperation<T>): T = error("서버 로그인이 필요합니다.")
    val server: String?
    val owner: Boolean
    val login: String?
    suspend fun restoreSession(): SessionRestore
    suspend fun unlockSession(): SessionRestore = restoreSession()
    suspend fun startLogin(server: String, redirectUri: String): BrowserLogin
    suspend fun completeLogin(login: BrowserLogin, callbackUri: String)
    suspend fun cancelLogin(login: BrowserLogin)
    suspend fun logout()
    fun close()
}

interface ClientWorkspace {
    suspend fun home(): List<ClientSpace>
    suspend fun documents(space: String, trashed: Boolean = false): List<ClientSummary>
    suspend fun search(query: String, space: String? = null): List<ClientSummary>
    suspend fun open(id: String): ClientDocument
    suspend fun create(space: String, path: String, title: String): ClientDocument
    suspend fun save(document: ClientDocument): ClientDocument
    suspend fun finalizeDocument(document: ClientDocument)
    suspend fun trash(id: String)
    suspend fun untrash(id: String)
    suspend fun threads(id: String): List<ClientThread>
    suspend fun comment(id: String, body: String, blockId: String? = null)
    suspend fun reply(threadId: String, body: String)
    suspend fun resolve(threadId: String, resolved: Boolean)
    suspend fun history(id: String): List<ClientRevision>
    suspend fun snapshot(id: String, revision: Long): ClientDocument
    suspend fun restore(document: ClientDocument, revision: Long): ClientDocument
    suspend fun recent(): List<ClientSummary>
    suspend fun favorites(): List<ClientSummary>
    suspend fun isFavorite(id: String): Boolean
    suspend fun favorite(id: String, enabled: Boolean)
    suspend fun recordView(id: String)
    suspend fun editComment(commentId: String, body: String)
    suspend fun deleteComment(commentId: String)
    suspend fun inbox(unreadOnly: Boolean): List<ClientNotification>
    suspend fun markRead(id: String)
    suspend fun markAllRead()
    suspend fun createSpace(name: String, slug: String, description: String): ClientSpace
    suspend fun destroy(id: String)
}
