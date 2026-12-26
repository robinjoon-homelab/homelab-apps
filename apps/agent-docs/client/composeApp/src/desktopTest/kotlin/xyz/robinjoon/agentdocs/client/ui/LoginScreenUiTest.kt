package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.awaitCancellation
import xyz.robinjoon.agentdocs.client.AppContent
import xyz.robinjoon.agentdocs.client.LoginBrowser

/** The login screen with a platform browser that never returns: cancelling or leaving must close it. */
@OptIn(ExperimentalTestApi::class)
class LoginScreenUiTest {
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
    fun `cancel and closing the app end the browser wait`() = runComposeUiTest {
        val browser = WaitingBrowser()
        val store = FakeSessionStore().store
        var open by mutableStateOf(true)
        setContent { if (open) AppContent(store, loginBrowser = browser) }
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
        runOnIdle { open = false }
        waitUntil(timeoutMillis = 10_000) { browser.listening == 0 }
        assertEquals(2, browser.calls)
    }
}
