package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

internal class Store(
    directory: String,
    private val client: HttpClient = HttpClient {
        followRedirects = false
        install(HttpTimeout) { requestTimeoutMillis = 30_000 }
    },
    vault: SessionVault? = null,
    private val testOrigin: String? = null,
) : ClientStore {
    init {
        // 루프백 통합 테스트의 HTTP 예외가 플랫폼 자격 증명에 적용되지 않도록 한다.
        require(testOrigin == null || vault != null)
    }

    @Volatile
    private var closed = false
    private val local = LocalFile(directory)
    private val storage = SessionStorage(directory, vault)
    private var baseline: SessionSnapshot? = null
    private var observed = false
    // 원격 화면에서 시작된 재시도가 로컬 문서를 만들지 않도록 명시적 전환을 기다린다.
    private var disconnected = false
    private val mutex = Mutex()
    private var pending: LoginAttempt? = null
    @Volatile
    private var remote: RemoteWorkspace? = null

    override val login get() = remote?.login
    override val owner get() = remote?.owner ?: true
    override val server get() = remote?.server?.origin

    override suspend fun restoreSession() = restore(interactive = false)

    override suspend fun unlockSession() = restore(interactive = true)

    private suspend fun restore(interactive: Boolean) = locked {
        check(pending == null) { "로그인이 진행 중입니다." }
        if (remote != null) {
            try {
                storage.verify(checkNotNull(baseline))
                return@locked SessionRestore.RESTORED
            } catch (changed: SessionChanged) {
                disconnect()
                throw changed
            }
        }
        val snapshot = storage.read(interactive, baseline)
        baseline = snapshot
        observed = true
        val raw = snapshot.value ?: return@locked SessionRestore.NONE
        val saved = SavedSession.decode(raw)
        // 기존 JSON의 공백이나 필드 순서만 달라졌다면 키체인을 다시 쓰지 않는다.
        val normalized = SessionSnapshot(saved.encode(), snapshot.generation)
        val connection = Server(client, saved.origin, testOrigin)
        try {
            activate(connection.restore(saved), normalized)
            SessionRestore.RESTORED
        } catch (_: SessionExpired) {
            forgetSession(snapshot)
            SessionRestore.EXPIRED
        }
    }

    private fun disconnect() {
        disconnected = true
        remote = null
        baseline = null
    }

    private suspend fun activate(workspace: RemoteWorkspace, expected: SessionSnapshot) {
        check(!closed) { "저장소가 닫혔습니다." }
        val saved = storage.replace(expected, workspace.server.saved())
        check(!closed) { "저장소가 닫혔습니다." }
        baseline = saved
        disconnected = false
        remote = workspace
    }

    override suspend fun startLogin(server: String, redirectUri: String) = locked {
        check(remote == null) { "먼저 로그아웃하세요." }
        pending = null
        observed = true
        val attempt = LoginAttempt.begin(Server(client, server, testOrigin), redirectUri, storage)
        pending = attempt
        attempt.login
    }

    override suspend fun completeLogin(login: BrowserLogin, callbackUri: String) = locked {
        val attempt = pending?.takeIf { it.login === login } ?: error("로그인을 다시 시작하세요.")
        pending = null
        val workspace = attempt.complete(callbackUri)
        try {
            activate(workspace, attempt.expectedSession)
        } catch (failure: Exception) {
            runCatching { workspace.server.logout() }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }

    override suspend fun cancelLogin(login: BrowserLogin) = locked {
        if (pending?.login === login) pending = null
    }

    private suspend fun forgetSession(expected: SessionSnapshot?) {
        try {
            if (expected?.value != null) storage.replace(expected, null)
        } catch (changed: SessionChanged) {
            baseline = null
            throw changed
        }
        baseline = null
    }

    override suspend fun logout() = locked {
        pending = null
        val previous = remote
        remote = null
        disconnected = false
        val stored = if (observed) baseline else storage.read()
        observed = true
        baseline = stored
        val deletion = runCatching { forgetSession(stored) }
        val invalidation = runCatching {
            if (previous != null) {
                previous.server.logout()
            } else if (stored?.value != null && deletion.isSuccess) {
                val session = SavedSession.decode(stored.value)
                Server(client, session.origin, testOrigin).revoke(session)
            }
        }
        deletion.getOrThrow()
        invalidation.getOrThrow()
    }

    override fun close() {
        closed = true
        baseline = null
        pending = null
        remote = null
        client.close()
    }

    private suspend fun <T> locked(operation: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                check(!closed) { "저장소가 닫혔습니다." }
                operation()
            }
        }

    private suspend fun <T> access(operation: suspend ClientWorkspace.() -> T): T {
        val expected = remote
        return locked {
            check(expected === remote) { "로그인 상태가 변경됐습니다." }
            check(!disconnected) { "로그인 상태가 변경됐습니다. 다시 로그인하거나 로그아웃 후 로컬 문서를 여세요." }
            if (expected == null) return@locked local.access(operation)
            try {
                val snapshot = checkNotNull(baseline)
                storage.verify(snapshot)
                val result = operation(expected)
                activate(expected, snapshot)
                result
            } catch (expired: SessionExpired) {
                disconnected = true
                remote = null
                forgetSession(baseline)
                throw expired
            } catch (changed: SessionChanged) {
                disconnect()
                throw changed
            }
        }
    }

    override suspend fun <T> execute(operation: RemoteOperation<T>): T {
        check(remote != null) { "서버 로그인이 필요합니다." }
        return access {
            val workspace = this as? RemoteWorkspace ?: error("서버 로그인이 필요합니다.")
            operation.block(workspace.server)
        }
    }

    override suspend fun home(): List<ClientSpace> =
        access { home() }

    override suspend fun documents(space: String, trashed: Boolean): List<ClientSummary> =
        access { documents(space, trashed) }

    override suspend fun search(query: String, space: String?): List<ClientSummary> =
        access { search(query, space) }

    override suspend fun open(id: String): ClientDocument =
        access { open(id) }

    override suspend fun create(space: String, path: String, title: String): ClientDocument =
        access { create(space, path, title) }

    override suspend fun save(document: ClientDocument): ClientDocument =
        access { save(document.forStorage()) }

    override suspend fun finalizeDocument(document: ClientDocument) =
        access { finalizeDocument(document) }

    override suspend fun trash(id: String) =
        access { trash(id) }

    override suspend fun untrash(id: String) =
        access { untrash(id) }

    override suspend fun threads(id: String): List<ClientThread> =
        access { threads(id) }

    override suspend fun comment(id: String, body: String, blockId: String?) =
        access { comment(id, body, blockId) }

    override suspend fun reply(threadId: String, body: String) =
        access { reply(threadId, body) }

    override suspend fun resolve(threadId: String, resolved: Boolean) =
        access { resolve(threadId, resolved) }

    override suspend fun history(id: String): List<ClientRevision> =
        access { history(id) }

    override suspend fun snapshot(id: String, revision: Long): ClientDocument =
        access { snapshot(id, revision) }

    override suspend fun restore(document: ClientDocument, revision: Long): ClientDocument =
        access { restore(document, revision) }

    override suspend fun recent(): List<ClientSummary> =
        access { recent() }

    override suspend fun favorites(): List<ClientSummary> =
        access { favorites() }

    override suspend fun isFavorite(id: String): Boolean =
        access { isFavorite(id) }

    override suspend fun favorite(id: String, enabled: Boolean) =
        access { favorite(id, enabled) }

    override suspend fun recordView(id: String) =
        access { recordView(id) }

    override suspend fun editComment(commentId: String, body: String) =
        access { editComment(commentId, body) }

    override suspend fun deleteComment(commentId: String) =
        access { deleteComment(commentId) }

    override suspend fun inbox(unreadOnly: Boolean): List<ClientNotification> =
        access { inbox(unreadOnly) }

    override suspend fun markRead(id: String) =
        access { markRead(id) }

    override suspend fun markAllRead() =
        access { markAllRead() }

    override suspend fun createSpace(name: String, slug: String, description: String): ClientSpace =
        access { createSpace(name, slug, description) }

    override suspend fun destroy(id: String) =
        access { destroy(id) }

}
