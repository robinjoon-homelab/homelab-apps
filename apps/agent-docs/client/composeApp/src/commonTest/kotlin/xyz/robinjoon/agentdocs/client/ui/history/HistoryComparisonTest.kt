package xyz.robinjoon.agentdocs.client.ui.history

import kotlin.test.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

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
        fun block(id: String) = EditorBlock(id, "paragraph", """{"type":"paragraph","id":"$id","text":"과거"}""")
        val before = listOf("a", "b", "c", "d").map(::block)
        val after = listOf("d", "a", "e").map(::block)
        val diff = ClientDiff(1, 2, "", listOf("modified", "removed", "removed", "moved", "added").mapIndexed { i, kind ->
            val id = "abcde"[i].toString()
            ClientBlockDiff(id, kind, before.getOrNull(i), after.find { it.id == id }, emptyList())
        })
        val comparison = HistoryComparison(diff, before, after)
        assertEquals(listOf("d", "a", "b", "c", "e"), comparison.rows.map { it.block.id })
        assertEquals(listOf("a", "b", "c"), comparison.rows.filter { it.restorable }.map { it.block.id })
        fun thread(id: String, quote: String) = ClientThread(id, emptyList(), "open", anchor = ClientAnchor("text", id, quote))
        assertEquals(2, comparison.detached(listOf(
            thread("a", "과거"), thread("a", "현재"), thread("e", "추가"),
            thread("e", "추가").copy(detached = true), thread("e", "추가").copy(status = "resolved"),
        )))
    }

    @Test
    fun unicodeChangesPreserveEdgesAndBoundLargeReplacements() {
        assertEquals(listOf("한" to null, "😀" to false, "😁" to true, "글" to null), inlineChanges("한😀글", "한😁글"))
        val left = "가".repeat(600)
        val right = "나".repeat(600)
        assertEquals(listOf("시작" to null, left to false, right to true, "끝" to null),
            inlineChanges("시작${left}끝", "시작${right}끝"))
    }
}
