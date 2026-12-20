package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import xyz.robinjoon.agentdocs.client.ui.document.Side
import xyz.robinjoon.agentdocs.client.ui.document.mergeBlocks
import xyz.robinjoon.agentdocs.client.ui.document.plainText
import xyz.robinjoon.agentdocs.client.ui.document.sameContent

class BlockMergeTest {
    private val base = listOf(paragraph("a", "A"), paragraph("b", "B"), paragraph("c", "C"))

    @Test
    fun `a block changed on one side follows that side`() {
        val mine = listOf(paragraph("a", "A mine"), paragraph("b", "B"), paragraph("c", "C"))
        val theirs = listOf(paragraph("a", "A"), paragraph("b", "B"), paragraph("c", "C theirs"))

        val merge = mergeBlocks(base, mine, theirs)

        assertTrue(merge.clean)
        assertEquals(listOf("A mine", "B", "C theirs"), merge.apply().texts())
    }

    @Test
    fun `a block added on one side stays after the block that precedes it`() {
        val mine = base + paragraph("m", "mine end")
        val theirs = listOf(paragraph("a", "A"), paragraph("t", "their new"), paragraph("b", "B"), paragraph("c", "C"))

        val merged = mergeBlocks(base, mine, theirs).apply()

        assertEquals(listOf("A", "their new", "B", "C", "mine end"), merged.texts())
    }

    @Test
    fun `a block deleted on the other side stays deleted when I did not touch it`() {
        val theirs = listOf(paragraph("a", "A"), paragraph("c", "C"))

        val merged = mergeBlocks(base, base, theirs).apply()

        assertEquals(listOf("A", "C"), merged.texts())
    }

    @Test
    fun `both sides changing a block differently is a conflict decided per block`() {
        val mine = listOf(paragraph("a", "A"), paragraph("b", "B mine"), paragraph("c", "C"))
        val theirs = listOf(paragraph("a", "A"), paragraph("b", "B theirs"), paragraph("c", "C"))

        val merge = mergeBlocks(base, mine, theirs)

        assertFalse(merge.clean)
        assertEquals(listOf("b"), merge.conflicts.map { it.id })
        assertEquals(listOf("A", "B mine", "C"), merge.apply(mapOf("b" to Side.MINE)).texts())
        assertEquals(listOf("A", "B theirs", "C"), merge.apply(mapOf("b" to Side.THEIRS)).texts())
    }

    @Test
    fun `editing a block the other side deleted is a conflict and keeping mine restores it in place`() {
        val mine = listOf(paragraph("a", "A"), paragraph("b", "B mine"), paragraph("c", "C"))
        val theirs = listOf(paragraph("a", "A"), paragraph("c", "C"))

        val merge = mergeBlocks(base, mine, theirs)

        assertEquals(null, merge.conflicts.single().theirs)
        assertEquals(listOf("A", "B mine", "C"), merge.apply(mapOf("b" to Side.MINE)).texts())
        assertEquals(listOf("A", "C"), merge.apply(mapOf("b" to Side.THEIRS)).texts())
    }

    @Test
    fun `the same change on both sides is not a conflict`() {
        val changed = listOf(paragraph("a", "A"), paragraph("b", "same"), paragraph("c", "C"))

        assertTrue(mergeBlocks(base, changed, changed).clean)
    }

    @Test
    fun `key order and the server hash do not count as a change`() {
        val server = EditorBlock("b", "paragraph", """{"text":"B","type":"paragraph","id":"b","hash":"abcd1234"}""")

        assertTrue(sameContent(paragraph("b", "B"), server))
        val merge = mergeBlocks(base, base, listOf(paragraph("a", "A"), server, paragraph("c", "C")))
        assertTrue(merge.clean)
    }

    @Test
    fun `reordering on one side keeps that order`() {
        val mine = listOf(paragraph("c", "C"), paragraph("a", "A"), paragraph("b", "B"))
        val theirs = listOf(paragraph("a", "A"), paragraph("b", "B theirs"), paragraph("c", "C"))

        val merge = mergeBlocks(base, mine, theirs)

        assertTrue(merge.clean)
        assertEquals(listOf("C", "A", "B theirs"), merge.apply().texts())
    }

    @Test
    fun `different reorders on both sides ask for an order`() {
        val mine = listOf(paragraph("c", "C"), paragraph("a", "A"), paragraph("b", "B"))
        val theirs = listOf(paragraph("b", "B"), paragraph("a", "A"), paragraph("c", "C"))

        val merge = mergeBlocks(base, mine, theirs)

        assertTrue(merge.orderConflict)
        assertEquals(listOf("C", "A", "B"), merge.apply(order = Side.MINE).texts())
        assertEquals(listOf("B", "A", "C"), merge.apply(order = Side.THEIRS).texts())
    }

    @Test
    fun `plain text reads tables and code`() {
        val table = EditorBlock(
            "t",
            "table",
            """{"id":"t","type":"table","columns":[],"rows":[{"id":"r1","cells":["이름","값"]},{"id":"r2","cells":["a","1"]}]}""",
        )
        val code = EditorBlock("k", "code", """{"id":"k","type":"code","language":"kotlin","code":"val x = 1"}""")

        assertEquals("이름 | 값\na | 1", plainText(table))
        assertEquals("val x = 1", plainText(code))
    }
}
