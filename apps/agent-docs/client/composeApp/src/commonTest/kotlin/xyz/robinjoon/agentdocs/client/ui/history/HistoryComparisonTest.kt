package xyz.robinjoon.agentdocs.client.ui.history

import kotlin.test.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.flow.field
import xyz.robinjoon.agentdocs.client.editor.flow.flowId
import xyz.robinjoon.agentdocs.client.ui.screenBlock

class HistoryComparisonTest {
    @Test
    fun choosesRequestedOrNewestOlderRevision() {
        val items = listOf(8L, 2L, 7L).map { ClientRevision(it, "example", "", "") }
        assertEquals(2L, defaultRevision(items, 8, 2))
        assertEquals(7L, defaultRevision(items, 8, 99))
        assertEquals(8L, defaultRevision(items.take(1), 8, null))
        assertNull(defaultRevision(emptyList(), 8, null))
    }

    @Test
    fun linkedReplyAndPairHaveExplicitTargets() {
        assertEquals(HistoryRange(1, 1), comparisonRange(null, 1, null))
        assertEquals(HistoryRange(5, 6), comparisonRange(null, 6, null))
        assertEquals(HistoryRange(3), comparisonRange(null, null, 3))
        val pair = togglePair(listOf(7L, 6L), 2L)
        assertEquals(HistoryRange(2, 6), comparisonRange(pair, 9, 2))
        assertNull(comparisonRange(togglePair(pair, 6), 9, 2))
    }

    @Test
    fun onlyOlderModifiedAndMissingBlocksCanBeRestored() {
        val before = listOf("a", "b", "c", "d").map { screenBlock(it, "과거") }
        val after = listOf("d", "a", "e").map { screenBlock(it, "과거") }
        val diff = ClientDiff(1, 2, "", listOf("modified", "removed", "removed", "moved", "added").mapIndexed { i, kind ->
            val id = "abcde"[i].toString()
            ClientBlockDiff(id, kind, before.getOrNull(i), after.find { it.flowId == id })
        })
        val comparison = HistoryComparison(diff, before, after)
        assertEquals(listOf("d", "a", "b", "c", "e"), comparison.rows.map { it.block.flowId })
        assertEquals(listOf("a", "b", "c"), comparison.rows.filter { it.restorable }.map { it.block.flowId })
        fun thread(id: String?) = ClientThread("t", emptyList(), "open", anchor = ClientAnchor(if (id == null) "document" else "block", id))
        assertEquals(1, comparison.detached(listOf(
            thread("a"), thread("b"), thread("e"), thread(null),
            thread("e").copy(detached = true), thread("e").copy(status = "resolved"),
        )), "복원하면 사라지는 블록에 달린 열린 스레드만 분리된다")
    }

    @Test
    fun onlyBlocksThatChangedShowMoreThanTheirTitle() {
        val before = listOf("a", "b", "c", "d").map { screenBlock(it, "과거 $it").field("entry", "홈") }
        val after = listOf(before[1], before[0], before[2].field("name", "현재 c"), screenBlock("e", "새 화면").field("entry", "메뉴"))
        val diff = ClientDiff(1, 2, "", listOf(
            ClientBlockDiff("a", "moved", before[0], before[0]), ClientBlockDiff("c", "modified", before[2], after[2]),
            ClientBlockDiff("d", "removed", before[3], null), ClientBlockDiff("e", "added", null, after[3]),
        ))
        val rows = HistoryComparison(diff, before, after).rows.associateBy { it.block.flowId }
        assertEquals(listOf("과거 b", "과거 a", "현재 c", "과거 d", "새 화면"), rows.values.map { it.text.title.name })
        assertEquals(emptyList(), rows.getValue("a").text.fields)
        assertEquals(emptyList(), rows.getValue("b").text.fields)
        assertEquals(listOf(BlockField("", "이름", "과거 c", "현재 c")), rows.getValue("c").text.fields)
        assertEquals(listOf(BlockField("", "진입 경로", null, "홈")), rows.getValue("d").text.fields)
        assertEquals(listOf(BlockField("", "진입 경로", null, "메뉴")), rows.getValue("e").text.fields)
    }
}
