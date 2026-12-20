package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import xyz.robinjoon.agentdocs.client.AppLifecycle
import xyz.robinjoon.agentdocs.client.ui.document.DocumentSession
import xyz.robinjoon.agentdocs.client.ui.document.SaveState

/** Window close and pause must not lose input typed during the last second before them. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppLifecycleTest {
    private val start = document(listOf(paragraph("a", "A"), paragraph("b", "B")))

    private class Open(val server: FakeServer, val session: DocumentSession, val lifecycle: AppLifecycle) {
        var closed = 0
        val close: () -> Unit = { closed++ }
    }

    /** An open document registered the way the document screen does it. */
    private fun TestScope.open(): Open {
        val server = FakeServer(start)
        val session = DocumentSession(server.stored, this, save = server::save, load = { server.load(it) })
        val guard = InputGuard(save = session::flush, startSave = session::saveNow, problem = { "" }, copy = {})
        val lifecycle = AppLifecycle()
        lifecycle.attach(this) { guard }
        return Open(server, session, lifecycle)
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
    fun `close saves input typed less than a second ago, then closes`() = runTest {
        val open = open()
        open.session.edit(listOf(paragraph("a", "마지막 입력"), paragraph("b", "B")))
        advanceTimeBy(200)
        open.lifecycle.requestClose(open.close)
        runCurrent()

        assertEquals(200, currentTime, "the close does not wait for the typing pause")
        assertEquals(listOf("마지막 입력", "B"), open.server.saves.single().blocks.texts())
        assertEquals(1, open.closed)
        assertEquals(SaveState.Saved, open.session.state)
    }

    @Test
    fun `close waits for a save on its way and input typed during it`() = runTest {
        val open = open()
        open.server.gate = CompletableDeferred()
        open.session.edit(listOf(paragraph("a", "1")))
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(SaveState.Saving, open.session.state)
        open.session.edit(listOf(paragraph("a", "12")))

        open.lifecycle.requestClose(open.close)
        runCurrent()
        assertEquals(0, open.closed, "the window stays open while the request is unanswered")
        assertTrue(open.lifecycle.closing)

        open.server.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(listOf("1"), listOf("12")), open.server.saves.map { it.blocks.texts() })
        assertEquals(1, open.closed)
        assertFalse(open.lifecycle.closing)
    }

    @Test
    fun `failed save keeps the window open with the input, and a retry closes`() = runTest {
        val open = open()
        open.server.failWith = IllegalStateException("서버에 연결하지 못했습니다.")
        open.session.edit(listOf(paragraph("a", "보존할 입력")))
        open.lifecycle.requestClose(open.close)
        advanceUntilIdle()

        assertEquals(0, open.closed)
        assertTrue(open.lifecycle.held)
        assertEquals(listOf("보존할 입력"), open.session.blocks.texts())
        assertIs<SaveState.Failed>(open.session.state)

        open.server.failWith = null
        open.lifecycle.retryClose()
        advanceUntilIdle()
        assertEquals(1, open.closed)
        assertFalse(open.lifecycle.held)
        assertEquals(listOf("보존할 입력"), open.server.saves.single().blocks.texts())
    }

    @Test
    fun `overlapping change elsewhere holds the close for the user's choice`() = runTest {
        val open = open()
        open.server.changeElsewhere { it.copy(blocks = listOf(paragraph("a", "다른 곳"), paragraph("b", "B"))) }
        open.session.edit(listOf(paragraph("a", "내 입력"), paragraph("b", "B")))
        open.lifecycle.requestClose(open.close)
        advanceUntilIdle()

        assertEquals(0, open.closed)
        assertTrue(open.lifecycle.held)
        assertIs<SaveState.Conflict>(open.session.state)
        assertEquals(listOf("내 입력", "B"), open.session.blocks.texts())
    }

    @Test
    fun `cancelled close stays open even when the save then succeeds`() = runTest {
        val open = open()
        open.server.gate = CompletableDeferred()
        open.session.edit(listOf(paragraph("a", "1")))
        open.lifecycle.requestClose(open.close)
        runCurrent()
        open.lifecycle.cancelClose()
        open.server.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(0, open.closed)
        assertEquals(1, open.server.saves.size, "the save already sent still finishes")
    }

    @Test
    fun `discarding closes without saving`() = runTest {
        val open = open()
        open.server.failWith = IllegalStateException("오프라인")
        open.session.edit(listOf(paragraph("a", "버릴 입력")))
        open.lifecycle.requestClose(open.close)
        advanceUntilIdle()
        assertTrue(open.lifecycle.held)

        open.lifecycle.closeWithoutSaving()
        assertEquals(1, open.closed)
        assertFalse(open.lifecycle.held)
    }

    @Test
    fun `a second close request while saving closes once`() = runTest {
        val open = open()
        open.server.gate = CompletableDeferred()
        open.session.edit(listOf(paragraph("a", "1")))
        open.lifecycle.requestClose(open.close)
        open.lifecycle.requestClose(open.close)
        open.server.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, open.closed)
        assertEquals(1, open.server.saves.size)
    }

    @Test
    fun `going to the background starts the save without waiting for the pause`() = runTest {
        val open = open()
        open.session.edit(listOf(paragraph("a", "백그라운드 직전")))
        advanceTimeBy(100)
        open.lifecycle.background()
        runCurrent()

        assertEquals(100, currentTime)
        assertEquals(listOf("백그라운드 직전"), open.server.saves.single().blocks.texts())
        assertEquals(0, open.closed)
    }

    @Test
    fun `a detached app neither saves nor blocks a close`() = runTest {
        val server = FakeServer(start)
        val session = DocumentSession(server.stored, this, save = server::save, load = { server.load(it) })
        val lifecycle = AppLifecycle()
        val detach = lifecycle.attach(this) { InputGuard(session::flush, session::saveNow, { "" }, {}) }
        detach()
        var closed = 0
        lifecycle.requestClose { closed++ }
        lifecycle.background()
        assertEquals(1, closed)
        assertEquals(0, server.saves.size)
    }
}
