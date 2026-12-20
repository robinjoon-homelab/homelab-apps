package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.observer.ResponseObserver
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import java.io.File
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
        val doc = store.create(space.slug, "문서", "첫 문서")
        assertEquals(doc.id, store.documents(space.slug).single().id)
        val saved = verifyEdits(store, doc)
        withTimeout(10_000) { assertEquals("invalidate", store.documentEvents(saved.id).first().type) }
        assertTrue(store.activity(space.slug, actorKind = "human").isNotEmpty())
        assertTrue(store.searchTitles("변경한").any { it.id == saved.id })
        assertTrue(store.backlinks(saved.id).isEmpty())
        verifyComments(store, saved)
        verifyHistory(store, saved)
        verifyFiles(store, space.slug)
        verifyTransfer(store, saved.id)
        store.trash(saved.id)
        assertEquals(saved.id, store.documents(space.slug, true).single().id)
        store.untrash(saved.id)
        assertTrue(store.documents(space.slug, true).isEmpty())
        store.logout()
        assertNull(store.login)
        assertFalse(File(server.clientDirectory).exists())
    }

    private suspend fun verifyEdits(store: ClientStore, doc: ClientDocument): ClientDocument {
        val block = EditorBlock("sample0001", "paragraph", """{"id":"sample0001","type":"paragraph","text":"본문 예제"}""")
        val saved = store.save(doc.copy(
            blocks = listOf(block), summary = doc.summary.copy(title = "변경한 제목"), tags = listOf("샘플"), assignee = "fixture",
        ))
        store.finalizeDocument(saved)
        val current = store.open(doc.id)
        assertEquals("변경한 제목", current.title)
        assertEquals("fixture", current.assignee)
        assertEquals(listOf("샘플"), current.tags)
        assertEquals("본문 예제", current.blocks.single().payload().value("text"))
        assertFailsWith<ClientConflict> { store.save(doc) }
        assertEquals(current.id, store.search("본문", doc.summary.space).first().id)
        store.recordView(doc.id)
        assertEquals(doc.id, store.recent().first().id)
        store.favorite(doc.id, true)
        assertTrue(store.isFavorite(doc.id))
        assertEquals(doc.id, store.favorites().single().id)
        return current
    }

    private suspend fun verifyComments(store: ClientStore, doc: ClientDocument) {
        store.comment(doc.id, "질문", doc.blocks.single().id)
        val thread = store.threads(doc.id).single()
        assertEquals(doc.blocks.single().id, thread.blockId)
        assertEquals("fixture", thread.comments.single().author)
        assertFalse(thread.comments.single().agent)
        assertTrue(thread.own && thread.comments.single().own)
        assertEquals(thread.id, store.spaceThreads(store.home().single().id).single().id)
        assertTrue(store.react(thread.id, "👍", true).reactions.single().own)
        assertTrue(store.react(thread.id, "👍", false).reactions.isEmpty())
        store.reply(thread.id, "답변")
        store.editComment(thread.comments.first().id, "수정한 질문")
        store.resolve(thread.id, true)
        val resolved = store.threads(doc.id).single()
        assertEquals("resolved", resolved.status)
        assertEquals(listOf("수정한 질문", "답변"), resolved.comments.map { it.body })
        store.deleteComment(resolved.comments.last().id)
        assertTrue(store.threads(doc.id).single().comments.last().body.isBlank())
        assertTrue(store.inbox(false).isEmpty())
        assertEquals(0, store.unreadCount())
        val note = store.commentAt(doc.id, "부분 인용", ClientAnchor("text", doc.blocks.single().id, "본문", 0, 2))
        assertEquals(2, note.anchor.end)
        assertEquals("document", store.reattach(note.id, ClientAnchor("document")).anchor.kind)
    }

    private suspend fun verifyHistory(store: ClientStore, doc: ClientDocument) {
        val history = store.history(doc.id)
        assertTrue(history.size >= 2)
        val latest = history.maxBy { it.revision }
        assertTrue(store.revisions(doc.id, "human").isNotEmpty())
        assertEquals("검토본", store.nameRevision(doc.id, latest.revision, "검토본"))
        assertEquals("검토본", store.history(doc.id).first { it.revision == latest.revision }.name)
        assertTrue(store.unifiedDiff(doc.id, history.minOf { it.revision }, latest.revision).contains("본문"))
        val changes = store.diff(doc.id, history.minOf { it.revision }, latest.revision)
        assertEquals(doc.blocks.single(), changes.changes.single().after)
        assertEquals(doc.blocks, store.snapshot(doc.id, latest.revision).blocks)
        val restored = store.restore(store.open(doc.id), history.minOf { it.revision })
        assertTrue(restored.blocks.isEmpty())
        assertEquals("첫 문서", restored.title)
        val partial = store.restoreBlock(restored, latest.revision, doc.blocks.single().id)
        assertEquals(doc.blocks, partial.blocks)
    }

    private suspend fun verifyFiles(store: ClientStore, space: String) {
        val files = listOf("folder/one.md", "folder/two.md").map {
            DataFile(it, "text/markdown", "# 문서 제목".encodeToByteArray())
        }
        val imported = store.importData(space, "Markdown", files)
        assertEquals(listOf("created", "created"), imported.map { it.status })
        val exported = store.exportData(space)
        assertTrue(exported.take(2).toByteArray().decodeToString() == "PK")
    }

    private suspend fun verifyTransfer(store: ClientStore, id: String) {
        val space = store.createSpace("두 번째", "second", "")
        val current = store.open(id)
        val moved = store.transfer(current, space.slug, "이동")
        assertEquals(space.slug, moved.summary.space)
        assertEquals(current.summary.space, store.transfer(moved, current.summary.space, current.summary.path).summary.space)
    }
}
