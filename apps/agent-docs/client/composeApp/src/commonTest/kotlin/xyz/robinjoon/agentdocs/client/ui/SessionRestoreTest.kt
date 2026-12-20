package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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
import xyz.robinjoon.agentdocs.client.ui.login.EXPIRED_NOTICE
import xyz.robinjoon.agentdocs.client.ui.login.LOST_NOTICE
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheck
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheckStatus
import xyz.robinjoon.agentdocs.client.ui.login.sessionCheckFailure

private val STORAGE_DOWN = IllegalStateException("기기의 보안 저장소에 접근하지 못했습니다. 잠시 후 다시 시도하세요.")

class SessionRestoreTest {
    /**
     * The composition's scope stand-in. Its work counts for advanceUntilIdle, unlike backgroundScope, and runTest
     * does not wait for it, so a snackbar that never gets dismissed cannot hold the test.
     */
    private fun TestScope.appScope() = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())

    /** The app as App() starts it: the state, then the check AppRoot launches. */
    private fun TestScope.open(fake: FakeSessionStore): AppState {
        val state = AppState(fake.store, appScope())
        state.sessionCheck.start()
        return state
    }

    private fun guard(saves: Boolean, onSave: () -> Unit = {}) = InputGuard(
        save = {
            onSave()
            saves
        },
        startSave = {},
        problem = { "저장하지 못했습니다." },
        copy = {},
    )

    @Test
    fun `nothing reaches the store until the saved login is checked`() = runTest {
        val fake = FakeSessionStore().apply { restoreGate = CompletableDeferred() }
        val state = open(fake)
        runCurrent()

        assertEquals(SessionCheckStatus.Checking, state.sessionCheck.status)
        val refused = assertFailsWith<IllegalStateException> { state.store.home() }
        assertEquals(SESSION_UNCHECKED, refused.message)
        assertFailsWith<IllegalStateException> { state.store.create("local", "memo", "메모") }
        state.refreshSpaces()
        assertTrue(state.spaces.isEmpty(), "the sample must not show before the check")
        assertEquals(emptyList(), fake.calls, "neither a read nor a write reached the store")

        fake.restoreGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.NONE), state.sessionCheck.status)
        assertTrue(state.isLocal, "a first launch opens the local sample as before")
        assertEquals("local", state.store.home().single().slug)
    }

    @Test
    fun `a restored login opens that account's home before any screen`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()

        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
        assertEquals("tester", state.login)
        assertEquals("https://docs.test", state.server)
        assertEquals(listOf<Route>(Route.Home), state.backStack.toList())
        assertEquals(1, state.session, "screens load once, from the account")
        assertEquals("team", state.store.home().single().slug)
        assertEquals(listOf("tester:home"), fake.calls)
    }

    @Test
    fun `the account is in place before the check reports ready`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val seen = mutableListOf<String>()
        lateinit var check: SessionCheck
        check = SessionCheck(appScope(), fake.store::restoreSession) { seen += "${fake.store.login} ${check.status}" }
        check.start()
        advanceUntilIdle()
        assertEquals(listOf("tester ${SessionCheckStatus.Checking}"), seen, "screens stay hidden while the account is applied")
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), check.status)
    }

    @Test
    fun `an expired login asks to log in again and leaves the local sample behind it`() = runTest {
        val fake = FakeSessionStore(saved = "tester").apply { savedExpired = true }
        val state = open(fake)
        advanceUntilIdle()

        assertEquals(SessionCheckStatus.Ready(SessionRestore.EXPIRED), state.sessionCheck.status)
        assertNull(state.login)
        assertEquals(listOf(Route.Home, Route.Login), state.backStack.toList())
        assertEquals(EXPIRED_NOTICE, state.loginNotice)
        assertFalse(state.sessionLost)
        assertEquals("local", state.store.home().single().slug)

        fake.signIn("tester")
        state.onSessionChanged()
        assertNull(state.loginNotice, "the notice goes once the user is back in")
        assertEquals("tester", state.login)
    }

    @Test
    fun `a check that fails for now keeps the saved login and offers a retry`() = runTest {
        val fake = FakeSessionStore(saved = "tester").apply { restoreFailure = STORAGE_DOWN }
        val state = open(fake)
        advanceUntilIdle()

        val failed = assertIsFailed(state.sessionCheck.status)
        assertEquals("저장된 로그인을 확인하지 못했습니다. 기기의 보안 저장소에 접근하지 못했습니다. 잠시 후 다시 시도하세요.", failed.message)
        assertEquals("tester", fake.saved, "a passing failure must not delete the login")
        assertEquals(0, fake.logoutCalls)
        assertEquals(SESSION_UNCHECKED, assertFailsWith<IllegalStateException> { state.store.home() }.message)
        assertEquals(emptyList(), fake.calls)

        state.sessionCheck.start()
        advanceUntilIdle()
        assertIsFailed(state.sessionCheck.status)
        assertEquals(2, fake.restoreCalls, "retry checks again")

        fake.restoreFailure = null
        state.sessionCheck.start()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
        assertEquals("tester", state.login)
    }

    @Test
    fun `the local sample after a failed check writes only locally and can check again`() = runTest {
        val fake = FakeSessionStore(saved = "tester").apply { restoreFailure = STORAGE_DOWN }
        val state = open(fake)
        advanceUntilIdle()
        state.sessionCheck.useLocal()

        assertTrue(state.sessionCheck.localFallback)
        assertTrue(state.isLocal)
        state.store.create("local", "memo", "메모")
        assertEquals(listOf("local:create:local"), fake.calls)
        assertEquals("tester", fake.saved)

        fake.restoreFailure = null
        state.navigate(Route.Settings)
        state.recheckSession()
        advanceUntilIdle()
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
        assertEquals("tester", state.login)
        assertEquals(listOf<Route>(Route.Home), state.backStack.toList())
        assertFalse(state.sessionCheck.localFallback)
    }

    @Test
    fun `checking again from the local sample saves open input first`() = runTest {
        val fake = FakeSessionStore(saved = "tester").apply { restoreFailure = STORAGE_DOWN }
        val state = open(fake)
        advanceUntilIdle()
        state.sessionCheck.useLocal()
        fake.restoreFailure = null

        state.inputGuard = guard(saves = false)
        state.recheckSession()
        advanceUntilIdle()
        assertEquals(1, fake.restoreCalls, "unsaved input holds the check back")
        assertNotNull(state.pendingLeave)
        assertTrue(state.sessionCheck.localFallback)

        state.forceLeave()
        advanceUntilIdle()
        assertEquals(2, fake.restoreCalls)
        assertEquals("tester", state.login)

        val saves = mutableListOf<Int>()
        val other = FakeSessionStore(saved = "tester").apply { restoreFailure = STORAGE_DOWN }
        val second = open(other)
        advanceUntilIdle()
        second.sessionCheck.useLocal()
        other.restoreFailure = null
        second.inputGuard = guard(saves = true) { saves += other.restoreCalls }
        second.recheckSession()
        advanceUntilIdle()
        assertEquals(listOf(1), saves, "the input was saved before the second check")
        assertEquals("tester", second.login)
    }

    @Test
    fun `one check at a time and none after it answered`() = runTest {
        val fake = FakeSessionStore(saved = "tester").apply { restoreGate = CompletableDeferred() }
        val state = open(fake)
        state.sessionCheck.start()
        runCurrent()
        state.sessionCheck.start()
        runCurrent()
        assertEquals(1, fake.restoreCalls)

        fake.restoreGate!!.complete(Unit)
        advanceUntilIdle()
        state.sessionCheck.start()
        state.sessionCheck.useLocal()
        advanceUntilIdle()
        assertEquals(1, fake.restoreCalls)
        assertEquals(SessionCheckStatus.Ready(SessionRestore.RESTORED), state.sessionCheck.status)
    }

    @Test
    fun `closing the app during the check applies nothing`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val job = Job()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + job)
        var applied = 0
        val check = SessionCheck(scope, { gate.await(); SessionRestore.RESTORED }) { applied++ }
        check.start()
        runCurrent()
        job.cancel()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(0, applied)
        assertEquals(SessionCheckStatus.Checking, check.status)
    }

    @Test
    fun `a login lost while in use moves to the login screen and nothing goes to the sample`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        state.navigate(Route.Space("team"))

        fake.expireOnNextCall = true
        assertFailsWith<IllegalStateException> { state.store.save(document(listOf(paragraph("b1", "새 글")))) }
        advanceUntilIdle()

        assertTrue(state.sessionLost)
        assertNull(state.login)
        assertEquals(listOf<Route>(Route.Login), state.backStack.toList())
        assertEquals(LOST_NOTICE, state.loginNotice)
        assertEquals(SESSION_MOVED, assertFailsWith<IllegalStateException> { state.store.create("local", "memo", "메모") }.message)
        state.refreshSpaces()
        assertTrue(state.spaces.isEmpty())
        assertTrue(fake.calls.none { it.startsWith("local:") }, "nothing was read from or written to the sample: ${fake.calls}")
    }

    @Test
    fun `a lost login with unsaved input asks before leaving the document`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        state.navigate(Route.Document("d1"))
        state.inputGuard = guard(saves = false)

        fake.expireOnNextCall = true
        assertFailsWith<IllegalStateException> { state.store.open("d1") }
        advanceUntilIdle()
        assertFalse(state.sessionLost, "the document stays until the user decides about the input")
        assertNotNull(state.pendingLeave)
        assertEquals(Route.Document("d1"), state.route)

        state.stay()
        assertEquals(SESSION_MOVED, assertFailsWith<IllegalStateException> { state.store.save(document(emptyList())) }.message)
        advanceUntilIdle()
        assertNull(state.pendingLeave, "staying is not asked again on every save")
        assertEquals("tester", state.login)

        state.inputGuard = null
        assertFailsWith<IllegalStateException> { state.store.home() }
        advanceUntilIdle()
        assertTrue(state.sessionLost)
        assertEquals(listOf<Route>(Route.Login), state.backStack.toList())
    }

    @Test
    fun `letting the input go after a lost login opens the login screen`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        state.navigate(Route.Document("d1"))
        state.inputGuard = guard(saves = false)
        fake.expireOnNextCall = true
        assertFailsWith<IllegalStateException> { state.store.open("d1") }
        advanceUntilIdle()

        state.forceLeave()
        assertTrue(state.sessionLost)
        assertNull(state.inputGuard)
        assertEquals(listOf<Route>(Route.Login), state.backStack.toList())
    }

    @Test
    fun `logout deletes the saved login and opens the local sample`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        state.navigate(Route.Settings)

        state.logout()
        assertNull(state.login)
        assertNull(fake.saved)
        assertNull(state.logoutProblem)
        assertEquals(listOf<Route>(Route.Home), state.backStack.toList())
        assertEquals("local", state.store.home().single().slug)
    }

    @Test
    fun `a logout that fails follows the store and can be retried`() = runTest {
        val fake = FakeSessionStore(saved = "tester").apply { logoutFailure = STORAGE_DOWN }
        val state = open(fake)
        advanceUntilIdle()

        state.logout()
        assertNull(state.login, "the store is on the sample, so the screens are too")
        assertEquals("로그아웃을 끝내지 못했습니다. 기기의 보안 저장소에 접근하지 못했습니다. 잠시 후 다시 시도하세요.", state.logoutProblem)
        assertEquals("tester", fake.saved)

        state.navigate(Route.Settings)
        fake.logoutFailure = null
        state.logout()
        assertNull(state.logoutProblem)
        assertNull(fake.saved)
        assertEquals(Route.Settings, state.route, "a retry from the sample stays where the user is")
    }

    @Test
    fun `logging out of a lost login opens the local sample`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        fake.expireOnNextCall = true
        assertFailsWith<IllegalStateException> { state.store.home() }
        advanceUntilIdle()
        assertTrue(state.sessionLost)

        state.logout()
        assertFalse(state.sessionLost)
        assertNull(state.loginNotice)
        assertEquals(listOf<Route>(Route.Home), state.backStack.toList())
        assertEquals("local", state.store.home().single().slug)
    }

    @Test
    fun `logging in again after a lost login returns to the account`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        fake.expireOnNextCall = true
        assertFailsWith<IllegalStateException> { state.store.home() }
        advanceUntilIdle()

        fake.signIn("tester")
        state.onSessionChanged()
        assertFalse(state.sessionLost)
        assertNull(state.loginNotice)
        assertEquals("tester", state.login)
        assertEquals("team", state.store.home().single().slug)
    }

    @Test
    fun `a sample screen racing a finishing login is refused without ending the new login`() = runTest {
        val fake = FakeSessionStore()
        val state = open(fake)
        advanceUntilIdle()
        state.navigate(Route.Login)

        fake.signIn("tester")
        assertEquals(SESSION_MOVED, assertFailsWith<IllegalStateException> { state.store.create("local", "memo", "메모") }.message)
        advanceUntilIdle()
        assertFalse(state.sessionLost)
        assertTrue(fake.calls.isEmpty(), "the sample write reached neither store: ${fake.calls}")

        state.onSessionChanged()
        assertEquals("tester", state.login)
        assertEquals("team", state.store.home().single().slug)
    }

    @Test
    fun `messages`() {
        assertEquals("저장된 로그인을 확인하지 못했습니다.", sessionCheckFailure(null))
        assertEquals("저장된 로그인을 확인하지 못했습니다. 서버에 연결하지 못했습니다.", sessionCheckFailure(" 서버에 연결하지 못했습니다. "))
        assertEquals("로그아웃을 끝내지 못했습니다. 다시 로그아웃하세요.", logoutFailure(""))
        assertEquals("로그아웃을 끝내지 못했습니다. 서버 오류 다시 로그아웃하세요.", logoutFailure("서버 오류"))
        assertEquals("로그아웃을 끝내지 못했습니다. 잠시 후 다시 시도하세요.", logoutFailure("잠시 후 다시 시도하세요."))
    }

    private fun assertIsFailed(status: SessionCheckStatus): SessionCheckStatus.Failed =
        assertNotNull(status as? SessionCheckStatus.Failed, "expected a failed check, was $status")
}
