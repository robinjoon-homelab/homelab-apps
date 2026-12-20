package xyz.robinjoon.agentdocs.client.ui.space

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.*
import kotlin.io.path.createTempDirectory
import kotlin.test.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.home.HomeScreen
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme

@OptIn(ExperimentalTestApi::class)
class SpaceOverviewUiTest {
    private val root = createTempDirectory("home-space").toFile()
    private val local = NoSavedLogin(ClientStore(root.absolutePath))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val sample = ClientSpace("demo", "예제 공간", "edit", documentCount = 1)
    private val doc = ClientSummary("example", "demo", "title", "제목", "flow")

    @AfterTest
    fun finish() {
        scope.cancel()
        local.close()
        root.deleteRecursively()
    }

    private fun state(owner: Boolean, spaces: List<ClientSpace>): AppState {
        val store = object : ClientStore by local {
            override val owner = owner
            override suspend fun home() = spaces
            override suspend fun favorites() = emptyList<ClientSummary>()
            override suspend fun recent() = listOf(doc)
            override suspend fun documents(space: String, trashed: Boolean) = listOf(doc)
            override suspend fun threads(id: String) = emptyList<ClientThread>()
        }
        return AppState(store, scope).also {
            it.sessionCheck.start()
            runBlocking { it.refreshSpaces() }
        }
    }

    @Test
    fun archivedAndRecentSectionsOpenFlowAndHideCreationForMember() = runComposeUiTest {
        val state = state(false, listOf(sample.copy(archivedAt = "2026")))
        state.newSpaceRequested = true
        setContent { AgentDocsTheme { HomeScreen(state) } }
        onNodeWithText("보관한 스페이스").assertExists()
        onNodeWithText("새 스페이스").assertDoesNotExist()
        onNodeWithText("제목").performClick()
        assertEquals(Route.Feature("flow", "demo", "example"), state.route)
    }

    @Test
    fun ownerRequestOpensAndCancelsCreation() = runComposeUiTest {
        val state = state(true, emptyList())
        state.newSpaceRequested = true
        setContent { AgentDocsTheme { HomeScreen(state) } }
        onNodeWithText("취소").performClick()
        waitForIdle()
        assertFalse(state.newSpaceRequested)
        onNodeWithText("아직 스페이스가 없습니다").assertExists()
    }

    @Test
    fun activityControlsCombineConditionsAndReset() = runComposeUiTest {
        val filters = mutableStateOf(ActivityFilters())
        setContent { AgentDocsTheme { ActivityControls(filters.value) { filters.value = it } } }
        onNodeWithText("초기화").assertIsNotEnabled()
        onNodeWithText("모든 종류").performClick()
        onNodeWithText("문서 수정").performClick()
        onNodeWithText("모든 주체").performClick()
        onNodeWithText("에이전트").performClick()
        onNodeWithText("전체 기간").performClick()
        onNodeWithText("최근 7일").performClick()
        assertEquals(ActivityFilters("document.revised", "agent", 168), filters.value)
        onNodeWithText("초기화").performClick()
        assertEquals(ActivityFilters(), filters.value)
    }

    @Test
    fun readOnlySpaceDoesNotOfferDocumentCreation() = runComposeUiTest {
        val state = state(false, listOf(sample.copy(permission = "read")))
        setContent { AgentDocsTheme { SpaceScreen(state, "demo") } }
        onNodeWithText("새 문서").assertDoesNotExist()
        onNodeWithText("제목").performClick()
        assertEquals(Route.Feature("flow", "demo", "example"), state.route)
    }
}
