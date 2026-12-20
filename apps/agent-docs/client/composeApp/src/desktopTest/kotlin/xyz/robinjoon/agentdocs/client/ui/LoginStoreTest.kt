package xyz.robinjoon.agentdocs.client.ui

import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.LoginBrowser
import xyz.robinjoon.agentdocs.client.ui.login.LoginFlow
import xyz.robinjoon.agentdocs.client.ui.login.LoginStatus

/** The login flow bound to the real store: failures reach the screen and leave the store signed out. */
class LoginStoreTest {
    private val directory = createTempDirectory("agent-docs-login").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        directory.deleteRecursively()
    }

    private fun attempt(server: String, redirectUri: String): Pair<LoginStatus, Int> = runBlocking {
        val store = ClientStore(directory.absolutePath)
        var listening = 0
        val browser = LoginBrowser { prepare ->
            listening++
            try {
                prepare(redirectUri)
                error("the browser must not open")
            } finally {
                listening--
            }
        }
        try {
            val flow = LoginFlow.forStore(store, browser, scope) { error("must not sign in") }
            flow.start(server)
            withTimeout(20_000) { while (flow.busy) delay(20) }
            assertNull(store.login)
            flow.status to listening
        } finally {
            store.close()
        }
    }

    @Test
    fun `a return address outside the two fixed forms is refused before any request`() {
        val (status, listening) = attempt("https://127.0.0.1:9", "http://evil.example/oauth/callback")
        assertEquals(LoginStatus.Failed("앱 복귀 주소가 잘못됐습니다. 다시 시도하세요."), status)
        assertEquals(0, listening)
    }

    @Test
    fun `an unreachable server fails without opening the browser`() {
        val (status, listening) = attempt("https://127.0.0.1:9", "http://127.0.0.1:50123/oauth/callback")
        assertIs<LoginStatus.Failed>(status)
        assertEquals(0, listening)
    }
}
