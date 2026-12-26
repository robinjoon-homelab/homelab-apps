package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import xyz.robinjoon.agentdocs.client.AppLifecycle

/** Window close and pause must not lose input typed just before them. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLifecycleTest {
    private class Open(val input: TypedInput, val lifecycle: AppLifecycle) {
        var closed = 0
        val close: () -> Unit = { closed++ }
    }

    /** An open document registered the way the flow screen does it. */
    private fun TestScope.open(): Open {
        val input = TypedInput(this)
        val lifecycle = AppLifecycle()
        lifecycle.attach(this) { input.guard }
        return Open(input, lifecycle)
    }

    @Test
    fun `close goes ahead at once when nothing is open`() = runTest {
        var closed = 0
        AppLifecycle().requestClose { closed++ }
        assertEquals(1, closed)

        val attached = AppLifecycle()
        attached.attach(this) { null }
        attached.requestClose { closed++ }
        assertEquals(2, closed)
    }

    @Test
    fun `close saves input typed just before it, then closes`() = runTest {
        val open = open()
        open.input.type("마지막 입력")
        open.lifecycle.requestClose(open.close)
        runCurrent()

        assertEquals(0, currentTime, "the close does not wait for the typing pause")
        assertEquals(listOf("마지막 입력"), open.input.saves)
        assertEquals(1, open.closed)
    }

    @Test
    fun `close waits for a save on its way and input typed during it`() = runTest {
        val open = open()
        open.input.gate = CompletableDeferred()
        open.input.type("1")
        open.input.guard.startSave()
        runCurrent()
        open.input.type("12")

        open.lifecycle.requestClose(open.close)
        runCurrent()
        assertEquals(0, open.closed, "the window stays open while the request is unanswered")
        assertTrue(open.lifecycle.closing)

        open.input.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("1", "12"), open.input.saves)
        assertEquals(1, open.closed)
        assertFalse(open.lifecycle.closing)
    }

    @Test
    fun `failed save keeps the window open with the input, and a retry closes`() = runTest {
        val open = open()
        open.input.failWith = IllegalStateException("서버에 연결하지 못했습니다.")
        open.input.type("보존할 입력")
        open.lifecycle.requestClose(open.close)
        advanceUntilIdle()

        assertEquals(0, open.closed)
        assertTrue(open.lifecycle.held)
        assertEquals("보존할 입력", open.input.text)

        open.input.failWith = null
        open.lifecycle.retryClose()
        advanceUntilIdle()
        assertEquals(1, open.closed)
        assertFalse(open.lifecycle.held)
        assertEquals(listOf("보존할 입력"), open.input.saves)
    }

    @Test
    fun `overlapping change elsewhere holds the close for the user's choice`() = runTest {
        val open = open()
        open.input.refuses = true
        open.input.type("내 입력")
        open.lifecycle.requestClose(open.close)
        advanceUntilIdle()

        assertEquals(0, open.closed)
        assertTrue(open.lifecycle.held)
        assertEquals("내 입력", open.input.text)
    }

    @Test
    fun `cancelled close stays open even when the save then succeeds`() = runTest {
        val open = open()
        open.input.gate = CompletableDeferred()
        open.input.type("1")
        open.lifecycle.requestClose(open.close)
        runCurrent()
        open.lifecycle.cancelClose()
        open.input.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(0, open.closed)
        assertEquals(1, open.input.saves.size, "the save already sent still finishes")
    }

    @Test
    fun `discarding closes without saving`() = runTest {
        val open = open()
        open.input.failWith = IllegalStateException("오프라인")
        open.input.type("버릴 입력")
        open.lifecycle.requestClose(open.close)
        advanceUntilIdle()
        assertTrue(open.lifecycle.held)

        open.lifecycle.closeWithoutSaving()
        assertEquals(1, open.closed)
        assertFalse(open.lifecycle.held)
        assertEquals(emptyList(), open.input.saves)
    }

    @Test
    fun `a second close request while saving closes once`() = runTest {
        val open = open()
        open.input.gate = CompletableDeferred()
        open.input.type("1")
        open.lifecycle.requestClose(open.close)
        open.lifecycle.requestClose(open.close)
        open.input.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, open.closed)
        assertEquals(1, open.input.saves.size)
    }

    @Test
    fun `going to the background starts the save without waiting for the pause`() = runTest {
        val open = open()
        open.input.type("백그라운드 직전")
        open.lifecycle.background()
        runCurrent()

        assertEquals(0, currentTime)
        assertEquals(listOf("백그라운드 직전"), open.input.saves)
        assertEquals(0, open.closed)
    }

    @Test
    fun `a detached app neither saves nor blocks a close`() = runTest {
        val input = TypedInput(this)
        val lifecycle = AppLifecycle()
        val detach = lifecycle.attach(this) { input.guard }
        input.type("남은 입력")
        detach()
        var closed = 0
        lifecycle.requestClose { closed++ }
        lifecycle.background()
        assertEquals(1, closed)
        assertEquals(emptyList(), input.saves)
    }
}
