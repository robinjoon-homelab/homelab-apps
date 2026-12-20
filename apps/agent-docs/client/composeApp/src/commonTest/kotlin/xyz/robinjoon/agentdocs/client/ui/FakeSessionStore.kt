package xyz.robinjoon.agentdocs.client.ui

import kotlinx.coroutines.CompletableDeferred
import xyz.robinjoon.agentdocs.client.BrowserLogin
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ClientNotification
import xyz.robinjoon.agentdocs.client.ClientRevision
import xyz.robinjoon.agentdocs.client.ClientSpace
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.ClientThread
import xyz.robinjoon.agentdocs.client.SessionRestore
import xyz.robinjoon.agentdocs.client.SessionUnlockRequired

/**
 * A store with a made-up saved login, no device store and no server. It keeps the shared store's rules the
 * screens rely on: a check that fails keeps the saved login, an expired one is deleted, a login lost while in
 * use holds back every document call until logout, and a logout whose deletion fails keeps the login for a retry.
 */
class FakeSessionStore(
    /** Account name of the login saved on the "device", or null for a first launch. */
    var saved: String? = null,
) {
    var savedExpired = false
    var restoreFailure: Exception? = null
    var restoreGate: CompletableDeferred<Unit>? = null
    var restoreCalls = 0
        private set

    /** The keychain refuses a silent read, as macOS does before the user allowed this app; the login is kept. */
    var keychainLocked = false

    /** The user cancels or refuses the system prompt that [ClientStore.unlockSession] stands for. */
    var declineUnlock = false
    var unlockGate: CompletableDeferred<Unit>? = null

    /** Times the system prompt would have been shown. Only an explicit unlock may raise it. */
    var unlockCalls = 0
        private set
    var logoutFailure: Exception? = null
    var logoutCalls = 0
        private set

    /** The signed-in account is the server's account owner; a signed-in account is a member by default. */
    var ownerAccount = false

    /** The next document call ends the login, as an expiry noticed by the server does. */
    var expireOnNextCall = false

    /** Document calls that reached the store, as "account:call" or "local:call". */
    val calls = mutableListOf<String>()

    private var account: String? = null
    private var disconnected = false

    val store: ClientStore = object : ClientStore {
        override val server get() = account?.let { "https://docs.test" }
        override val owner get() = account == null || ownerAccount
        override val login get() = account

        override suspend fun restoreSession(): SessionRestore {
            restoreCalls++
            restoreGate?.await()
            if (keychainLocked) throw SessionUnlockRequired()
            return answer()
        }

        override suspend fun unlockSession(): SessionRestore {
            unlockCalls++
            unlockGate?.await()
            if (declineUnlock) throw SessionUnlockRequired()
            keychainLocked = false
            return answer()
        }

        private fun answer(): SessionRestore {
            restoreFailure?.let { throw it }
            val name = saved ?: return SessionRestore.NONE
            if (savedExpired) {
                saved = null
                return SessionRestore.EXPIRED
            }
            account = name
            return SessionRestore.RESTORED
        }

        override suspend fun logout() {
            logoutCalls++
            account = null
            disconnected = false
            logoutFailure?.let { throw it }
            saved = null
        }

        override suspend fun startLogin(server: String, redirectUri: String): BrowserLogin = error("unused")
        override suspend fun completeLogin(login: BrowserLogin, callbackUri: String) = error("unused")
        override suspend fun cancelLogin(login: BrowserLogin) = error("unused")
        override fun close() {}

        override suspend fun home(): List<ClientSpace> = access("home") {
            if (account == null) listOf(ClientSpace("local", "로컬 샘플", "owner")) else listOf(ClientSpace("team", "팀 문서", "edit"))
        }
        override suspend fun documents(space: String, trashed: Boolean): List<ClientSummary> = access("documents:$space") { emptyList() }
        override suspend fun search(query: String, space: String?): List<ClientSummary> = access("search") { emptyList() }
        override suspend fun open(id: String): ClientDocument = access("open:$id") { document(listOf(paragraph("b1", "본문"))) }
        override suspend fun create(space: String, path: String, title: String): ClientDocument =
            access("create:$space") { document(emptyList(), title = title, path = path) }
        override suspend fun save(document: ClientDocument): ClientDocument =
            access("save:${document.id}") { document.copy(version = document.version + 1) }
        override suspend fun finalizeDocument(document: ClientDocument) = access("finalize") {}
        override suspend fun trash(id: String) = access("trash") {}
        override suspend fun untrash(id: String) = access("untrash") {}
        override suspend fun threads(id: String): List<ClientThread> = access("threads") { emptyList() }
        override suspend fun comment(id: String, body: String, blockId: String?) = access("comment") {}
        override suspend fun reply(threadId: String, body: String) = access("reply") {}
        override suspend fun resolve(threadId: String, resolved: Boolean) = access("resolve") {}
        override suspend fun history(id: String): List<ClientRevision> = access("history") { emptyList() }
        override suspend fun snapshot(id: String, revision: Long): ClientDocument = error("unused")
        override suspend fun restore(document: ClientDocument, revision: Long): ClientDocument = error("unused")
        override suspend fun recent(): List<ClientSummary> = access("recent") { emptyList() }
        override suspend fun favorites(): List<ClientSummary> = access("favorites") { emptyList() }
        override suspend fun isFavorite(id: String): Boolean = access("isFavorite") { false }
        override suspend fun favorite(id: String, enabled: Boolean) = access("favorite") {}
        override suspend fun recordView(id: String) = access("recordView") {}
        override suspend fun editComment(commentId: String, body: String) = access("editComment") {}
        override suspend fun deleteComment(commentId: String) = access("deleteComment") {}
        override suspend fun inbox(unreadOnly: Boolean): List<ClientNotification> = access("inbox") { emptyList() }
        override suspend fun markRead(id: String) = access("markRead") {}
        override suspend fun markAllRead() = access("markAllRead") {}
        override suspend fun createSpace(name: String, slug: String, description: String): ClientSpace = error("unused")
        override suspend fun destroy(id: String) = access("destroy") {}
    }

    private fun <T> access(name: String, result: () -> T): T {
        check(!disconnected) { "로그인 상태가 변경됐습니다. 다시 로그인하거나 로그아웃 후 로컬 문서를 여세요." }
        calls += "${account ?: "local"}:$name"
        if (account != null && expireOnNextCall) {
            expireOnNextCall = false
            account = null
            saved = null
            disconnected = true
            error("로그인 세션이 만료됐습니다. 다시 로그인하세요.")
        }
        return result()
    }

    /** A login finished elsewhere in the app, as LoginFlow leaves the store after the browser came back. */
    fun signIn(name: String) {
        account = name
        saved = name
        disconnected = false
    }
}
