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
import xyz.robinjoon.agentdocs.client.ui.login.EXPIRED_NOTICE

/** The first screen of the app against a made-up saved login: what shows while it is checked and after. */
@OptIn(ExperimentalTestApi::class)
class SessionRestoreUiTest {
    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 10_000) { shows(text) }

    @Test
    fun `the saved login opens its account and nothing local shows before`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester").apply { restoreGate = CompletableDeferred() }
        setContent { AppContent(fake.store) }

        waitFor("저장된 로그인을 확인하는 중…")
        waitForIdle()
        assertEquals(false, shows("로컬 샘플을 보고 있습니다"))
        assertEquals(false, shows("로컬 샘플"))
        assertEquals(emptyList(), fake.calls, "no document call while the login is checked")

        fake.restoreGate!!.complete(Unit)
        waitFor("팀 문서")
        assertEquals(false, shows("로컬 샘플을 보고 있습니다"))
        assertEquals(true, fake.calls.none { it.startsWith("local:") }, "${fake.calls}")
    }

    @Test
    fun `a failed check offers a retry and the local sample without deleting the login`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester").apply {
            restoreFailure = IllegalStateException("서버에 연결하지 못했습니다.")
        }
        setContent { AppContent(fake.store) }

        waitFor("저장된 로그인을 확인하지 못했습니다. 서버에 연결하지 못했습니다.")
        onNodeWithText("다시 시도").performClick()
        waitUntil(timeoutMillis = 10_000) { fake.restoreCalls == 2 }
        waitFor("로컬 샘플 열기")
        assertEquals(emptyList(), fake.calls)

        onNodeWithText("로컬 샘플 열기").performClick()
        waitFor("로컬 샘플을 보고 있습니다")
        onNodeWithText("다시 확인").assertExists()
        assertEquals("tester", fake.saved)
        assertEquals(0, fake.logoutCalls)

        fake.restoreFailure = null
        onNodeWithText("다시 확인").performClick()
        waitFor("팀 문서")
        waitUntil(timeoutMillis = 10_000) { !shows("로컬 샘플을 보고 있습니다") }
    }

    @Test
    fun `an expired login opens the login screen with the reason`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester").apply { savedExpired = true }
        setContent { AppContent(fake.store) }

        waitFor(EXPIRED_NOTICE)
        onNodeWithText("GitHub로 로그인").assertExists()
    }

    @Test
    fun `a login lost while open offers login again or logout to the sample`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "tester")
        setContent { AppContent(fake.store) }
        waitFor("팀 문서")
        waitForIdle()

        fake.expireOnNextCall = true
        onAllNodesWithText("팀 문서")[0].performClick()
        waitFor("로그아웃하고 로컬 샘플 열기")
        onNodeWithText("GitHub로 로그인").assertExists()

        onNodeWithText("로그아웃하고 로컬 샘플 열기").performClick()
        waitFor("로컬 샘플을 보고 있습니다")
        assertEquals(1, fake.logoutCalls)
    }
}
