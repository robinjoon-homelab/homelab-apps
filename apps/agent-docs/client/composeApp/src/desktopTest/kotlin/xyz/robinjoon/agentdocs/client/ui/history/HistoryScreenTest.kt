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
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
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
        onAllNodesWithText("화면 3").assertCountEquals(2)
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
    fun flowDesignBlocksShowWhatTheyAreAndWhatChanged() = runComposeUiTest {
        fun flow(text: String) = newFlow("phone", "M").let { blocks ->
            val screen = blocks.models("screen").single().design.flowId
            val fixed = blocks.map { block ->
                Json.parseToJsonElement(block.toString().replace(screen, "screen").replace(blocks.first().flowId, "settings")).jsonObject
            }
            fixed.modifyModel("screen") { it.field("name", "로그인").field("root", it.obj("root").field("children", buildJsonArray {
                addJsonObject { put("kind", "text"); put("id", "title"); put("name", "제목"); put("text", text) }
            })) }
        }
        val before = flow("옛 인사")
        val after = flow("가".repeat(300))
        val diff = ClientDiff(1, 3, "", listOf(ClientBlockDiff("screen", "modified", before[1], after[1])))
        setContent { AgentDocsTheme { HistoryBlocks(HistoryComparison(diff, before, after), changed = false, initial = false, current = true, restore = {}) } }
        onNodeWithText("설정").assertExists()
        onNodeWithText("화면").assertExists()
        onNodeWithText("M-01").assertExists()
        onNodeWithText("로그인").assertExists()
        onNodeWithText("제목").assertExists()
        onNodeWithText("문구").assertExists()
        onNodeWithText("지금").assertExists()
        onNodeWithText("옛 인사").assertExists()
        onNodeWithText("가".repeat(200) + "…").assertExists()
        onNodeWithText("▶ 펼치기").performClick()
        onNodeWithText("가".repeat(300)).assertExists()
        onNodeWithText("▲ 접기").performClick()
        onNodeWithText("가".repeat(300)).assertDoesNotExist()
        onAllNodesWithText("이 블록만 복원").assertCountEquals(1)
    }

    @Test
    fun aBlockWithManyChangesIsDrawnInPieces() = runComposeUiTest {
        fun screen(text: String) = flowBlock(buildJsonObject {
            put("id", "screen"); put("kind", "screen"); put("name", "로그인")
            putJsonObject("root") {
                put("kind", "box"); put("id", "canvas")
                putJsonArray("children") {
                    repeat(5_000) { n -> addJsonObject { put("kind", "text"); put("id", "t$n"); put("name", "글 $n"); put("text", text) } }
                }
            }
        })
        val before = listOf(screen("가"))
        val after = listOf(screen("나"))
        val diff = ClientDiff(1, 3, "", listOf(ClientBlockDiff("screen", "modified", before[0], after[0])))
        setContent { AgentDocsTheme { HistoryBlocks(HistoryComparison(diff, before, after), changed = true, initial = false, current = true, restore = null) } }
        onAllNodesWithText("이전").assertCountEquals(30)
        onNodeWithText("▼ 항목 4970개 더 보기").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        onAllNodesWithText("이전").assertCountEquals(130)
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
