package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import xyz.robinjoon.agentdocs.client.AppContent

/** The first screen against a made-up saved login the keychain will not hand over until the user allows it. */
@OptIn(ExperimentalTestApi::class)
class KeychainUnlockUiTest {
    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 10_000) { shows(text) }

    @Test
    fun `a locked keychain shows the unlock choice and the button asks once`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester").apply {
            keychainLocked = true
            unlockGate = CompletableDeferred()
        }
        setContent { AppContent(fake.store) }

        waitFor("저장된 로그인을 열려면 macOS 키체인 접근을 허용해야 합니다.")
        onNodeWithText("새로 로그인").assertExists()
        waitForIdle()
        assertEquals(0, fake.unlockCalls, "the screen alone must not raise the system prompt")
        assertEquals(emptyList(), fake.calls)

        onNodeWithText("키체인 접근 허용").performClick()
        waitFor("macOS 창에서 키체인 접근에 답하세요…")
        assertEquals(1, fake.unlockCalls)

        fake.unlockGate!!.complete(Unit)
        waitFor("팀 문서")
        waitForIdle()
        assertEquals(1, fake.unlockCalls)
        assertEquals(1, fake.restoreCalls)
    }

    @Test
    fun `a refused prompt keeps the choice and the login screen keeps the login`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester").apply {
            keychainLocked = true
            declineUnlock = true
        }
        setContent { AppContent(fake.store) }

        waitFor("키체인 접근 허용")
        onNodeWithText("키체인 접근 허용").performClick()
        waitFor("키체인 접근이 허용되지 않아 저장된 로그인을 열지 못했습니다.")
        waitForIdle()
        assertEquals(1, fake.unlockCalls, "a refusal is not retried by itself")
        onNodeWithText("키체인 접근 허용").assertExists()

        onNodeWithText("새로 로그인").performClick()
        waitFor("GitHub로 로그인")
        assertEquals("tester", fake.saved)
        assertEquals(0, fake.logoutCalls)

        onNodeWithText("저장된 로그인 다시 확인").performClick()
        waitFor("저장된 로그인을 열려면 macOS 키체인 접근을 허용해야 합니다.")
        waitForIdle()
        assertEquals(2, fake.restoreCalls)
        assertEquals(1, fake.unlockCalls, "checking again from the login screen stays silent")
    }
}
