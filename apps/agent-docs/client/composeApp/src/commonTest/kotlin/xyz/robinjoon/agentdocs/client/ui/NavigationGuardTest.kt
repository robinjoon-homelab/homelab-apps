package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Leaving a document waits for its input to save; a save that finishes late must not open another screen. */
class NavigationGuardTest {
    private fun TestScope.open(fake: FakeSessionStore): AppState {
        val state = AppState(fake.store, CoroutineScope(StandardTestDispatcher(testScheduler) + Job()))
        state.sessionCheck.start()
        return state
    }

    private fun slowGuard(gate: CompletableDeferred<Boolean>) = InputGuard(
        save = { gate.await() },
        startSave = {},
        problem = { "저장 중입니다." },
        copy = {},
    )

    private fun TestScope.onDocument(): AppState {
        val state = open(FakeSessionStore(saved = "tester"))
        advanceUntilIdle()
        state.navigate(Route.Space("team"))
        state.navigate(Route.Document("d1"))
        return state
    }

    @Test
    fun `a double back while saving leaves the document once`() = runTest {
        val state = onDocument()
        val gate = CompletableDeferred<Boolean>()
        state.inputGuard = slowGuard(gate)

        state.back()
        state.back()
        runCurrent()
        gate.complete(true)
        advanceUntilIdle()

        assertEquals(listOf(Route.Home, Route.Space("team")), state.backStack.toList())
    }

    @Test
    fun `only the latest request acts after a late save`() = runTest {
        val state = onDocument()
        val gate = CompletableDeferred<Boolean>()
        state.inputGuard = slowGuard(gate)

        state.back()
        state.navigate(Route.Inbox)
        runCurrent()
        gate.complete(true)
        advanceUntilIdle()

        assertEquals(listOf(Route.Home, Route.Space("team"), Route.Document("d1"), Route.Inbox), state.backStack.toList())
    }

    @Test
    fun `an account switch during the save drops the pending navigation`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        state.navigate(Route.Space("team"))
        state.navigate(Route.Document("d1"))
        val gate = CompletableDeferred<Boolean>()
        state.inputGuard = slowGuard(gate)

        state.navigate(Route.Search("x"))
        runCurrent()
        fake.signIn("other")
        state.onSessionChanged()
        gate.complete(true)
        advanceUntilIdle()

        assertEquals(listOf<Route>(Route.Home), state.backStack.toList())
    }
}
