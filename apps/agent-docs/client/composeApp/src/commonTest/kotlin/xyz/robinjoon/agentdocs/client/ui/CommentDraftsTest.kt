package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
import xyz.robinjoon.agentdocs.client.editor.CommentAnchor
import xyz.robinjoon.agentdocs.client.ui.document.CommentDraft
import xyz.robinjoon.agentdocs.client.ui.document.CommentDrafts
import xyz.robinjoon.agentdocs.client.ui.document.CommentTarget

/** The web's CommentDrafts rules for unsent comments, the account they belong to and the close warning. */
class CommentDraftsTest {
    private val docComment = CommentTarget.New("d1", null)
    private val textComment = CommentTarget.New("d1", CommentAnchor.Text("b1", 0, 3, "본문"))
    private val reply = CommentTarget.Reply("d1", "t1")
    private val edit = CommentTarget.Edit("d1", "t1", "c1")
    private val elsewhere = CommentTarget.Reply("d2", "t9")

    private fun TestScope.drafts() = CommentDrafts(CoroutineScope(StandardTestDispatcher(testScheduler) + Job()))

    @Test
    fun `each box keeps its own text and only boxes off screen are parked, in the order they were started`() = runTest {
        val drafts = drafts()
        drafts.change(reply, CommentDraft("답글"))
        drafts.change(textComment, CommentDraft("새 댓글"))
        drafts.change(elsewhere, CommentDraft("다른 문서"))
        drafts.change(edit, CommentDraft("고친 글"))
        drafts.change(reply, CommentDraft("답글 고침"))
        assertNull(drafts[docComment], "an anchor of its own is another box")

        assertEquals(listOf(reply, textComment, edit), drafts.parked("d1").map { it.first })
        assertEquals("답글 고침", drafts.parked("d1").first().second.body)

        // The same box can show twice, in the rail and in a drawer: closing one keeps it on screen.
        val rail = drafts.register(reply)
        val drawer = drafts.register(reply)
        assertEquals(listOf(textComment, edit), drafts.parked("d1").map { it.first })
        rail()
        assertEquals(listOf(textComment, edit), drafts.parked("d1").map { it.first })
        drawer()
        assertEquals(listOf(reply, textComment, edit), drafts.parked("d1").map { it.first })
        assertEquals(4, drafts.count)
    }

    @Test
    fun `a sent comment removes only its own box and a failed one keeps the text marked`() = runTest {
        val drafts = drafts()
        drafts.change(reply, CommentDraft("답글"))
        drafts.change(edit, CommentDraft("고친 글"))
        val answer = CompletableDeferred<Boolean>()
        val sent = mutableListOf<String>()

        drafts.send(reply, "답글") { body -> sent += body; answer.await() }
        runCurrent()
        assertEquals(CommentDraft("답글", busy = true), drafts[reply])
        answer.complete(false)
        advanceUntilIdle()
        assertEquals(CommentDraft("답글", failed = true), drafts[reply])

        drafts.send(reply, "답글") { true }
        advanceUntilIdle()
        assertNull(drafts[reply])
        assertEquals(CommentDraft("고친 글"), drafts[edit], "the other box is untouched")
        assertEquals(listOf("답글"), sent)

        drafts.send(edit, "고친 글") { error("연결이 끊겼습니다") }
        advanceUntilIdle()
        assertEquals(CommentDraft("고친 글", failed = true), drafts[edit], "an error counts as a failed send")
    }

    @Test
    fun `another account starts empty and an answer for the old one does not bring its text back`() = runTest {
        val drafts = drafts()
        drafts.follow("https://docs.test\ntester")
        drafts.change(edit, CommentDraft("고친 글"))
        val answer = CompletableDeferred<Boolean>()
        drafts.change(reply, CommentDraft("답글"))
        drafts.send(reply, "답글") { answer.await() }
        runCurrent()

        drafts.follow("https://docs.test\ntester")
        assertEquals(2, drafts.count, "the same account keeps its drafts")

        drafts.follow("https://docs.test\nother")
        assertEquals(0, drafts.count)
        answer.complete(false)
        advanceUntilIdle()
        assertEquals(0, drafts.count)
        assertEquals(emptyList(), drafts.parked("d1"))
    }

    private fun TestScope.open(fake: FakeSessionStore): AppState {
        val state = AppState(fake.store, CoroutineScope(StandardTestDispatcher(testScheduler) + Job()))
        state.sessionCheck.start()
        return state
    }

    @Test
    fun `the window hides one account's drafts from the next and keeps them through a lost login`() = runTest {
        val fake = FakeSessionStore(saved = "tester")
        val state = open(fake)
        advanceUntilIdle()
        state.commentDrafts.change(reply, CommentDraft("답글"))

        // The login runs out while the app is open: the drafts wait behind the login screen.
        fake.expireOnNextCall = true
        runCatching { state.store.home() }
        advanceUntilIdle()
        assertTrue(state.sessionLost)
        assertEquals(1, state.commentDrafts.count)
        fake.signIn("tester")
        state.onSessionChanged()
        assertEquals(CommentDraft("답글"), state.commentDrafts[reply], "the same account gets them back")

        fake.signIn("other")
        state.onSessionChanged()
        assertEquals(0, state.commentDrafts.count, "another account never sees them")

        state.commentDrafts.change(edit, CommentDraft("고친 글"))
        state.logout()
        advanceUntilIdle()
        assertEquals(0, state.commentDrafts.count, "logging out to the local sample drops them")
    }

    @Test
    fun `closing with unsent comments asks first, then saves open input and closes`() = runTest {
        val lifecycle = AppLifecycle()
        var unsent = 1
        val saves = mutableListOf<Unit>()
        lifecycle.attach(this, guard = { InputGuard({ saves += Unit; true }, {}, { "" }, {}) }, unsent = { unsent })
        var closed = 0

        lifecycle.requestClose { closed++ }
        assertTrue(lifecycle.unsentHeld)
        lifecycle.requestClose { closed++ }
        assertEquals(0, closed)
        assertEquals(0, saves.size, "nothing is saved before the user decides")

        lifecycle.cancelClose()
        assertFalse(lifecycle.unsentHeld)
        advanceUntilIdle()
        assertEquals(0, closed, "계속 쓰기 keeps the window")

        lifecycle.requestClose { closed++ }
        lifecycle.closeDespiteUnsent()
        advanceUntilIdle()
        assertEquals(1, closed)
        assertEquals(1, saves.size, "open input is still saved before closing")

        unsent = 0
        lifecycle.requestClose { closed++ }
        advanceUntilIdle()
        assertFalse(lifecycle.unsentHeld)
        assertEquals(2, closed, "with nothing unsent it closes as before")
    }
}
