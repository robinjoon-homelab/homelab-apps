package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import kotlin.test.Test
import kotlin.test.assertEquals
import xyz.robinjoon.agentdocs.client.ClientComment
import xyz.robinjoon.agentdocs.client.ClientThread
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/** The web's CommentEditor keys for @ mentions in the new comment, reply and edit boxes, on sample logins only. */
@OptIn(ExperimentalTestApi::class)
class CommentMentionUiTest {
    private val logins = listOf("sample-a", "sample-b", "other")
    private val thread = ClientThread(
        id = "t1",
        comments = listOf(ClientComment(author = "sample-a", body = "처음 댓글", id = "c1", own = true)),
        status = "open",
    )

    private class Sent {
        val started = mutableListOf<String>()
        val replies = mutableListOf<String>()
        val edits = mutableListOf<String>()
        var cancelled = 0
    }

    private fun ComposeUiTest.rail(sent: Sent, pending: Boolean, active: Boolean) = setContent {
        AgentDocsTheme(ThemeMode.LIGHT) {
            CommentRail(
                threads = listOf(thread),
                loadError = null,
                onRetry = {},
                login = "sample-a",
                canComment = true,
                canEdit = true,
                filter = ThreadFilter.OPEN,
                onFilter = {},
                activeThreadId = if (active) thread.id else null,
                onActivate = {},
                pending = if (pending) PendingComment(null) else null,
                pendingQuote = null,
                onDocumentComment = {},
                onCancelPending = { sent.cancelled++ },
                onStart = { body -> sent.started += body; true },
                actions = ThreadActions(
                    reply = { _, body -> sent.replies += body; true },
                    resolve = {},
                    reopen = {},
                    editComment = { _, body -> sent.edits += body; true },
                    deleteComment = {},
                    react = null,
                    suggest = null,
                    decide = null,
                    startReanchor = {},
                    openRevision = {},
                ),
                onCollapse = null,
                onClose = null,
                mentionLogins = logins,
            )
        }
    }

    private fun ComposeUiTest.box(placeholder: String) = onNode(hasSetTextAction() and hasContentDescription(placeholder))

    /** A row of the mention list; the thread's own author chip shows "@login" too. */
    private fun ComposeUiTest.candidate(login: String) =
        onNode(hasText("@$login") and hasAnyAncestor(hasContentDescription("멘션")))

    private fun SemanticsNodeInteraction.text(): String =
        fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun SemanticsNodeInteraction.press(key: Key) = performKeyInput { pressKey(key) }

    @Test
    fun `arrows move the highlight and Enter or Tab insert the login in the new comment box`() = runComposeUiTest {
        val sent = Sent()
        rail(sent, pending = true, active = false)
        val box = box("댓글을 남기세요. @로 멘션 (⌘Enter)")

        box.performTextInput("hi @sa")
        onNodeWithContentDescription("멘션").assertExists()
        candidate("sample-a").assertIsSelected()
        candidate("sample-b").assertIsNotSelected()
        candidate("other").assertDoesNotExist()

        box.press(Key.DirectionDown)
        candidate("sample-b").assertIsSelected()
        box.press(Key.DirectionDown)
        candidate("sample-a").assertIsSelected()
        box.press(Key.DirectionUp)
        candidate("sample-b").assertIsSelected()
        box.press(Key.Enter)
        assertEquals("hi @sample-b ", box.text())
        onNodeWithContentDescription("멘션").assertDoesNotExist()

        box.performTextInput("@o")
        box.press(Key.Tab)
        assertEquals("hi @sample-b @other ", box.text(), "Tab inserts too and keeps focus in the box")

        // With no match the list says so; Enter then inserts nothing and adds no line break.
        box.performTextInput("@zz")
        onNodeWithText("결과 없음").assertExists()
        box.press(Key.Enter)
        assertEquals("hi @sample-b @other @zz", box.text())

        // Esc closes only the list; a box with text is not cancelled.
        box.press(Key.Escape)
        onNodeWithContentDescription("멘션").assertDoesNotExist()
        box.press(Key.Escape)
        assertEquals(0, sent.cancelled)

        box.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Enter) } }
        waitUntil(timeoutMillis = 5_000) { sent.started.size == 1 }
        assertEquals(listOf("hi @sample-b @other @zz"), sent.started)
        waitUntil(timeoutMillis = 5_000) { box.text().isEmpty() }
    }

    @Test
    fun `clicking a candidate inserts it and the reply box sends it`() = runComposeUiTest {
        val sent = Sent()
        rail(sent, pending = false, active = true)
        val box = box("답글 (⌘Enter)")

        box.performTextInput("@")
        candidate("sample-a").assertExists()
        candidate("other").assertExists()
        candidate("other").performClick()
        assertEquals("@other ", box.text())
        onNodeWithContentDescription("멘션").assertDoesNotExist()

        box.performTextInput("확인")
        onNodeWithText("답글").performClick()
        waitUntil(timeoutMillis = 5_000) { sent.replies.size == 1 }
        assertEquals(listOf("@other 확인"), sent.replies)
    }

    @Test
    fun `Esc cancels only an unchanged box and the edit box offers mentions`() = runComposeUiTest {
        val sent = Sent()
        rail(sent, pending = true, active = false)

        // An empty new comment box is cancelled by Esc like the web.
        box("댓글을 남기세요. @로 멘션 (⌘Enter)").press(Key.Escape)
        assertEquals(1, sent.cancelled)

        onNodeWithText("수정").performClick()
        box("댓글 수정").press(Key.Escape)
        box("댓글 수정").assertDoesNotExist()

        onNodeWithText("수정").performClick()
        val edit = box("댓글 수정")
        edit.performTextInput(" @sa")
        candidate("sample-a").assertIsSelected()
        edit.press(Key.Enter)
        assertEquals("처음 댓글 @sample-a ", edit.text())
        edit.press(Key.Escape)
        edit.assertExists()
        edit.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Enter) } }
        waitUntil(timeoutMillis = 5_000) { sent.edits.size == 1 }
        assertEquals(listOf("처음 댓글 @sample-a"), sent.edits)
    }
}
