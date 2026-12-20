package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.awaitCancellation
import xyz.robinjoon.agentdocs.client.AppContent
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.LoginBrowser

/** The login screen with a platform browser that never returns: cancelling or leaving must close it. */
@OptIn(ExperimentalTestApi::class)
class LoginScreenUiTest {
    private val directory = createTempDirectory("agent-docs-login-ui").toFile()

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    /** Holds its "loopback listener" open until cancelled, without asking the server for anything. */
    private class WaitingBrowser : LoginBrowser {
        var calls = 0
        var listening = 0

        override suspend fun authenticate(prepare: suspend (String) -> String): String {
            calls++
            listening++
            try {
                awaitCancellation()
            } finally {
                listening--
            }
        }
    }

    @Test
    fun `cancel and leaving close the browser wait and keep the user where they were`() = runComposeUiTest {
        val browser = WaitingBrowser()
        val store = ClientStore(directory.absolutePath)
        setContent { AppContent(NoSavedLogin(store), loginBrowser = browser) }
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("서버에 로그인").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("서버에 로그인")[0].performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("GitHub로 로그인").fetchSemanticsNodes().isNotEmpty() }

        onNodeWithText("GitHub로 로그인").performClick()
        onNodeWithText("GitHub로 로그인").performClick()
        waitUntil(timeoutMillis = 10_000) { browser.listening == 1 }
        assertEquals(1, browser.calls, "a second tap while waiting opens nothing")

        onNodeWithText("취소").performClick()
        waitUntil(timeoutMillis = 10_000) { browser.listening == 0 }
        onNodeWithText("로그인을 취소했습니다.").assertExists()
        onNodeWithText("GitHub로 로그인").assertExists()

        onNodeWithText("GitHub로 로그인").performClick()
        waitUntil(timeoutMillis = 10_000) { browser.listening == 1 }
        onNodeWithContentDescription("뒤로").performClick()
        waitUntil(timeoutMillis = 10_000) { browser.listening == 0 }
        assertEquals(2, browser.calls)
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("GitHub로 로그인").fetchSemanticsNodes().isEmpty() }
        store.close()
    }
}
