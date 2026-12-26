package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode

/** The sidebar's settings links and the shell's guard against owner pages, for a member and the owner. */
@OptIn(ExperimentalTestApi::class)
class SidebarAccessUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cancel() = scope.cancel()

    private val sidebar = hasAnyAncestor(hasContentDescription("사이드바"))
    private val notFound = hasContentDescription("찾을 수 없음")

    private fun ComposeUiTest.open(fake: FakeSessionStore, space: String?): AppState {
        val state = AppState(fake.store, scope)
        setContent { AgentDocsTheme(ThemeMode.LIGHT) { AppRoot(state) } }
        waitUntil(timeoutMillis = 10_000) { state.spaces.isNotEmpty() }
        if (space != null) runOnIdle { state.navigate(Route.Space(space)) }
        waitForIdle()
        return state
    }

    private fun ComposeUiTest.links(): Set<String> =
        listOf("스페이스 설정", "에이전트 연결", "앱 설정", "템플릿", "라이프사이클", "데이터", "Webhook")
            .filter { onAllNodes(hasText(it) and sidebar).fetchSemanticsNodes().isNotEmpty() }
            .toSet()

    private fun ComposeUiTest.shows(state: AppState, route: Route): Boolean {
        runOnIdle { state.navigate(route) }
        waitForIdle()
        return onAllNodes(notFound).fetchSemanticsNodes().isEmpty()
    }

    @Test
    fun `a member sees agent connections and gets not found for owner pages`() = runComposeUiTest {
        val state = open(FakeSessionStore(saved = "member"), "team")
        assertEquals(setOf("에이전트 연결", "앱 설정"), links())
        // The empty space offers agent connections to a member too, and no space settings.
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("에이전트 연결") and !sidebar).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText("설정") and !sidebar).assertCountEquals(0)
        assertEquals(false, shows(state, Route.Feature(FeatureKeys.SPACE_SETTINGS, "team")))
        assertEquals(false, shows(state, Route.Trash("other")), "the trash of a space the member cannot edit")
        assertEquals(true, shows(state, Route.Trash("team")))
        // The shell passes these on; what the page then shows is the admin screen's own business.
        assertEquals(true, shows(state, Route.Feature(FeatureKeys.AGENTS)))
        assertEquals(true, shows(state, Route.Feature(FeatureKeys.AUTHORIZE, id = "r1")))
    }

    @Test
    fun `the owner sees every settings link for the open space`() = runComposeUiTest {
        open(FakeSessionStore(saved = "owner").apply { ownerAccount = true }, "team")
        assertEquals(setOf("스페이스 설정", "에이전트 연결", "앱 설정"), links())
    }

    @Test
    fun `not found offers the way home`() = runComposeUiTest {
        val state = open(FakeSessionStore(saved = "member"), null)
        runOnIdle { state.navigate(Route.Feature(FeatureKeys.SPACE_SETTINGS, "team")) }
        waitForIdle()
        onNode(notFound).assertExists()
        onNode(hasText("홈으로") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).assertExists()
    }

    @Test
    fun `a path without a document is a folder that folds but does not open`() = runComposeUiTest {
        val fake = FakeSessionStore(saved = "member").apply { documents = listOf(summary("plans/login", "로그인 흐름", "d1")) }
        val state = open(fake, "team")
        val folder = hasText("plans") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and sidebar
        val document = hasText("로그인 흐름") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and sidebar
        waitUntil(timeoutMillis = 5_000) { onAllNodes(folder).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(document).assertCountEquals(0)
        onAllNodes(hasContentDescription("plans 아래에 새 문서")).assertCountEquals(0)

        onNode(folder).performClick()
        runOnIdle { assertEquals(Route.Space("team"), state.route, "a folder has nothing to open") }
        onNode(document).performClick()
        runOnIdle { assertEquals(Route.Feature(FeatureKeys.FLOW, "team", "d1"), state.route) }
    }
}
