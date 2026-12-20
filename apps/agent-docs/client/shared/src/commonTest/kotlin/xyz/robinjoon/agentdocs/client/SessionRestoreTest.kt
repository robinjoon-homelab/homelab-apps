package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class MemorySessionVault(saved: String? = null) : SessionVault, SessionGeneration {
    override var generation = kotlin.uuid.Uuid.random().toString()
    private var raw = saved
    var saved: String?
        get() = raw
        set(value) {
            // 직접 값 대입은 다른 프로세스의 교체를 재현한다.
            generation = kotlin.uuid.Uuid.random().toString()
            raw = value
        }
    var unavailable = false
    var readOnly = false

    override fun read(): String? {
        check(!unavailable)
        return saved
    }

    override fun write(value: String) {
        check(!readOnly)
        raw = value
    }

    override fun clear() {
        check(!readOnly)
        raw = null
    }
}

class SessionRestoreTest {
    private val origin = "https://docs.example"
    private val original = SavedSession(origin, "first").encode()
    private val me = """{"login":"sample","owner":false,"agent":null}"""

    private fun store(vault: MemorySessionVault, engine: MockEngine) =
        Store("unused", HttpClient(engine) { followRedirects = false }, vault)

    @Test
    fun freshCsrfAndRotatedSessionSurviveClose() = runTest {
        val vault = MemorySessionVault(original)
        val engine = MockEngine { request ->
            check(request.url.host == "docs.example")
            val cookies = request.headers[HttpHeaders.Cookie].orEmpty()
            if (request.url.encodedPath == "/api/me") {
                check(cookies == "agent_docs_session=first")
                respond(me, headers = headersOf("Set-Cookie", listOf("agent_docs_session=second; Max-Age=120", "XSRF-TOKEN=fresh")))
            } else {
                check(request.headers["X-XSRF-TOKEN"] == "fresh")
                check("agent_docs_session=second" in cookies)
                respond("", HttpStatusCode.NoContent)
            }
        }
        val store = store(vault, engine)
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            assertEquals("sample", store.login)
            store.markAllRead()
        } finally {
            store.close()
        }
        assertTrue(vault.saved == SavedSession(origin, "second").encode())
    }

    @Test
    fun authenticationFailureAndCookieDeletionClearVault() = runTest {
        for (cookie in listOf(null, "agent_docs_session=old; Max-Age=0", "agent_docs_session=; Path=/",
            "agent_docs_session=old; Expires=Thu, 01 Jan 1970 00:00:00 GMT")) {
            val vault = MemorySessionVault(original)
            val store = store(vault, MockEngine {
                if (cookie == null) respond("", HttpStatusCode.Unauthorized)
                else respond(me, headers = headersOf("Set-Cookie", cookie))
            })
            try {
                assertEquals(SessionRestore.EXPIRED, store.restoreSession())
                assertEquals(SessionRestore.NONE, store.restoreSession())
                assertNull(store.login)
            } finally {
                store.close()
            }
        }
    }

    @Test
    fun transientErrorsAndRedirectsKeepCredentialsWithoutFollowing() = runTest {
        val vault = MemorySessionVault(original)
        var status = HttpStatusCode.Found
        val store = store(vault, MockEngine { request ->
            check(request.url.host == "docs.example")
            if (status == HttpStatusCode.OK) respond(me, headers = headersOf("Set-Cookie", "XSRF-TOKEN=csrf"))
            else respond("", status, headersOf("Location", "https://other.example"))
        })
        try {
            vault.unavailable = true
            assertFails { store.restoreSession() }
            vault.unavailable = false
            for (response in listOf(HttpStatusCode.Found, HttpStatusCode.ServiceUnavailable, HttpStatusCode.Forbidden)) {
                status = response
                assertFails { store.restoreSession() }
                assertTrue(vault.saved == original)
                assertNull(store.login)
            }
            status = HttpStatusCode.OK
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
        } finally {
            store.close()
        }
    }

    @Test
    fun malformedOriginOrCookieNeverLeavesTheDevice() = runTest {
        for (raw in listOf("broken", SavedSession("http://localhost:8080", "first").encode(),
            SavedSession("https://docs.example@other.example", "first").encode(),
            SavedSession(origin, "bad; other=secret").encode())) {
            val store = store(MemorySessionVault(raw), MockEngine { throw AssertionError("외부 전송 금지") })
            try {
                assertFails { store.restoreSession() }
            } finally {
                store.close()
            }
        }
    }

    @Test
    fun staleRestoreCannotReviveDeletedOrReplacedSession() = runTest {
        for (newValue in listOf(null, SavedSession(origin, "other").encode())) {
            val vault = MemorySessionVault(original)
            val waiting = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val store = store(vault, MockEngine {
                waiting.complete(Unit)
                resume.await()
                respond(me, headers = headersOf("Set-Cookie", listOf("agent_docs_session=second", "XSRF-TOKEN=csrf")))
            })
            try {
                val stale = async { runCatching { store.restoreSession() } }
                waiting.await()
                vault.saved = newValue
                resume.complete(Unit)
                assertTrue(stale.await().exceptionOrNull() is SessionChanged)
                assertTrue(vault.saved == newValue)
                assertNull(store.login)
            } finally {
                store.close()
            }
        }
    }

    @Test
    fun writeFailureCannotMasqueradeAsSuccess() = runTest {
        val vault = MemorySessionVault(original).apply { readOnly = true }
        val store = store(vault, MockEngine {
            respond(me, headers = headersOf("Set-Cookie", listOf("agent_docs_session=new", "XSRF-TOKEN=csrf")))
        })
        try {
            assertFailsWith<IllegalStateException> { store.restoreSession() }
            assertTrue(vault.saved == original)
            assertNull(store.login)
        } finally {
            store.close()
        }
    }

    @Test
    fun networkFailureAtLogoutStillClearsThisDevice() = runTest {
        val vault = MemorySessionVault(original)
        val store = store(vault, MockEngine { request ->
            if (request.url.encodedPath == "/logout") error("offline")
            respond(me, headers = headersOf("Set-Cookie", "XSRF-TOKEN=csrf"))
        })
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            assertFails { store.logout() }
            assertNull(store.login)
            assertEquals(SessionRestore.NONE, store.restoreSession())
        } finally {
            store.close()
        }
    }

    @Test
    fun revokedSessionDuringUseCannotReappearAtRestart() = runTest {
        val vault = MemorySessionVault(original)
        val store = store(vault, MockEngine { request ->
            if (request.url.encodedPath == "/api/me") respond(me, headers = headersOf("Set-Cookie", "XSRF-TOKEN=csrf"))
            else respond("", HttpStatusCode.Unauthorized)
        })
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            assertFailsWith<SessionExpired> { store.home() }
            assertNull(store.login)
            assertFailsWith<IllegalStateException> { store.create("local", "기록", "기록") }
            assertFailsWith<IllegalStateException> { store.home() }
            assertEquals(SessionRestore.NONE, store.restoreSession())
        } finally {
            store.close()
        }
    }

    @Test
    fun olderWindowCannotEraseNewAccountOnLogout() = runTest {
        val vault = MemorySessionVault(original)
        val old = store(vault, MockEngine { request ->
            check(request.headers[HttpHeaders.Cookie].orEmpty().contains("agent_docs_session=first"))
            if (request.url.encodedPath == "/logout") respond("", HttpStatusCode.Found)
            else respond(me, headers = headersOf("Set-Cookie", "XSRF-TOKEN=csrf"))
        })
        try {
            assertEquals(SessionRestore.RESTORED, old.restoreSession())
            val newer = SavedSession(origin, "second").encode()
            vault.saved = newer
            assertFailsWith<SessionChanged> { old.logout() }
            assertTrue(vault.saved == newer)
            assertNull(old.login)
        } finally {
            old.close()
        }
    }

    @Test
    fun persistentDeletionFailureIsReported() = runTest {
        val vault = MemorySessionVault(original)
        val store = store(vault, MockEngine { request ->
            if (request.url.encodedPath == "/logout") respond("", HttpStatusCode.NoContent)
            else respond(me, headers = headersOf("Set-Cookie", "XSRF-TOKEN=csrf"))
        })
        try {
            assertEquals(SessionRestore.RESTORED, store.restoreSession())
            vault.readOnly = true
            val failure = assertFails { store.logout() }
            assertTrue(failure.message.orEmpty().contains("보안 저장소"))
            assertNull(store.login)
        } finally {
            store.close()
        }
    }

    @Test
    fun explicitLogoutBeforeRestoringClearsTheSavedSession() = runTest {
        val vault = MemorySessionVault(original)
        val store = store(vault, MockEngine { request ->
            if (request.url.encodedPath == "/api/app-login/csrf") {
                check(request.headers[HttpHeaders.Cookie] == null)
                respond("", HttpStatusCode.NoContent, headersOf("Set-Cookie", "XSRF-TOKEN=csrf"))
            } else {
                check(request.url.encodedPath == "/logout")
                check(request.headers["X-XSRF-TOKEN"] == "csrf")
                check(request.headers[HttpHeaders.Cookie].orEmpty().contains("agent_docs_session=first"))
                respond("", HttpStatusCode.Found)
            }
        })
        try {
            store.logout()
            assertEquals(SessionRestore.NONE, store.restoreSession())
        } finally {
            store.close()
        }
    }
}
