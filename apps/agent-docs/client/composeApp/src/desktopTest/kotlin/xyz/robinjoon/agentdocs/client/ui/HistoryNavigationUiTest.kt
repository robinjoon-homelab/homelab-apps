package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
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
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/** The desktop's browser-style back and forward: the arrow buttons, the keys, the mouse side buttons and scroll. */
@OptIn(ExperimentalTestApi::class)
class HistoryNavigationUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cancel() = scope.cancel()

    private val back = hasContentDescription("뒤로") and hasClickAction()
    private val forward = hasContentDescription("앞으로") and hasClickAction()

    /** The test window is 1024 by 768, the web's wide layout; a smaller [width] or [height] sits inside it. */
    private fun ComposeUiTest.open(width: Int = 1024, height: Int = 768, setup: AppState.() -> Unit = {}): AppState {
        val state = AppState(FakeSessionStore().store, scope).apply(setup)
        assertTrue(state.browserHistory, "the desktop keeps browser history")
        setContent {
            AgentDocsTheme(ThemeMode.LIGHT) {
                Box(Modifier.requiredSize(width.dp, height.dp)) { AppRoot(state) }
            }
        }
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("이 기기에만 저장", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        return state
    }

    /** Presses a key with Cmd held on the main window's root, where nothing in particular has focus. */
    private fun ComposeUiTest.cmd(key: Key) {
        onAllNodes(isRoot())[0].performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(key) } }
        waitForIdle()
    }

    private fun ComposeUiTest.arrowsWork(state: AppState) {
        onNode(back).assertIsNotEnabled()
        onNode(forward).assertIsNotEnabled()

        runOnIdle { state.navigate(Route.Inbox) }
        onNode(back).assertIsEnabled().performClick()
        runOnIdle { assertEquals(Route.Home, state.route) }

        onNode(forward).assertIsEnabled().performClick()
        runOnIdle { assertEquals(Route.Inbox, state.route) }
        onNode(forward).assertIsNotEnabled()
    }

    @Test
    fun `the sidebar has back and forward with names, tooltips and their ends disabled`() = runComposeUiTest {
        val state = open()
        onAllNodes(back).assertCountEquals(1)
        onNode(back and hasAnyAncestor(hasContentDescription("사이드바"))).assertExists()

        // Hovering shows the shortcut, even on a disabled end.
        // Enter from just outside, so the hover starts on the button wherever the pointer was.
        onNode(back).performMouseInput {
            moveTo(Offset(-4f, -4f))
            moveTo(center)
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("뒤로 (⌘[)").fetchSemanticsNodes().isNotEmpty() }

        arrowsWork(state)
    }

    @Test
    fun `the folded sidebar's bar carries the same buttons`() = runComposeUiTest {
        val state = open { sidebarCollapsed = true }
        onAllNodes(back).assertCountEquals(1)
        onAllNodes(hasContentDescription("사이드바")).assertCountEquals(0)
        arrowsWork(state)
    }

    @Test
    fun `a narrow window's bar carries them too`() = runComposeUiTest {
        val state = open(width = 500, height = 700)
        onAllNodes(back).assertCountEquals(1)
        arrowsWork(state)
    }

    @Test
    fun `Cmd+bracket and Cmd+arrow keys move through the history`() = runComposeUiTest {
        val state = open()
        runOnIdle {
            state.navigate(Route.Inbox)
            state.navigate(Route.Settings)
        }
        cmd(Key.LeftBracket)
        runOnIdle { assertEquals(Route.Inbox, state.route) }
        cmd(Key.DirectionLeft)
        runOnIdle { assertEquals(Route.Home, state.route) }
        cmd(Key.RightBracket)
        runOnIdle { assertEquals(Route.Inbox, state.route) }
        cmd(Key.DirectionRight)
        runOnIdle { assertEquals(Route.Settings, state.route) }

        // At the end the keys are left alone.
        cmd(Key.RightBracket)
        runOnIdle { assertEquals(Route.Settings, state.route) }
    }

    @Test
    fun `in a text field Cmd+Left and Cmd+Right move the cursor while Cmd+bracket still moves`() = runComposeUiTest {
        val state = open()
        runOnIdle {
            state.navigate(Route.Search("", null))
            state.navigate(Route.Settings)
            state.back()
        }
        val field = onNode(hasSetTextAction() and hasContentDescription("검색어"))
        field.performClick()
        field.performTextInput("기기")
        runOnIdle { assertTrue(state.canGoForward, "typing replaces the search in place and keeps what is ahead") }

        field.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionLeft) } }
        field.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.DirectionRight) } }
        runOnIdle { assertTrue(state.route is Route.Search, "the field keeps Cmd+Left and Cmd+Right for the cursor") }

        field.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.LeftBracket) } }
        runOnIdle { assertEquals(Route.Home, state.route) }
    }

    @Test
    fun `the search query comes back with its visit`() = runComposeUiTest {
        val state = open()
        runOnIdle { state.navigate(Route.Search("", null)) }
        val field = onNode(hasSetTextAction() and hasContentDescription("검색어"))
        field.performClick()
        field.performTextInput("기기")
        waitUntil(timeoutMillis = 5_000) { state.route == Route.Search("기기", null) }

        runOnIdle { state.navigate(Route.Inbox) }
        cmd(Key.LeftBracket)
        onNode(hasSetTextAction() and hasContentDescription("검색어") and hasText("기기")).assertExists()
    }

    @Test
    fun `the mouse side buttons go back and forward`() = runComposeUiTest {
        val state = open()
        runOnIdle { state.navigate(Route.Inbox) }
        onAllNodes(isRoot())[0].performMouseInput { moveTo(center); press(MouseButton(3)); release(MouseButton(3)) }
        runOnIdle { assertEquals(Route.Home, state.route) }
        onAllNodes(isRoot())[0].performMouseInput { moveTo(center); press(MouseButton(4)); release(MouseButton(4)) }
        runOnIdle { assertEquals(Route.Inbox, state.route) }
    }

    @Test
    fun `an open menu keeps the keys and side buttons from the screen behind it`() = runComposeUiTest {
        val state = open()
        runOnIdle {
            state.navigate(Route.Inbox)
            state.back()
        }
        onNode(hasContentDescription("스페이스 선택", substring = true)).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(isRoot()).fetchSemanticsNodes().size > 1 }

        val menu = onAllNodes(isRoot())[1]
        menu.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.RightBracket) } }
        menu.performMouseInput { moveTo(center); press(MouseButton(4)); release(MouseButton(4)) }
        runOnIdle { assertEquals(Route.Home, state.route) }

        state.paletteOpen = true
        assertTrue(!state.historyForward(), "the palette holds history moves back")
    }

    @Test
    fun `back returns to where the page was scrolled and a new visit starts at the top`() = runComposeUiTest {
        val state = open(height = 300)
        runOnIdle { state.navigate(Route.Settings) }
        waitForIdle()
        val page = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
            !hasAnyAncestor(hasContentDescription("사이드바"))
        fun scrolled() = onNode(page).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

        onNode(page).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 150f) }
        waitForIdle()
        val left = scrolled()
        assertTrue(left > 0f, "the settings page scrolls in a short window")

        runOnIdle { state.navigate(Route.Inbox) }
        cmd(Key.LeftBracket)
        runOnIdle { assertEquals(Route.Settings, state.route) }
        waitForIdle()
        assertEquals(left, scrolled(), "back finds the page where it was left")

        runOnIdle { state.navigate(Route.Inbox) }
        runOnIdle { state.navigate(Route.Settings) }
        waitForIdle()
        assertEquals(0f, scrolled(), "a new visit opens at the top")
    }
}
