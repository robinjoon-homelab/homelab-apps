package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.ui.test.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import xyz.robinjoon.agentdocs.client.ui.common.Load
import xyz.robinjoon.agentdocs.client.ui.common.LoadHandle
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.*
import kotlinx.coroutines.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.*
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalTestApi::class)
class HistoryScreenTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = object : ClientStore by FakeSessionStore(saved = "sample-user").store {
        override suspend fun open(id: String) = snapshot(id, 3)
        override suspend fun revisions(id: String, actor: String?, from: String?, to: String?) = listOf(3L, 2L, 1L).map {
            ClientRevision(it, "example", "예시 $it", "2026-01-01T01:00:00Z", source = "web")
        }
        override suspend fun snapshot(id: String, revision: Long) =
            document(listOf(screenBlock("a", "화면 $revision")), revision)
        override suspend fun diff(id: String, from: Long, to: Long?): ClientDiff {
            val target = to ?: 3
            val change = ClientBlockDiff("a", "modified", screenBlock("a", "화면 $from"), screenBlock("a", "화면 $target"))
            return ClientDiff(from, target, "+새 문장", listOf(change))
        }
        override suspend fun restore(document: ClientDocument, revision: Long): ClientDocument = throw ClientConflict()
    }

    @AfterTest
    fun cleanup() = scope.cancel()

    @Test
    fun localCalendarBoundariesIncludeEntireFinalDay() {
        val day = LocalDate.parse("2026-03-08")
        val zone = ZoneId.systemDefault()
        val period = HistoryPeriod("agent", day.toString(), day.toString())
        assertEquals(day.atStartOfDay(zone).toInstant().toString(), period.from)
        assertEquals(day.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1).toString(), period.to)
        assertNull(HistoryPeriod().from)
        assertNull(HistoryPeriod().to)
    }

    @Test
    fun linkedReplyCannotRestoreUntilReturningToCurrentComparison() = runComposeUiTest {
        val state = AppState(store, scope)
        state.sessionCheck.start()
        state.navigate(Route.History("doc", replyRevision = 2))
        setContent { AgentDocsTheme { HistoryScreen(state, "doc") } }
        onNodeWithText("rev 1 → rev 2").assertExists()
        onNodeWithText("이 버전으로 복원").assertDoesNotExist()
        onNodeWithText("예시 1").performClick()
        onNodeWithText("rev 1 → 현재 (rev 3)").assertExists()
        onNodeWithText("이 버전으로 복원").performClick()
        onNodeWithText("복원").performClick()
        onNodeWithText("현재 내용과 다시 비교").assertExists()
        onNodeWithText("취소").performClick()
        onNodeWithText("두 개 비교").performClick()
        onNodeWithText("예시 3").performClick()
        onNodeWithText("rev 1 → rev 3").assertExists()
        onNodeWithText("이 버전으로 복원").assertDoesNotExist()
    }

    @Test
    fun blockRestoreIsHiddenForMarkdownAndReadOnlyComparison() = runComposeUiTest {
        val state = AppState(store, scope)
        val doc = store.open("doc")
        val before = store.snapshot("doc", 1).blocks
        val diff = store.diff("doc", 1, null)
        val comparison = LoadHandle<HistoryComparison?>().apply { this.state = Load.Ready(HistoryComparison(diff, before, doc.blocks)) }
        val threads = LoadHandle<List<ClientThread>>().apply { this.state = Load.Ready(emptyList()) }
        var editable by androidx.compose.runtime.mutableStateOf(true)
        setContent {
            AgentDocsTheme {
                Column {
                    HistoryDetail(state, doc, comparison, threads, HistoryRange(1), 3, editable, false, {}, {})
                }
            }
        }
        onNodeWithText("이 블록만 복원").assertExists()
        onNodeWithText("화면 3").assertExists()
        onNodeWithText("▶ 이전 내용").performClick()
        onNodeWithText("화면 1").assertExists()
        onNodeWithText("마크다운").performClick()
        onNodeWithText("+새 문장", substring = true).assertExists()
        onNodeWithText("이 블록만 복원").assertDoesNotExist()
        onNodeWithText("이 버전으로 복원").assertExists()
        onNodeWithText("블록").performClick()
        runOnIdle { editable = false }
        onNodeWithText("이 버전으로 복원").assertDoesNotExist()
        onNodeWithText("이 블록만 복원").assertDoesNotExist()
    }

    @Test
    fun returningOpensTheFlowScreenInPlace() = runComposeUiTest {
        val state = AppState(store, scope)
        state.sessionCheck.start()
        state.navigate(Route.History("d1"))
        setContent { AgentDocsTheme { HistoryScreen(state, "d1") } }
        onNodeWithText("문서로 돌아가기").performClick()
        runOnIdle { assertEquals(listOf(Route.Home, state.flowRoute("team", "d1")), state.backStack) }
    }
}
