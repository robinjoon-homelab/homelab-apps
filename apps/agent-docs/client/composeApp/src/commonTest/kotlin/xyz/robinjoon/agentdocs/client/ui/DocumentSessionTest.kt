package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import xyz.robinjoon.agentdocs.client.ClientConflict
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ui.document.DocumentMeta
import xyz.robinjoon.agentdocs.client.ui.document.DocumentSession
import xyz.robinjoon.agentdocs.client.ui.document.SaveState
import xyz.robinjoon.agentdocs.client.ui.document.Side

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentSessionTest {
    private val start = document(listOf(paragraph("a", "A"), paragraph("b", "B")))

    private fun TestScope.session(server: FakeServer) =
        DocumentSession(server.stored, this, save = server::save, load = { server.load(it) })

    @Test
    fun `input is saved once about a second after typing stops`() = runTest {
        val server = FakeServer(start)
        val session = session(server)

        session.edit(listOf(paragraph("a", "A1"), paragraph("b", "B")))
        advanceTimeBy(500)
        session.edit(listOf(paragraph("a", "A12"), paragraph("b", "B")))
        advanceTimeBy(999)
        assertEquals(SaveState.Pending, session.state)
        assertEquals(0, server.saves.size)
        advanceUntilIdle()

        assertEquals(1, server.saves.size)
        assertEquals(listOf("A12", "B"), server.saves.single().blocks.texts())
        assertEquals(SaveState.Saved, session.state)
        assertEquals(2, session.base.version)
    }

    @Test
    fun `input typed during a save is sent next, coalesced to the latest`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.gate = CompletableDeferred()

        session.edit(listOf(paragraph("a", "1")))
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(SaveState.Saving, session.state)
        session.edit(listOf(paragraph("a", "12")))
        session.edit(listOf(paragraph("a", "123")))
        server.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(listOf("1"), listOf("123")), server.saves.map { it.blocks.texts() })
        assertEquals(SaveState.Saved, session.state)
    }

    @Test
    fun `a stale save merges changes made elsewhere and saves again`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.changeElsewhere { it.copy(blocks = listOf(paragraph("a", "A"), paragraph("b", "B theirs"))) }

        session.edit(listOf(paragraph("a", "A mine"), paragraph("b", "B")))
        advanceUntilIdle()

        assertEquals(SaveState.Saved, session.state)
        assertEquals(listOf("A mine", "B theirs"), server.stored.blocks.texts())
        assertEquals(listOf("A mine", "B theirs"), session.blocks.texts())
    }

    @Test
    fun `an overlapping change waits for the user's choice and keeps the input`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.changeElsewhere { it.copy(blocks = listOf(paragraph("a", "A theirs"), paragraph("b", "B"))) }

        session.edit(listOf(paragraph("a", "A mine"), paragraph("b", "B")))
        advanceUntilIdle()

        val conflict = assertIs<SaveState.Conflict>(session.state)
        assertEquals(listOf("a"), conflict.merge.conflicts.map { it.id })
        assertEquals(listOf("A mine", "B"), session.blocks.texts())

        session.resolve(mapOf("a" to Side.MINE), null)
        advanceUntilIdle()

        assertEquals(SaveState.Saved, session.state)
        assertEquals(listOf("A mine", "B"), server.stored.blocks.texts())
    }

    @Test
    fun `resolving without a choice for every conflict keeps asking`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.changeElsewhere { it.copy(blocks = listOf(paragraph("a", "A theirs"), paragraph("b", "B theirs"))) }
        session.edit(listOf(paragraph("a", "A mine"), paragraph("b", "B mine")))
        advanceUntilIdle()

        session.resolve(mapOf("a" to Side.MINE), null)
        advanceUntilIdle()

        assertIs<SaveState.Conflict>(session.state)
        assertEquals(0, server.saves.size)
    }

    @Test
    fun `a failed save keeps the input and a retry sends it`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.failWith = IllegalStateException("네트워크 오류")

        session.edit(listOf(paragraph("a", "A1")))
        advanceUntilIdle()
        assertEquals(SaveState.Failed("네트워크 오류"), session.state)

        server.failWith = null
        session.saveNow()
        advanceUntilIdle()

        assertEquals(SaveState.Saved, session.state)
        assertEquals(listOf("A1"), server.stored.blocks.texts())
    }

    @Test
    fun `without edit permission nothing is sent`() = runTest {
        val server = FakeServer(document(start.blocks, permission = "comment"))
        val session = session(server)

        session.edit(listOf(paragraph("a", "A1")))
        advanceUntilIdle()

        assertIs<SaveState.Failed>(session.state)
        assertEquals(0, server.saves.size)
        assertTrue(session.hasUnsaved)
    }

    @Test
    fun `header fields are saved right away and kept when someone else changed the body`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.changeElsewhere { it.copy(blocks = listOf(paragraph("a", "A theirs"), paragraph("b", "B"))) }

        session.editMeta(DocumentMeta("새 제목", "guides/doc", "in_review", listOf("기획")))
        advanceUntilIdle()

        assertEquals("새 제목", server.stored.summary.title)
        assertEquals("in_review", server.stored.status)
        assertEquals(listOf("기획"), server.stored.tags)
        assertEquals(listOf("A theirs", "B"), session.blocks.texts())
    }

    @Test
    fun `refresh without local input takes the server body`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.changeElsewhere { it.copy(blocks = listOf(paragraph("z", "Z"))) }

        assertTrue(session.refresh())

        assertEquals(listOf("Z"), session.blocks.texts())
        assertEquals(SaveState.Saved, session.state)
        assertEquals(server.stored.version, session.base.version)
    }

    @Test
    fun `flush reports whether everything reached the server`() = runTest {
        val server = FakeServer(start)
        val session = session(server)

        session.edit(listOf(paragraph("a", "A1")))
        assertTrue(session.flush())
        assertEquals(listOf("A1"), server.stored.blocks.texts())
    }

    @Test
    fun `a revoked document stops saving and reading but keeps the input`() = runTest {
        val server = FakeServer(start)
        val session = session(server)

        session.edit(listOf(paragraph("a", "남길 입력")))
        session.revoke("not_found")
        advanceUntilIdle()
        server.changeElsewhere { it.copy(blocks = listOf(paragraph("a", "theirs"))) }

        assertEquals(false, session.writable)
        assertEquals(false, session.refresh())
        assertEquals(false, session.flush())
        assertEquals(0, server.saves.size)
        assertEquals(listOf("남길 입력"), session.blocks.texts())
        assertTrue(session.hasUnsaved)
    }

    @Test
    fun `a permission change pauses saving until the latest document allows editing`() = runTest {
        val server = FakeServer(start)
        val session = session(server)
        server.changeElsewhere { it.copy(permission = "comment") }

        session.recheckAccess()
        assertEquals(false, session.writable)
        session.edit(listOf(paragraph("a", "A1")))
        advanceUntilIdle()
        assertEquals(0, server.saves.size)

        server.changeElsewhere { it.copy(permission = "edit") }
        session.recheckAccess()
        advanceUntilIdle()

        assertTrue(session.writable)
        assertEquals(listOf("A1"), server.stored.blocks.texts())
        assertEquals(SaveState.Saved, session.state)
    }
}
