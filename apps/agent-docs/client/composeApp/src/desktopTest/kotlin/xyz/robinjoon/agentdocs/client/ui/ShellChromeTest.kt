package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.TestTimeSource
import kotlinx.coroutines.runBlocking
import xyz.robinjoon.agentdocs.client.AppLifecycle
import xyz.robinjoon.agentdocs.client.ui.common.AVATAR_RETRY_MILLIS
import xyz.robinjoon.agentdocs.client.ui.common.AvatarSource
import xyz.robinjoon.agentdocs.client.ui.document.CommentDraft
import xyz.robinjoon.agentdocs.client.ui.document.CommentTarget
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import xyz.robinjoon.agentdocs.client.ui.common.ActorChip
import xyz.robinjoon.agentdocs.client.ui.common.LocalAvatarSource
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/** The shell around the screens: the folded top bar, the Mac back key and people's pictures. */
@OptIn(ExperimentalTestApi::class)
class ShellChromeTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cancel() = scope.cancel()

    private fun ComposeUiTest.bar(scrollAway: Boolean) = setContent {
        ScrollAwayBar(
            scrollAway = scrollAway,
            resetKey = null,
            bar = { Text("상단 바", Modifier.fillMaxWidth().height(44.dp).testTag("bar")) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(Modifier.fillMaxSize().testTag("list"), rememberLazyListState()) {
                items(100) { Text("줄 $it", Modifier.fillMaxWidth().height(40.dp)) }
            }
        }
    }

    private fun ComposeUiTest.barBottom(): Float = onNodeWithTag("bar").fetchSemanticsNode().boundsInRoot.bottom

    @Test
    fun `the folded bar scrolls away with the page and returns only at the top`() = runComposeUiTest {
        bar(scrollAway = true)
        assertTrue(barBottom() > 0f)

        onNodeWithTag("list").performTouchInput { swipeUp() }
        waitForIdle()
        assertTrue(barBottom() <= 0f, "scrolling down hides the bar")

        // A little way back up the bar stays away, as it sits above the first line on the web.
        onNodeWithTag("list").performTouchInput { swipe(Offset(centerX, centerY), Offset(centerX, centerY + 60f)) }
        waitForIdle()
        assertTrue(barBottom() <= 0f, "the bar comes back only with the top of the page")

        repeat(10) { onNodeWithTag("list").performTouchInput { swipeDown() } }
        waitForIdle()
        onNodeWithText("줄 0").assertExists()
        assertTrue(barBottom() > 0f, "at the top the bar is back")

        onNodeWithTag("list").performMouseInput { moveTo(center); scroll(20f) }
        waitForIdle()
        assertTrue(barBottom() <= 0f, "a mouse wheel hides it too")
    }

    @Test
    fun `the narrow bar stays while the content scrolls`() = runComposeUiTest {
        bar(scrollAway = false)
        onNodeWithTag("list").performTouchInput { swipeUp() }
        onNodeWithTag("list").performMouseInput { moveTo(center); scroll(20f) }
        waitForIdle()
        assertTrue(barBottom() > 0f)
        onNodeWithText("줄 0").assertDoesNotExist()
    }

    @Test
    fun `Cmd+Left goes back unless a text field takes it for the line start`() = runComposeUiTest {
        val state = AppState(FakeSessionStore().store, scope)
        setContent { AgentDocsTheme(ThemeMode.LIGHT) { AppRoot(state) } }
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("이 기기에만 저장", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        runOnIdle { state.navigate(Route.Search("", null)) }

        val field = onNode(hasSetTextAction() and hasContentDescription("검색어"))
        field.performClick()
        field.performTextInput("기기")
        field.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionLeft) } }
        assertTrue(state.route is Route.Search, "in a text field the key moves the cursor")

        // Focus on a plain button; the history arrows are left out, as focusing one opens its tooltip.
        val plain = hasClickAction() and !hasContentDescription("뒤로") and !hasContentDescription("앞으로")
        onAllNodes(plain)[0].requestFocus()
        onAllNodes(isRoot())[0].performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionLeft) } }
        runOnIdle { assertEquals(Route.Home, state.route) }

        // Nothing to go back to: the key is left alone.
        onAllNodes(plain)[0].requestFocus()
        onAllNodes(isRoot())[0].performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionLeft) } }
        runOnIdle { assertEquals(listOf<Route>(Route.Home), state.backStack.toList()) }
    }

    @Test
    fun `each login's picture is asked once however many chips and recompositions`() = runComposeUiTest {
        val asked = mutableListOf<String>()
        val avatars = SessionAvatars(scope) { login ->
            asked += login
            if (login == "broken") error("이미지를 받지 못했습니다") else ImageBitmap(2, 2)
        }
        var tick by mutableIntStateOf(0)
        setContent {
            AgentDocsTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalAvatarSource provides avatars) {
                    Column {
                        Text("다시 그림 $tick")
                        ActorChip("sample-a")
                        ActorChip("@sample-a")
                        ActorChip("Sample-A")
                        ActorChip("broken")
                        ActorChip("sample-b", agent = "Claude")
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("S").fetchSemanticsNodes().isEmpty() }
        repeat(3) { runOnIdle { tick++ } }
        waitForIdle()

        assertEquals(setOf("sample-a", "broken"), asked.map { it.lowercase() }.toSet())
        assertEquals(2, asked.size, "one call per login, whatever its case: $asked")
        onNodeWithText("B").assertExists()
        onNodeWithText("C").assertExists()
    }

    @Test
    fun `without a picture source chips keep their initials`() = runComposeUiTest {
        setContent { AgentDocsTheme(ThemeMode.LIGHT) { ActorChip("sample-a") } }
        onNodeWithText("S").assertExists()
        onNodeWithText("@sample-a").assertExists()
    }

    @Test
    fun `scrolling the comment rail leaves the folded bar while the page still moves it`() = runComposeUiTest {
        setContent {
            ScrollAwayBar(
                scrollAway = true,
                resetKey = null,
                bar = { Text("상단 바", Modifier.fillMaxWidth().height(44.dp).testTag("bar")) },
                modifier = Modifier.fillMaxSize(),
            ) {
                Row(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight().testTag("page")) {
                        items(100) { Text("본문 $it", Modifier.fillMaxWidth().height(40.dp)) }
                    }
                    Column(Modifier.width(300.dp).fillMaxHeight().then(LocalKeepTopBar.current)) {
                        LazyColumn(Modifier.fillMaxSize().testTag("rail")) {
                            items(100) { Text("댓글 $it", Modifier.fillMaxWidth().height(40.dp)) }
                        }
                    }
                }
            }
        }
        onNodeWithTag("rail").performTouchInput { swipeUp() }
        onNodeWithTag("rail").performMouseInput { moveTo(center); scroll(20f) }
        waitForIdle()
        onNodeWithText("댓글 0").assertDoesNotExist()
        assertTrue(barBottom() > 0f, "the rail's own scroll keeps the bar")

        onNodeWithTag("page").performMouseInput { moveTo(center); scroll(20f) }
        waitForIdle()
        assertTrue(barBottom() <= 0f, "the page's scroll still hides it")
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun `a missing picture is asked again only after the retry wait and a found one never`() = runBlocking {
        val time = TestTimeSource()
        val answers = ArrayDeque(listOf<ImageBitmap?>(null, ImageBitmap(2, 2)))
        val asked = mutableListOf<String>()
        val avatars = SessionAvatars(scope, retryAfter = 30.seconds, time = time) { login ->
            asked += login
            answers.removeFirst()
        }
        assertEquals(null, avatars.avatar("sample-a"))
        time += 10.seconds
        assertEquals(null, avatars.avatar("sample-a"), "a miss is not asked again at once")
        assertEquals(1, asked.size)

        time += 20.seconds
        assertTrue(avatars.avatar("sample-a") != null, "after the wait it is asked again")
        time += 60.seconds
        assertTrue(avatars.avatar("Sample-A") != null)
        assertEquals(2, asked.size, "a found picture is kept: $asked")
    }

    @Test
    fun `a chip that stays on screen tries a missing picture once more`() = runComposeUiTest {
        var asks = 0
        val source = AvatarSource { asks++; if (asks == 1) null else ImageBitmap(2, 2) }
        mainClock.autoAdvance = false
        setContent {
            AgentDocsTheme(ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalAvatarSource provides source) { ActorChip("sample-a") }
            }
        }
        mainClock.advanceTimeByFrame()
        waitForIdle()
        assertEquals(1, asks)
        onNodeWithText("S").assertExists()

        mainClock.advanceTimeBy(AVATAR_RETRY_MILLIS + 1_000)
        waitForIdle()
        assertEquals(2, asks)
        onNodeWithText("S").assertDoesNotExist()
        mainClock.advanceTimeBy(AVATAR_RETRY_MILLIS * 3)
        waitForIdle()
        assertEquals(2, asks, "only one more try")
    }

    @Test
    @Suppress("DEPRECATION") // ClipboardManager is what the dialog copies through.
    fun `closing with unsent comments warns, copies them and closes only when chosen`() = runComposeUiTest {
        val lifecycle = AppLifecycle()
        val state = AppState(FakeSessionStore().store, scope, lifecycle)
        val copied = object : ClipboardManager {
            var text: String? = null
            override fun getText() = text?.let(::AnnotatedString)
            override fun setText(annotatedString: AnnotatedString) {
                text = annotatedString.text
            }
        }
        setContent {
            CompositionLocalProvider(LocalClipboardManager provides copied) {
                AgentDocsTheme(ThemeMode.LIGHT) { AppRoot(state) }
            }
        }
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("이 기기에만 저장", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        lifecycle.attach(scope, guard = { null }, unsent = { state.commentDrafts.count })
        runOnIdle {
            state.commentDrafts.change(CommentTarget.Reply("d1", "t1"), CommentDraft("첫 답글"))
            state.commentDrafts.change(CommentTarget.New("d2", null), CommentDraft("둘째 댓글"))
        }
        var closed = 0

        runOnIdle { lifecycle.requestClose { closed++ } }
        onNodeWithText("보내지 않은 댓글이 있습니다").assertExists()
        onNodeWithText("작성 중인 댓글 2개", substring = true).assertExists()
        onNodeWithText("댓글 복사").performClick()
        assertEquals("첫 답글\n\n둘째 댓글", copied.text)
        onNodeWithText("계속 쓰기").performClick()
        onNodeWithText("보내지 않은 댓글이 있습니다").assertDoesNotExist()
        assertEquals(0, closed)

        runOnIdle { lifecycle.requestClose { closed++ } }
        onNodeWithText("보내지 않고 닫기").performClick()
        waitForIdle()
        assertEquals(1, closed)
    }
}
