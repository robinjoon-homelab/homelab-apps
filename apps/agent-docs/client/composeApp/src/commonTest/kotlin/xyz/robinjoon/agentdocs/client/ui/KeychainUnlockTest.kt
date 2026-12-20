package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import xyz.robinjoon.agentdocs.client.SessionRestore
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheckStatus

/**
 * A saved login the Mac keychain will not hand over without the user's permission. Only the unlock button may
 * stand for the system prompt; launch, retries and normal use never do, and a refusal never reads as "no account".
 */
class KeychainUnlockTest {
    private fun TestScope.appScope() = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())

    private fun TestScope.open(fake: FakeSessionStore): AppState {
        val state = AppState(fake.store, appScope())
        state.sessionCheck.start()
        return state
    }

    private fun locked() = FakeSessionStore(saved = "tester").apply { keychainLocked = true }

    @Test
    fun `a locked keychain waits for the user instead of prompting or giving up the login`() = runTest {
        val fake = locked()
        val state = open(fake)
        advanceUntilIdle()

        assertEquals(SessionCheckStatus.Locked(declined = false), state.sessionCheck.status)
        assertEquals(0, fake.unlockCalls, "launch must not raise the system prompt")
        assertEquals(1, fake.restoreCalls)
        assertEquals("tester", fake.saved, "the saved login stays on the device")
        assertEquals(0, fake.logoutCalls)
        assertNull(state.login)
        assertEquals(false, state.sessionCheck.localFallback, "a locked keychain is not a first launch")
        assertEquals(SESSION_UNCHECKED, assertFailsWith<IllegalStateException> { state.store.home() }.message)
        assertEquals(emptyList(), fake.calls, "neither the sample nor an account was opened")

        state.sessionCheck.start()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Locked(declined = false), state.sessionCheck.status)
        assertEquals(2, fake.restoreCalls, "a plain retry checks silently again")
        assertEquals(0, fake.unlockCalls)
    }

    @Test
    fun `the unlock button asks once per press and opens the account`() = runTest {
        val fake = locked().apply { unlockGate = CompletableDeferred() }
        val state = open(fake)
        advanceUntilIdle()

        state.sessionCheck.unlock()
        state.sessionCheck.unlock()
        runCurrent()
        state.sessionCheck.unlock()
        state.sessionCheck.start()
        runCurrent()
        assertEquals(SessionCheckStatus.Unlocking, state.sessionCheck.status)
        assertEquals(1, fake.unlockCalls, "repeated presses while the prompt is up ask only once")
        assertEquals(1, fake.restoreCalls, "nothing else reads the keychain while the prompt is up")

        fake.unlockGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
        assertEquals("tester", state.login)
        assertEquals("team", state.store.home().single().slug)

        state.refreshSpaces()
        state.recheckSession()
        state.sessionCheck.start()
        state.sessionCheck.unlock()
        state.navigate(Route.Space("team"))
        advanceUntilIdle()
        assertEquals(1, fake.unlockCalls, "normal use after unlocking never asks again")
        assertEquals(1, fake.restoreCalls)
    }

    @Test
    fun `a refused prompt comes back to the choice and keeps the login and the local sample`() = runTest {
        val fake = locked().apply { declineUnlock = true }
        val state = open(fake)
        advanceUntilIdle()

        state.sessionCheck.unlock()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Locked(declined = true), state.sessionCheck.status)
        assertEquals(1, fake.unlockCalls, "a refusal is not retried by itself")
        assertEquals("tester", fake.saved)
        assertEquals(0, fake.logoutCalls)
        assertNull(state.login)

        state.sessionCheck.useLocal()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(null), state.sessionCheck.status)
        assertTrue(state.sessionCheck.localFallback)
        assertTrue(state.isLocal)
        assertEquals("local", state.store.home().single().slug)
        assertEquals("tester", fake.saved, "opening the sample does not touch the saved login")
        assertEquals(1, fake.unlockCalls)

        state.recheckSession()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Locked(declined = false), state.sessionCheck.status)
        assertEquals(2, fake.restoreCalls, "checking again from the sample stays silent")
        assertEquals(1, fake.unlockCalls)

        fake.declineUnlock = false
        state.sessionCheck.unlock()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
        assertEquals(2, fake.unlockCalls, "the user may ask again, one prompt per press")
        assertEquals("tester", state.login)
        assertEquals("team", state.store.home().single().slug)
    }

    @Test
    fun `unlock does nothing unless the keychain asked for it`() = runTest {
        val failing = FakeSessionStore(saved = "tester").apply { restoreFailure = IllegalStateException("서버에 연결하지 못했습니다.") }
        val failed = open(failing)
        advanceUntilIdle()
        failed.sessionCheck.unlock()
        advanceUntilIdle()
        assertTrue(failed.sessionCheck.status is SessionCheckStatus.Failed)
        assertEquals(0, failing.unlockCalls, "an ordinary failure retries silently with 다시 시도")

        val gated = FakeSessionStore(saved = "tester").apply { restoreGate = CompletableDeferred() }
        val checking = open(gated)
        runCurrent()
        checking.sessionCheck.unlock()
        gated.restoreGate!!.complete(Unit)
        advanceUntilIdle()
        checking.sessionCheck.unlock()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), checking.sessionCheck.status)
        assertEquals(0, gated.unlockCalls)
    }

    @Test
    fun `a server failure after unlocking keeps the next retry silent`() = runTest {
        val fake = locked()
        val state = open(fake)
        advanceUntilIdle()

        fake.restoreFailure = IllegalStateException("서버에 연결하지 못했습니다.")
        state.sessionCheck.unlock()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Failed("저장된 로그인을 확인하지 못했습니다. 서버에 연결하지 못했습니다."), state.sessionCheck.status)
        assertEquals("tester", fake.saved)

        fake.restoreFailure = null
        state.sessionCheck.start()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
        assertEquals(1, fake.unlockCalls, "다시 시도 after a server failure does not raise the prompt")
        assertEquals("tester", state.login)
    }

    @Test
    fun `an unlocked login logs out to the sample as before`() = runTest {
        val fake = locked()
        val state = open(fake)
        advanceUntilIdle()
        state.sessionCheck.unlock()
        advanceUntilIdle()
        assertEquals("tester", state.login)

        state.logout()
        advanceUntilIdle()
        assertNull(state.login)
        assertNull(fake.saved)
        assertEquals("local", state.store.home().single().slug)
        assertEquals(1, fake.unlockCalls)
    }
}
