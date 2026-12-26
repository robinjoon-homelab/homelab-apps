package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.observer.ResponseObserver
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import xyz.robinjoon.agentdocs.client.editor.flow.*
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// AGENT_DOCS_TEST_JAR에 서버 JAR의 절대 경로를 지정하고 :shared:desktopTest --rerun으로 실행한다.
class BrowserContractTest {
    @Test
    fun githubMemberEditsAndSignsOut() {
        val jar = System.getenv("AGENT_DOCS_TEST_JAR")
        assumeTrue("테스트용 서버 JAR을 지정하지 않았습니다.", !jar.isNullOrBlank())
        LoopbackServer(File(requireNotNull(jar))).use { server ->
            server.start()
            val web = server.webSession()
            val issuedCookie = AtomicReference<String>()
            val http = HttpClient {
                followRedirects = false
                install(HttpTimeout) { requestTimeoutMillis = 15_000 }
                install(ResponseObserver) {
                    onResponse { response ->
                        if (response.call.request.url.encodedPath.endsWith("/exchange")) {
                            response.headers.getAll(HttpHeaders.SetCookie)
                                ?.firstOrNull { it.startsWith("agent_docs_session=") }
                                ?.substringBefore(';')?.let(issuedCookie::set)
                        }
                    }
                }
            }
            val vault = MemorySessionVault()
            val store = Store(server.clientDirectory, http, vault, server.origin)
            try {
                runBlocking {
                    verifySession(server, store)
                    store.close()
                    verifyRestart(server, vault)
                }
                server.verifyLogout(requireNotNull(issuedCookie.get()), web)
                runBlocking { verifyOffline(server) }
            } finally {
                store.close()
            }
        }
    }

    private suspend fun verifySession(server: LoopbackServer, store: ClientStore) {
        val android = "xyz.robinjoon.agentdocs.client://oauth/callback"
        val cancelled = store.startLogin(server.origin, android)
        val denied = server.callback(cancelled, "cancel")
        assertFailsWith<IllegalStateException> { store.completeLogin(cancelled, denied) }
        assertNull(store.login)
        val rejected = store.startLogin(server.origin, android)
        val failure = server.callback(rejected, "uninvited")
        val message = assertFailsWith<IllegalStateException> { store.completeLogin(rejected, failure) }.message
        assertTrue(message.orEmpty().contains("스페이스 초대"))
        assertNull(store.login)
        val login = store.startLogin(server.origin, "http://127.0.0.1:52401/oauth/callback")
        val callback = server.callback(login, "fixture")
        store.completeLogin(login, callback)
        assertFailsWith<IllegalStateException> { store.completeLogin(login, callback) }
        assertTrue(store.owner)
        assertEquals("fixture", store.login)
        assertTrue(store.home().isEmpty())
    }

    private suspend fun verifyRestart(server: LoopbackServer, vault: MemorySessionVault) {
        fun reopen() = Store(server.clientDirectory, vault = vault, testOrigin = server.origin)
        val restored = reopen()
        val stale = MemorySessionVault(vault.saved)
        try {
            assertEquals(SessionRestore.RESTORED, restored.restoreSession())
            assertEquals("fixture", restored.login)
            assertTrue(restored.owner)
            verifyWrites(server, restored)
        } finally {
            restored.close()
        }
        val afterLogout = reopen()
        val revoked = Store(server.clientDirectory, vault = stale, testOrigin = server.origin)
        try {
            assertEquals(SessionRestore.NONE, afterLogout.restoreSession())
            assertEquals(SessionRestore.EXPIRED, revoked.restoreSession())
            assertNull(stale.saved)
        } finally {
            afterLogout.close()
            revoked.close()
        }
    }

    private suspend fun verifyOffline(server: LoopbackServer) {
        val vault = MemorySessionVault()
        fun reopen() = Store(server.clientDirectory, vault = vault, testOrigin = server.origin)
        val active = reopen()
        val retry = reopen()
        try {
            val login = active.startLogin(server.origin, "xyz.robinjoon.agentdocs.client://oauth/callback")
            active.completeLogin(login, server.callback(login, "fixture"))
            val saved = requireNotNull(vault.saved)
            server.stop()
            assertFailsWith<IllegalStateException> { retry.restoreSession() }
            assertTrue(vault.saved == saved)
            assertNull(retry.login)
            assertFailsWith<IllegalStateException> { active.logout() }
            assertEquals(SessionRestore.NONE, retry.restoreSession())
        } finally {
            active.close()
            retry.close()
        }
    }

    private suspend fun verifyWrites(server: LoopbackServer, store: ClientStore) {
        store.createSpace("임시 공간", "fixture", "테스트용")
        val space = store.home().single()
        assertTrue(space.canEdit)
        assertTrue(store.documents(space.slug).isEmpty())
        val doc = store.createFlow(space.slug, "첫 문서", "guides/문서", newFlow("phone", "M"), UUID.randomUUID().toString())
        // 앞부분 경로인 guides에 빈 문서를 만들지 않는다.
        assertEquals(listOf(doc.id), store.documents(space.slug).map { it.id })
        val saved = verifyEdits(store, doc)
        withTimeout(10_000) { assertEquals("invalidate", store.documentEvents(saved.id).first().type) }
        assertTrue(store.activity(space.slug, actorKind = "human").isNotEmpty())
        assertTrue(store.searchTitles("변경한").any { it.id == saved.id })
        verifyComments(store, saved)
        verifyHistory(store, saved)
        store.trash(saved.id)
        assertEquals(saved.id, store.documents(space.slug, true).single().id)
        store.untrash(saved.id)
        assertTrue(store.documents(space.slug, true).isEmpty())
        store.logout()
        assertNull(store.login)
        assertFalse(File(server.clientDirectory).exists())
    }

    private suspend fun verifyEdits(store: ClientStore, doc: FlowDocument): FlowDocument {
        val screen = doc.blocks.models("screen").single().design.flowId
        val edited = store.saveFlow(doc, doc.blocks.modifyModel(screen) { it.field("name", "본문 예제") })
        val header = edited.header
        val saved = store.updateFlowHeader(edited, header.copy(
            summary = header.summary.copy(title = "변경한 제목", path = "guides/옮김"), tags = listOf("샘플"), assignee = "fixture",
        ))
        store.finalizeDocument(saved.header)
        val current = store.openFlow(doc.id)
        assertEquals("변경한 제목", current.title)
        assertEquals("guides/옮김", current.path)
        assertEquals("fixture", current.assignee)
        assertEquals(listOf("샘플"), current.tags)
        assertEquals("본문 예제", current.blocks.models("screen").single().design.str("name"))
        assertFailsWith<ClientConflict> { store.saveFlow(doc, doc.blocks) }
        assertEquals(current.id, store.search("본문", doc.space).first().id)
        store.recordView(doc.id)
        assertEquals(doc.id, store.recent().first().id)
        store.favorite(doc.id, true)
        assertTrue(store.isFavorite(doc.id))
        assertEquals(doc.id, store.favorites().single().id)
        return current
    }

    private suspend fun verifyComments(store: ClientStore, doc: FlowDocument) {
        val screen = doc.blocks.models("screen").single().flowId
        store.flowComment(doc, screen, null, "질문")
        val thread = store.flowThreads(doc).single().thread
        assertEquals(screen, thread.blockId)
        assertEquals("fixture", thread.comments.single().author)
        assertFalse(thread.comments.single().agent)
        assertTrue(thread.own && thread.comments.single().own)
        assertEquals(thread.id, store.spaceThreads(store.home().single().id).single().id)
        store.reply(thread.id, "답변")
        store.resolve(thread.id, true)
        val resolved = store.threads(doc.id).single()
        assertEquals("resolved", resolved.status)
        assertEquals(listOf("질문", "답변"), resolved.comments.map { it.body })
        assertTrue(store.inbox(false).isEmpty())
        assertEquals(0, store.unreadCount())
    }

    private suspend fun verifyHistory(store: ClientStore, doc: FlowDocument) {
        val history = store.revisions(doc.id, "human")
        assertTrue(history.size >= 2)
        val first = history.minOf { it.revision }
        val latest = history.maxOf { it.revision }
        assertEquals("검토본", store.nameRevision(doc.id, latest, "검토본"))
        assertEquals("검토본", store.revisions(doc.id).first { it.revision == latest }.name)
        val screen = doc.blocks.models("screen").single()
        val diff = store.diff(doc.id, first, latest)
        assertTrue(diff.unified.contains("본문"))
        assertEquals(screen, diff.changes.single { it.blockId == screen.flowId }.after)
        assertEquals(doc.blocks, store.snapshot(doc.id, latest).blocks)
        val restored = store.restore(store.open(doc.id), first)
        assertEquals("새 화면", restored.blocks.models("screen").single().design.str("name"))
        assertEquals("첫 문서", restored.title)
        assertEquals("guides/옮김", restored.summary.path)
        val partial = store.restoreBlock(restored, latest, screen.flowId)
        assertEquals(screen, partial.blocks.models("screen").single())
    }
}
