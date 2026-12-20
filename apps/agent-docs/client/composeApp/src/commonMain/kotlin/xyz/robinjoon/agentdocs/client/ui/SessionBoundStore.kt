package xyz.robinjoon.agentdocs.client.ui

import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ClientNotification
import xyz.robinjoon.agentdocs.client.ClientRevision
import xyz.robinjoon.agentdocs.client.ClientSpace
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.ClientThread
import xyz.robinjoon.agentdocs.client.ClientWorkspace
import xyz.robinjoon.agentdocs.client.RemoteOperation

/** Why a document call was refused while the screens and the store disagree about the account. */
const val SESSION_MOVED = "로그인 상태가 바뀌어 요청을 보내지 않았습니다. 다시 로그인하세요."

/** Why a document call was refused before the saved login was checked. */
const val SESSION_UNCHECKED = "저장된 로그인을 확인하는 중입니다. 잠시 후 다시 시도하세요."

/**
 * The store as the screens use it. Document calls run only while [blocked] has no reason against them and only
 * under the account the screens show; otherwise they are refused before reaching the store, so nothing is read
 * from or written to the local sample or another account by mistake. When the store ends up on a different
 * account than the screens, during a call or before it, [onMoved] lets the screens follow.
 */
internal class SessionBoundStore(
    private val base: ClientStore,
    private val blocked: () -> String?,
    private val shown: () -> String?,
    private val onMoved: () -> Unit,
) : ClientStore by base {
    private suspend fun <T> bound(call: suspend ClientWorkspace.() -> T): T {
        blocked()?.let { error(it) }
        val expected = shown()
        if (base.login != expected) {
            onMoved()
            error(SESSION_MOVED)
        }
        try {
            return base.call()
        } finally {
            if (base.login != expected) onMoved()
        }
    }

    override suspend fun <T> execute(operation: RemoteOperation<T>): T = bound { base.execute(operation) }
    override suspend fun home(): List<ClientSpace> = bound { home() }
    override suspend fun documents(space: String, trashed: Boolean): List<ClientSummary> = bound { documents(space, trashed) }
    override suspend fun search(query: String, space: String?): List<ClientSummary> = bound { search(query, space) }
    override suspend fun open(id: String): ClientDocument = bound { open(id) }
    override suspend fun create(space: String, path: String, title: String): ClientDocument = bound { create(space, path, title) }
    override suspend fun save(document: ClientDocument): ClientDocument = bound { save(document) }
    override suspend fun finalizeDocument(document: ClientDocument) = bound { finalizeDocument(document) }
    override suspend fun trash(id: String) = bound { trash(id) }
    override suspend fun untrash(id: String) = bound { untrash(id) }
    override suspend fun threads(id: String): List<ClientThread> = bound { threads(id) }
    override suspend fun comment(id: String, body: String, blockId: String?) = bound { comment(id, body, blockId) }
    override suspend fun reply(threadId: String, body: String) = bound { reply(threadId, body) }
    override suspend fun resolve(threadId: String, resolved: Boolean) = bound { resolve(threadId, resolved) }
    override suspend fun history(id: String): List<ClientRevision> = bound { history(id) }
    override suspend fun snapshot(id: String, revision: Long): ClientDocument = bound { snapshot(id, revision) }
    override suspend fun restore(document: ClientDocument, revision: Long): ClientDocument = bound { restore(document, revision) }
    override suspend fun recent(): List<ClientSummary> = bound { recent() }
    override suspend fun favorites(): List<ClientSummary> = bound { favorites() }
    override suspend fun isFavorite(id: String): Boolean = bound { isFavorite(id) }
    override suspend fun favorite(id: String, enabled: Boolean) = bound { favorite(id, enabled) }
    override suspend fun recordView(id: String) = bound { recordView(id) }
    override suspend fun editComment(commentId: String, body: String) = bound { editComment(commentId, body) }
    override suspend fun deleteComment(commentId: String) = bound { deleteComment(commentId) }
    override suspend fun inbox(unreadOnly: Boolean): List<ClientNotification> = bound { inbox(unreadOnly) }
    override suspend fun markRead(id: String) = bound { markRead(id) }
    override suspend fun markAllRead() = bound { markAllRead() }
    override suspend fun createSpace(name: String, slug: String, description: String): ClientSpace =
        bound { createSpace(name, slug, description) }
    override suspend fun destroy(id: String) = bound { destroy(id) }
}
