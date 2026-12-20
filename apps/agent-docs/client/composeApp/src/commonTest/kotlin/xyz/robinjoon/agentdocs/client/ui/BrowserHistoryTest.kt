package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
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
import xyz.robinjoon.agentdocs.client.AppLifecycle

/** Back and forward follow the screens in the order they were visited, like a Mac browser. */
class BrowserHistoryTest {
    private fun TestScope.open(
        browser: Boolean = true,
        fake: FakeSessionStore = FakeSessionStore(saved = "tester"),
        lifecycle: AppLifecycle = AppLifecycle(),
    ): AppState {
        val state = AppState(fake.store, CoroutineScope(StandardTestDispatcher(testScheduler) + Job()), lifecycle, browser)
        state.sessionCheck.start()
        advanceUntilIdle()
        return state
    }

    private fun guard(save: suspend () -> Boolean) = InputGuard(save = save, startSave = {}, problem = { "저장하지 못했습니다." }, copy = {})

    @Test
    fun `back and forward walk the visits in order and a new move drops what was ahead`() = runTest {
        val state = open()
        state.navigateTop(Route.Space("team"))
        state.navigate(Route.Document("d1"))
        state.navigateTop(Route.Inbox)
        assertEquals(listOf(Route.Home, Route.Space("team"), Route.Document("d1"), Route.Inbox), state.backStack)

        state.back()
        state.back()
        assertEquals(Route.Space("team"), state.route)
        assertEquals(listOf(Route.Document("d1"), Route.Inbox), state.forwardStack)
        assertEquals("team", state.currentSpace)

        state.forward()
        assertEquals(Route.Document("d1"), state.route)
        assertTrue(state.canGoForward)

        state.navigate(Route.Settings)
        assertFalse(state.canGoForward, "a new move after back drops the forward history")
        assertEquals(listOf(Route.Home, Route.Space("team"), Route.Document("d1"), Route.Settings), state.backStack)
    }

    @Test
    fun `the screen already open adds no visit and keeps the forward history`() = runTest {
        val state = open()
        state.navigate(Route.Inbox)
        state.navigate(Route.Settings)
        state.back()

        state.navigate(Route.Inbox)
        state.navigateTop(Route.Inbox)

        assertEquals(listOf(Route.Home, Route.Inbox), state.backStack)
        assertEquals(listOf<Route>(Route.Settings), state.forwardStack)
    }

    @Test
    fun `replace changes the open visit in place and keeps what is ahead`() = runTest {
        val state = open()
        state.navigate(Route.Search("", null))
        val search = state.visitKey
        state.navigate(Route.Document("d1"))
        state.back()

        state.replace(Route.Search("기기", null))

        assertEquals(search, state.visitKey, "the visit stays the same, so its screen state stays")
        assertEquals(listOf(Route.Home, Route.Search("기기", null)), state.backStack)
        assertEquals(listOf<Route>(Route.Document("d1")), state.forwardStack)

        // The query comes back with the visit.
        state.forward()
        state.back()
        assertEquals(Route.Search("기기", null), state.route)
        assertEquals(search, state.visitKey)
    }

    @Test
    fun `each visit keeps its key through back and forward and a new visit gets a new one`() = runTest {
        val state = open()
        state.navigate(Route.Inbox)
        val inbox = state.visitKey
        state.navigate(Route.Settings)
        state.back()
        assertEquals(inbox, state.visitKey)
        state.navigate(Route.Space("team"))
        state.back()
        state.navigate(Route.Settings)
        assertNotEquals(inbox, state.visitKey)
        assertEquals(state.visitKeys.size, state.visitKeys.toSet().size)
    }

    @Test
    fun `without browser history the sidebar starts over and back forgets the screen left`() = runTest {
        val state = open(browser = false)
        state.navigate(Route.Space("team"))
        state.navigate(Route.Document("d1"))
        state.navigateTop(Route.Inbox)
        assertEquals(listOf(Route.Home, Route.Inbox), state.backStack)

        state.back()
        assertEquals(listOf<Route>(Route.Home), state.backStack)
        assertFalse(state.canGoForward, "Android's system back keeps its old path")
        assertFalse(state.historyForward())
    }

    @Test
    fun `forward saves the open input first and a failed save holds it until the user leaves anyway`() = runTest {
        val state = open()
        state.navigate(Route.Document("d1"))
        state.navigate(Route.Document("d2"))
        state.back()
        state.inputGuard = guard { false }

        assertTrue(state.historyForward())
        advanceUntilIdle()
        assertEquals(Route.Document("d1"), state.route, "a failed save keeps the user on the document")
        assertTrue(state.pendingLeave != null)
        assertFalse(state.historyForward(), "the leave question is open, so another move waits")

        state.forceLeave()
        assertEquals(Route.Document("d2"), state.route)
        assertNull(state.inputGuard)
    }

    @Test
    fun `staying after a failed save keeps the place and both directions`() = runTest {
        val state = open()
        state.navigate(Route.Document("d1"))
        state.navigate(Route.Document("d2"))
        state.navigate(Route.Document("d3"))
        state.back()
        state.inputGuard = guard { false }

        assertTrue(state.historyBack())
        advanceUntilIdle()
        state.stay()

        assertEquals(Route.Document("d2"), state.route)
        assertEquals(listOf(Route.Home, Route.Document("d1"), Route.Document("d2")), state.backStack)
        assertEquals(listOf<Route>(Route.Document("d3")), state.forwardStack)
    }

    @Test
    fun `a double forward while saving moves once`() = runTest {
        val state = open()
        state.navigate(Route.Inbox)
        state.navigate(Route.Settings)
        state.navigate(Route.Space("team"))
        state.back()
        state.back()
        val gate = CompletableDeferred<Boolean>()
        state.inputGuard = guard { gate.await() }

        state.forward()
        state.forward()
        runCurrent()
        gate.complete(true)
        advanceUntilIdle()

        assertEquals(Route.Settings, state.route)
        assertEquals(listOf<Route>(Route.Space("team")), state.forwardStack)
    }

    @Test
    fun `a newer click while back is saving wins and drops the forward history`() = runTest {
        val state = open()
        state.navigate(Route.Inbox)
        state.navigate(Route.Settings)
        val gate = CompletableDeferred<Boolean>()
        state.inputGuard = guard { gate.await() }

        state.back()
        state.navigate(Route.Search("x", null))
        runCurrent()
        gate.complete(true)
        advanceUntilIdle()

        assertEquals(listOf(Route.Home, Route.Inbox, Route.Settings, Route.Search("x", null)), state.backStack)
        assertFalse(state.canGoForward)
    }

    @Test
    fun `an account switch clears both directions`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake = fake)
        state.navigate(Route.Document("d1"))
        state.navigate(Route.Document("d2"))
        state.back()
        val before = state.visitKeys

        fake.signIn("other")
        state.onSessionChanged()

        assertEquals(listOf<Route>(Route.Home), state.backStack)
        assertFalse(state.canGoForward, "another account's screens are not reachable with forward")
        assertTrue(state.visitKeys.none { it in before }, "no kept screen state carries over")
    }

    @Test
    fun `dialogs the shell knows of hold history moves back`() = runTest {
        val state = open()
        state.navigate(Route.Inbox)
        state.back()

        state.paletteOpen = true
        assertFalse(state.historyBack())
        assertFalse(state.historyForward())
        state.paletteOpen = false

        state.newDocument = NewDocumentRequest("team")
        assertFalse(state.historyForward())
        state.newDocument = null

        assertTrue(state.historyForward())
        assertEquals(Route.Inbox, state.route)
        assertFalse(state.historyForward(), "nothing ahead: the input is left alone")
    }

    @Test
    fun `the window gesture goes through the app and is refused while closing`() = runTest {
        val lifecycle = AppLifecycle()
        assertFalse(lifecycle.requestBack(), "no app attached yet")
        val state = open(lifecycle = lifecycle)
        val detach = lifecycle.attach(
            state.scope,
            history = { forward -> if (forward) state.historyForward() else state.historyBack() },
        ) { state.inputGuard }
        state.navigate(Route.Inbox)

        assertTrue(lifecycle.requestBack())
        assertEquals(Route.Home, state.route)
        assertFalse(lifecycle.requestBack(), "nothing behind home")
        assertTrue(lifecycle.requestForward())
        assertEquals(Route.Inbox, state.route)

        state.back()
        state.inputGuard = guard { CompletableDeferred<Boolean>().await() }
        lifecycle.requestClose {}
        assertFalse(lifecycle.requestForward(), "a close waiting for the save keeps the screen")
        lifecycle.cancelClose()

        detach()
        assertFalse(lifecycle.requestForward())
    }

    @Test
    fun `the history keeps the latest hundred visits`() = runTest {
        val state = open()
        repeat(150) { state.navigate(Route.Document("d$it")) }

        assertEquals(100, state.backStack.size)
        assertEquals(Route.Document("d149"), state.route)
        assertEquals(Route.Document("d50"), state.backStack.first())
    }
}
