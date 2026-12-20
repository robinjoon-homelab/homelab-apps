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

class LoginRetryTest {
    private val origin = "https://docs.example"
    private val redirect = "xyz.robinjoon.agentdocs.client://oauth/callback"
    private val token = "a".repeat(43)
    private val first = SavedSession(origin, "first").encode()
    private val other = SavedSession("https://other.example", "other").encode()
    private val signedIn = SavedSession(origin, "new").encode()

    private fun store(vault: MemorySessionVault, onRequest: suspend (String) -> Unit = {}): Store {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            onRequest(path)
            val csrf = headersOf("Set-Cookie", "XSRF-TOKEN=fresh")
            when (path) {
                "/api/me" -> {
                    val name = if ("agent_docs_session=new" in request.headers[HttpHeaders.Cookie].orEmpty()) "new" else "old"
                    respond("""{"login":"$name","owner":false}""", headers = csrf)
                }
                "/api/app-login/csrf" -> respond("", HttpStatusCode.NoContent, csrf)
                "/api/app-login/start" -> respond("""{"issuer":"$origin","requestId":"$token"}""")
                "/api/app-login/exchange" -> respond("", HttpStatusCode.NoContent, headersOf("Set-Cookie", "agent_docs_session=new"))
                "/api/spaces" -> respond("", HttpStatusCode.Unauthorized)
                "/logout" -> respond("", HttpStatusCode.NoContent)
                else -> throw AssertionError("예상하지 않은 요청입니다.")
            }
        }
        return Store("unused", HttpClient(engine) { followRedirects = false }, vault)
    }

    private suspend fun Store.finish(login: BrowserLogin) =
        completeLogin(login, "$redirect?code=$token&state=${login.state}")

    @Test
    fun retriesAfterAnotherWindowSwitchedAccounts() = runTest {
        for (logout in listOf(false, true)) {
            val vault = MemorySessionVault(first)
            val old = store(vault)
            try {
                assertEquals(SessionRestore.RESTORED, old.restoreSession())
                vault.saved = other
                assertFailsWith<SessionChanged> { old.home() }
                if (logout) old.logout()
                old.cancelLogin(old.startLogin(origin, redirect))
                val rejected = old.startLogin(origin, redirect)
                assertFails { old.completeLogin(rejected, "$redirect?error=access_denied&state=${rejected.state}") }
                if (!logout) assertFailsWith<IllegalStateException> { old.create("local", "문서", "문서") }
                assertTrue(vault.saved == other)
                old.finish(old.startLogin(origin, redirect))
                assertEquals("new", old.login)
                assertTrue(vault.saved == signedIn)
            } finally {
                old.close()
            }
        }
    }

    @Test
    fun abandoningLoginDoesNotGiveTheWindowOwnershipOfStoredCredentials() = runTest {
        val vault = MemorySessionVault(other)
        val local = store(vault)
        try {
            local.cancelLogin(local.startLogin(origin, redirect))
            local.logout()
            assertTrue(vault.saved == other)
            val failed = local.startLogin(origin, redirect)
            assertFails { local.completeLogin(failed, "$redirect?error=failed&state=${failed.state}") }
            local.logout()
            assertTrue(vault.saved == other)
        } finally {
            local.close()
        }
    }

    @Test
    fun concurrentChangesDuringStartOrExchangeCannotBeUndone() = runTest {
        for (path in listOf("/api/app-login/start", "/api/app-login/exchange")) {
            for (replacement in listOf(null, other)) {
                val vault = MemorySessionVault(first)
                val waiting = CompletableDeferred<Unit>()
                val resume = CompletableDeferred<Unit>()
                val local = store(vault) {
                    if (it == path) {
                        waiting.complete(Unit)
                        resume.await()
                    }
                }
                try {
                    val result = async { runCatching { local.finish(local.startLogin(origin, redirect)) } }
                    waiting.await()
                    vault.saved = replacement
                    resume.complete(Unit)
                    assertTrue(result.await().exceptionOrNull() is SessionChanged)
                    assertNull(local.login)
                    local.logout()
                    assertTrue(vault.saved == replacement)
                    local.finish(local.startLogin(origin, redirect))
                    assertTrue(vault.saved == signedIn)
                } finally {
                    local.close()
                }
            }
        }
    }

    @Test
    fun expiredRequestCannotDeleteAReplacementAccount() = runTest {
        val vault = MemorySessionVault(first)
        val old = store(vault) { if (it == "/api/spaces") vault.saved = other }
        try {
            assertEquals(SessionRestore.RESTORED, old.restoreSession())
            assertFailsWith<SessionChanged> { old.home() }
            assertNull(old.login)
            assertFails { old.create("local", "문서", "문서") }
            old.logout()
            assertTrue(vault.saved == other)
            old.finish(old.startLogin(origin, redirect))
            assertTrue(vault.saved == signedIn)
        } finally {
            old.close()
        }
    }
}
