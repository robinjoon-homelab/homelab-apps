package xyz.robinjoon.agentdocs.client.ui.history

import androidx.compose.ui.test.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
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
        setContent { AgentDocsTheme { LazyColumn { historyBlocks(HistoryComparison(diff, before, after).rows, OpenedBlocks(), current = true, restore = {}) } } }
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
        val opened = OpenedBlocks()
        setContent { AgentDocsTheme { LazyColumn { historyBlocks(HistoryComparison(diff, before, after).rows, opened, current = true, restore = null) } } }
        onAllNodesWithText("이전").assertCountEquals(30)
        onNodeWithText("▼ 항목 4970개 더 보기").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        onAllNodesWithText("이전").assertCountEquals(130)
    }

    /** A document of [count] screens where every other one got a long new description. */
    private fun comparison(count: Int): Pair<HistoryComparison, ClientDocument> {
        fun blocks(text: String) = (0 until count).map { n ->
            screenBlock("b$n", "화면 $n").field("desc", if (n % 2 == 0) "$text $n " + "가".repeat(300) else "그대로")
        }
        val before = blocks("옛 설명")
        val after = blocks("새 설명")
        val changes = after.indices.filter { it % 2 == 0 }.map { ClientBlockDiff("b$it", "modified", before[it], after[it]) }
        return HistoryComparison(ClientDiff(1, 3, "", changes), before, after) to document(after, 3)
    }

    @Test
    fun onlyBlocksInSightAreDrawnAndWhatWasOpenedStaysOpen() = runComposeUiTest {
        val (comparison, doc) = comparison(1_000)
        val state = AppState(store, scope)
        val loaded = LoadHandle<HistoryComparison?>().apply { this.state = Load.Ready(comparison) }
        val threads = LoadHandle<List<ClientThread>>().apply { this.state = Load.Ready(emptyList()) }
        var input by androidx.compose.runtime.mutableStateOf("")
        var disposed = false
        setContent {
            AgentDocsTheme {
                HistoryDetail(state, doc, loaded, threads, HistoryRange(1), 3, true, false, {}, {}) {
                    androidx.compose.foundation.text.BasicTextField(input, { input = it })
                    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { disposed = true } }
                }
            }
        }
        val list = onNode(hasScrollToIndexAction())
        assertTrue(onAllNodesWithText("구형 화면").fetchSemanticsNodes().size in 1..30, "a block out of sight is not drawn")
        onNodeWithText("새 설명 0 ", substring = true).assertExists()
        onAllNodesWithText("▶ 펼치기")[1].performClick()
        val whole = "새 설명 0 " + "가".repeat(300)
        onNodeWithText(whole).assertExists()

        list.performScrollToIndex(1_000)
        onNodeWithText("화면 999").assertExists()
        onNodeWithText(whole).assertDoesNotExist()
        assertFalse(disposed, "what stands above the blocks keeps its input and requests")
        list.performScrollToIndex(1)
        onNodeWithText(whole).assertExists()
        onNodeWithText("▲ 접기").performClick()
        onNodeWithText(whole).assertDoesNotExist()

        list.performScrollToIndex(0)
        onNodeWithText("변경만").performClick()
        onNodeWithText("화면 0").assertExists()
        onNodeWithText("화면 1").assertDoesNotExist()
        list.performScrollToIndex(500)
        onNodeWithText("화면 998").assertExists()
        onNodeWithText("화면 999").assertDoesNotExist()
    }

    @Test
    fun restoringABlockFarDownNamesThatBlock() = runComposeUiTest {
        val (comparison) = comparison(1_000)
        val restored = mutableListOf<String>()
        setContent { AgentDocsTheme { LazyColumn { historyBlocks(comparison.rows, OpenedBlocks(), current = true, restore = { restored += it }) } } }
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("화면 998"))
        onAllNodesWithText("이 블록만 복원").onLast().performClick()
        runOnIdle { assertEquals(listOf("b998"), restored) }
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
