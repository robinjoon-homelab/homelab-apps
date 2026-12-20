package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import xyz.robinjoon.agentdocs.client.ClientComment
import xyz.robinjoon.agentdocs.client.ClientThread
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/**
 * Unsent comments are kept like the web's CommentDrafts while the rail closes, the filter changes or another
 * document opens, on sample data and a clipboard that never reaches the system.
 */
@OptIn(ExperimentalTestApi::class)
@Suppress("DEPRECATION") // ClipboardManager is what the rail copies through.
class CommentDraftUiTest {
    private class FakeClipboard : ClipboardManager {
        var text: String? = null
        override fun getText() = text?.let(::AnnotatedString)
        override fun setText(annotatedString: AnnotatedString) {
            text = annotatedString.text
        }
    }

    /** The rail of one document with switches a test flips, as the document screen does. */
    private class Host {
        var showRail by mutableStateOf(true)
        var filter by mutableStateOf(ThreadFilter.OPEN)
        var documentId by mutableStateOf("d1")
        var active by mutableStateOf<String?>("t1")
        var pending by mutableStateOf<PendingComment?>(null)
        var canComment by mutableStateOf(true)
        var answer: suspend () -> Boolean = { true }
        val sent = mutableListOf<String>()
        var cancelled = 0
        val clipboard = FakeClipboard()
        lateinit var drafts: CommentDrafts
    }

    private fun thread(documentId: String, id: String, vararg comments: ClientComment) =
        ClientThread(id, comments.toList(), "open", documentId = documentId)

    private val threads = mapOf(
        "d1" to listOf(
            thread("d1", "t1", ClientComment("sample-a", "확인 부탁 @sa", "c1", own = true, authorLogin = "sample-a")),
            thread(
                "d1", "t2",
                ClientComment("Claude Code (claude.ai)", "에이전트가 정리했습니다", "c2", agent = true, own = false, authorLogin = "person"),
            ),
        ),
        "d2" to listOf(thread("d2", "t9", ClientComment("sample-b", "다른 문서", "c9", own = false, authorLogin = "sample-b"))),
    )

    private fun ComposeUiTest.rail(host: Host) = setContent {
        val scope = rememberCoroutineScope()
        val drafts = remember { CommentDrafts(scope).also { host.drafts = it } }
        CompositionLocalProvider(LocalCommentDrafts provides drafts, LocalClipboardManager provides host.clipboard) {
            AgentDocsTheme(ThemeMode.LIGHT) {
                if (host.showRail) {
                    CommentRail(
                        threads = threads.getValue(host.documentId),
                        loadError = null,
                        onRetry = {},
                        login = "sample-a",
                        canComment = host.canComment,
                        canEdit = true,
                        filter = host.filter,
                        onFilter = { host.filter = it },
                        activeThreadId = host.active,
                        onActivate = { host.active = it.id },
                        pending = host.pending,
                        pendingQuote = null,
                        onDocumentComment = { host.pending = PendingComment(null) },
                        onCancelPending = {
                            host.cancelled++
                            host.pending = null
                        },
                        onStart = { body -> host.sent += body; host.answer() },
                        actions = ThreadActions(
                            reply = { _, body -> host.sent += body; host.answer() },
                            resolve = {},
                            reopen = {},
                            editComment = { _, body -> host.sent += body; host.answer() },
                            deleteComment = {},
                            react = null,
                            suggest = null,
                            decide = null,
                            startReanchor = {},
                            openRevision = {},
                        ),
                        onCollapse = null,
                        onClose = null,
                        mentionLogins = listOf("sample-a", "sample-b"),
                        documentId = host.documentId,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.box(placeholder: String) = onNode(hasSetTextAction() and hasContentDescription(placeholder))

    private fun SemanticsNodeInteraction.text(): String = fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private val reply = CommentTarget.Reply("d1", "t1")

    @Test
    fun `typed text survives closing the rail and opening another document`() = runComposeUiTest {
        val host = Host()
        rail(host)
        box("답글 (⌘Enter)").performTextInput("답글 초안")

        host.showRail = false
        waitForIdle()
        host.showRail = true
        waitForIdle()
        assertEquals("답글 초안", box("답글 (⌘Enter)").text())

        host.documentId = "d2"
        host.active = "t9"
        waitForIdle()
        assertEquals("", box("답글 (⌘Enter)").text(), "another document's box starts empty")
        onNodeWithText("다른 위치에 작성 중인 댓글", substring = true).assertDoesNotExist()

        host.documentId = "d1"
        host.active = "t1"
        waitForIdle()
        assertEquals("답글 초안", box("답글 (⌘Enter)").text())
        assertEquals(0, host.sent.size)
    }

    @Test
    fun `a box off screen is listed, copied and deleted only after confirming`() = runComposeUiTest {
        val host = Host()
        rail(host)
        box("답글 (⌘Enter)").performTextInput("답글 초안")

        host.filter = ThreadFilter.DETACHED
        waitForIdle()
        onNodeWithText("▶ 다른 위치에 작성 중인 댓글 1개").performClick()
        assertEquals("답글 초안", onNodeWithContentDescription("보관한 댓글 1").text(), "shown read-only")
        onNodeWithContentDescription("보관한 댓글 1 복사").performClick()
        assertEquals("답글 초안", host.clipboard.text)

        onNodeWithContentDescription("보관한 댓글 1 초안 삭제").performClick()
        onNodeWithText("보관한 댓글 1의 초안을 지울까요?").assertExists()
        onNode(hasText("취소") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(CommentDraft("답글 초안"), host.drafts[reply])

        onNodeWithContentDescription("보관한 댓글 1 초안 삭제").performClick()
        onNode(hasText("삭제") and hasAnyAncestor(isDialog())).performClick()
        waitForIdle()
        assertNull(host.drafts[reply])
        onNodeWithText("다른 위치에 작성 중인 댓글", substring = true).assertDoesNotExist()

        host.filter = ThreadFilter.OPEN
        waitForIdle()
        assertEquals("", box("답글 (⌘Enter)").text())
    }

    @Test
    fun `a failed send keeps the text and a sent one clears only its own box, even after the rail closed`() = runComposeUiTest {
        val host = Host()
        rail(host)
        host.pending = PendingComment(null)
        waitForIdle()
        box("답글 (⌘Enter)").performTextInput("답글 초안")
        box("댓글을 남기세요. @로 멘션 (⌘Enter)").performTextInput("새 댓글")

        host.answer = { false }
        onNodeWithText("댓글").performClick()
        waitForIdle()
        onNodeWithText("댓글이 저장되지 않았습니다. 입력은 남아 있습니다. 연결과 권한을 확인한 뒤 다시 제출하세요.").assertExists()
        assertEquals("새 댓글", box("댓글을 남기세요. @로 멘션 (⌘Enter)").text())

        host.answer = { true }
        onNodeWithText("댓글").performClick()
        waitForIdle()
        assertEquals("", box("댓글을 남기세요. @로 멘션 (⌘Enter)").text())
        assertEquals("답글 초안", box("답글 (⌘Enter)").text(), "the reply box keeps its text")
        assertEquals(listOf("새 댓글", "새 댓글"), host.sent)

        // The answer arrives after the rail closed: the reply's draft still goes.
        val gate = CompletableDeferred<Boolean>()
        host.answer = { gate.await() }
        onNodeWithText("답글").performClick()
        waitForIdle()
        host.showRail = false
        waitForIdle()
        gate.complete(true)
        waitUntil(timeoutMillis = 5_000) { host.drafts[reply] == null }
        assertEquals(0, host.drafts.count)
    }

    @Test
    fun `cancel throws a box away while Esc keeps a changed one`() = runComposeUiTest {
        val host = Host()
        rail(host)
        host.pending = PendingComment(null)
        waitForIdle()
        val box = box("댓글을 남기세요. @로 멘션 (⌘Enter)")
        box.performTextInput("지울 글")
        box.performKeyInput { pressKey(Key.Escape) }
        assertEquals(0, host.cancelled, "Esc does not throw typed text away")

        onNode(hasText("취소") and hasAnyAncestor(hasContentDescription("댓글"))).performClick()
        waitForIdle()
        assertEquals(1, host.cancelled)
        assertEquals(0, host.drafts.count)
    }

    @Test
    fun `the edit box opens without the mention list and a closed edit can be picked up again`() = runComposeUiTest {
        val host = Host()
        host.active = null
        rail(host)
        onNodeWithText("수정").performClick()
        val edit = box("댓글 수정")
        assertEquals("확인 부탁 @sa", edit.text())
        waitForIdle()
        onNodeWithContentDescription("멘션").assertDoesNotExist()

        edit.performTextInput("m")
        onNodeWithContentDescription("멘션").assertExists()
        edit.performKeyInput { pressKey(Key.Escape) }

        host.showRail = false
        waitForIdle()
        host.showRail = true
        waitForIdle()
        onNodeWithText("▶ 다른 위치에 작성 중인 댓글 1개").assertExists()
        onNodeWithText("수정").performClick()
        assertEquals("확인 부탁 @sam", box("댓글 수정").text())
        onNodeWithContentDescription("멘션").assertDoesNotExist()
        onNodeWithText("다른 위치에 작성 중인 댓글", substring = true).assertDoesNotExist()
    }

    @Test
    fun `an agent's comment names the agent, its host and the person it wrote for`() = runComposeUiTest {
        val host = Host()
        rail(host)
        onNodeWithText("Claude Code").assertExists()
        onNodeWithText("claude.ai · @person 위임").assertExists()
        onNodeWithText("@sample-a").assertExists()
    }

    @Test
    fun `a kept draft on its way or without permission can be copied but not deleted`() = runComposeUiTest {
        val host = Host()
        rail(host)
        val other = CommentTarget.Reply("d1", "t2")
        runOnIdle { host.drafts.change(other, CommentDraft("보내는 중인 초안", busy = true)) }
        onNodeWithText("▶ 다른 위치에 작성 중인 댓글 1개").performClick()
        onNodeWithContentDescription("보관한 댓글 1 초안 삭제").assertIsNotEnabled()

        runOnIdle { host.drafts.change(other, CommentDraft("권한 없는 초안")) }
        host.canComment = false
        waitForIdle()
        onNodeWithContentDescription("보관한 댓글 1 초안 삭제").assertIsNotEnabled()
        onNodeWithContentDescription("보관한 댓글 1 복사").performClick()
        assertEquals("권한 없는 초안", host.clipboard.text)
    }
}
