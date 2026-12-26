package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import kotlin.test.*
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonArray
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow

class SessionKeychainTest {
    private val origin = "https://docs.example"
    private val first = SavedSession(origin, "first").encode()
    private val rotated = SavedSession(origin, "rotated").encode()
    private val redirect = "xyz.robinjoon.agentdocs.client://oauth/callback"
    private val token = "c".repeat(43)
    private val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "session-test-${Uuid.random()}"

    private class Vault(var raw: String?) : SessionVault {
        var silent = 0
        var interactive = 0
        var writes = 0
        var clears = 0
        var locked = false
        var deny = false

        override fun readSilently(): String? {
            silent++
            if (locked) throw SessionUnlockRequired()
            return raw
        }

        override fun read(): String? {
            interactive++
            if (deny) throw SessionUnlockRequired()
            return raw
        }

        override fun write(value: String) {
            writes++
            raw = value
        }

        override fun clear() {
            clears++
            if (deny) throw SessionUnlockRequired()
            raw = null
        }

        fun counts() = listOf(silent, interactive, writes, clears)
    }

    private fun store(vault: Vault, gate: suspend (String) -> Unit = {}): Store {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            gate(path)
            val csrf = headersOf("Set-Cookie", "XSRF-TOKEN=fresh")
            when (path) {
                "/api/app-login/csrf" -> respond("", HttpStatusCode.NoContent, csrf)
                "/api/app-login/start" -> respond("""{"issuer":"$origin","requestId":"$token"}""")
                "/api/app-login/exchange" -> respond("", HttpStatusCode.NoContent, headersOf("Set-Cookie", "agent_docs_session=new"))
                "/api/me" -> respond("""{"login":"sample","owner":false}""", headers = csrf)
                "/api/spaces" -> respond("[]")
                "/api/documents/doc" -> respond(DOC)
                "/api/documents/doc/content" -> {
                    assertEquals(HttpMethod.Put, request.method)
                    respond("""{"version":2,"revision":2,"blocks":$BLOCKS}""")
                }
                "/api/documents/doc/events" -> respond("event:invalidate\ndata:{}\n\n", headers = headersOf("Content-Type", "text/event-stream"))
                "/api/inbox/read-all", "/logout" -> respond("", HttpStatusCode.NoContent)
                "/api/navigation/recent" -> respond("""{"documents":[]}""", headers = headersOf("Set-Cookie", "agent_docs_session=rotated"))
                else -> error("알 수 없는 테스트 경로입니다.")
            }
        }
        return Store(root.toString(), HttpClient(engine) { followRedirects = false }, vault)
    }

    private suspend fun Store.complete(attempt: BrowserLogin) =
        completeLogin(attempt, "$redirect?code=$token&state=${attempt.state}")

    @AfterTest
    fun cleanup() {
        if (systemFiles.exists(root)) systemFiles.deleteRecursively(root)
    }

    @Test
    fun denialRequiresExplicitUnlockAndRoutineAccessNeverTouchesVault() = runTest {
        val vault = Vault(first).apply { locked = true; deny = true }
        val store = store(vault)
        try {
            assertFailsWith<SessionUnlockRequired> { store.restoreSession() }
            assertEquals(listOf(1, 0, 0, 0), vault.counts())
            assertFailsWith<SessionUnlockRequired> { store.unlockSession() }
            assertNull(store.login)
            assertTrue(vault.raw == first)
            vault.deny = false
            assertEquals(SessionRestore.RESTORED, store.unlockSession())
            assertEquals(listOf(1, 2, 0, 0), vault.counts())
            repeat(3) {
                store.home()
                store.markAllRead()
                val doc = store.openFlow("doc")
                assertEquals(2L, store.saveFlow(doc, doc.blocks).version)
                assertEquals("invalidate", store.documentEvents("doc").first().type)
            }
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
        } finally {
            store.close()
        }
        assertEquals(listOf(1, 2, 0, 0), vault.counts())
        assertTrue(vault.raw == first)
    }

    @Test
    fun silentReadCachedAfterNetworkErrorAndOnlyChangedCookiesAreWritten() = runTest {
        val vault = Vault(first)
        var offline = true
        val store = store(vault) { if (offline) error("offline") }
        try {
            assertFails { store.restoreSession() }
            offline = false
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            repeat(4) { store.recent() }
            assertTrue(vault.raw == rotated)
            assertEquals(listOf(1, 0, 1, 0), vault.counts())
            vault.deny = true
            assertFailsWith<SessionUnlockRequired> { store.logout() }
            assertNull(store.login)
            assertTrue(vault.raw == rotated)
            vault.deny = false
            store.logout()
            store.logout()
            assertEquals(listOf(1, 0, 1, 2), vault.counts())
            assertNull(vault.raw)
        } finally {
            store.close()
        }
    }

    @Test
    fun concurrentLogoutWhileRotatingCannotResurrectSession() = runTest {
        val vault = Vault(first)
        val wait = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val older = store(vault) {
            if (it == "/api/navigation/recent") {
                wait.complete(Unit)
                resume.await()
            }
        }
        val latest = store(vault)
        try {
            older.restoreSession()
            latest.restoreSession()
            val stale = async { runCatching { older.recent() } }
            wait.await()
            latest.logout()
            resume.complete(Unit)
            assertTrue(stale.await().exceptionOrNull() is SessionChanged)
            assertNull(older.login)
            assertFails { older.markAllRead() }
            assertTrue(!systemFiles.exists(root / "workspace.json"))
            assertEquals(listOf(2, 0, 0, 1), vault.counts())
            assertNull(vault.raw)
        } finally {
            older.close()
            latest.close()
        }
    }

    @Test
    fun registrationDoesNotReadCredentialsAndDetectsReplacementEvenAfterLogout() = runTest {
        val vault = Vault(null)
        val older = store(vault)
        val latest = store(vault)
        try {
            older.cancelLogin(older.startLogin(origin, redirect))
            val stale = older.startLogin(origin, redirect)
            latest.complete(latest.startLogin(origin, redirect))
            latest.logout()
            assertFailsWith<SessionChanged> { older.complete(stale) }
            assertNull(older.login)
            assertNull(vault.raw)
            assertEquals(listOf(0, 0, 1, 1), vault.counts())
            val marker = systemFiles.read(root / "session-lock" / "generation") { readUtf8() }
            assertNotNull(Uuid.parseOrNull(marker))
        } finally {
            older.close()
            latest.close()
        }
    }

    @Test
    fun legacyJsonAndConcurrentRestoreDoNotCauseExtraReadsOrWrites() = runTest {
        val vault = Vault("""{ "cookie": "first", "origin": "$origin" }""")
        val store = store(vault)
        try {
            val automatic = async { store.restoreSession() }
            val manual = async { store.unlockSession() }
            assertEquals(SessionRestore.RESTORED, automatic.await())
            assertEquals(SessionRestore.RESTORED, manual.await())
            assertEquals(1, vault.silent + vault.interactive)
            assertEquals(0, vault.writes)
            assertEquals(0, vault.clears)
        } finally {
            store.close()
        }
    }

    @Test
    fun anotherWindowSigningInInvalidatesCachedRequestsWithoutReadingTheNewSecret() = runTest {
        val vault = Vault(first)
        val old = store(vault)
        val latest = store(vault)
        try {
            old.restoreSession()
            latest.complete(latest.startLogin(origin, redirect))
            val replacement = vault.raw
            assertFailsWith<SessionChanged> { old.markAllRead() }
            assertFails { old.markAllRead() }
            old.logout()
            assertTrue(vault.raw == replacement && replacement != first)
            assertEquals(listOf(1, 0, 1, 0), vault.counts())
            latest.home()
        } finally {
            old.close()
            latest.close()
        }
    }

    private companion object {
        val BLOCKS = JsonArray(newFlow("phone", "M")).toString()
        val DOC = """{"id":"doc","type":"flow","path":"p","title":"문서","permission":"edit","status":"draft","version":1,"revision":1,"blocks":$BLOCKS,"tags":[],"space":{"slug":"s"}}"""
    }
}
