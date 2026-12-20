package xyz.robinjoon.agentdocs.client.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HistoryAndMenuTest {
    private val engine = engine()

    @Test
    fun typingMergesIntoOneStepAndStructureIsItsOwn() {
        val history = History()
        var state = EditorState.of(listOf(text("a", ""))).at("a", 0)
        val start = state
        for ((time, typed) in listOf(0L to "a", 300L to "ab", 600L to "abc")) {
            val edit = engine.changeText(state, FieldRef("a"), typed, typed.length, typed.length)
            history.record(state, edit, time)
            state = edit.state
        }
        val split = engine.splitBlock(state)
        history.record(state, split, 700)
        state = split.state
        assertEquals(1, history.undo()!!.blocks.size)
        assertEquals(start.blocks, history.undo()!!.blocks)
        assertFalse(history.canUndo)
        assertEquals("abc", history.redo()!!.blocks[0].rich.text)
    }

    @Test
    fun pausesAndOtherFieldsStartNewSteps() {
        val history = History()
        var state = EditorState.of(listOf(text("a", ""), text("b", ""))).at("a", 0)
        val first = engine.changeText(state, FieldRef("a"), "x", 1, 1)
        history.record(state, first, 0)
        state = first.state
        val second = engine.changeText(state, FieldRef("a"), "xy", 2, 2)
        history.record(state, second, 5000)
        state = second.state
        val third = engine.changeText(state, FieldRef("b"), "z", 1, 1)
        history.record(state, third, 5100)
        assertEquals("xy", history.undo()!!.blocks[0].rich.text)
        assertEquals("x", history.undo()!!.blocks[0].rich.text)
    }

    @Test
    fun numberedItemsCountLikeTheWeb() {
        val blocks = listOf(
            item("a", "1", "numbered"),
            item("b", "2", "numbered"),
            item("c", "2-1", "numbered", 1),
            item("d", "3", "numbered"),
            text("p", "끊김"),
            item("e", "1", "numbered"),
        ).map(DocBlock::decode)
        assertEquals(mapOf("a" to 1, "b" to 2, "c" to 1, "d" to 3, "e" to 1), listOrdinals(blocks))
    }

    @Test
    fun slashMenuReplacesTheTypedQuery() {
        // The web "/" menu only opens at the start of a line (startOfLine), not after a space mid-line.
        assertNull(SlashMenu.query(EditorState.of(listOf(text("b", "글 /h2"))).at("b", 5)))
        val state = EditorState.of(listOf(text("a", "/h2"))).at("a", 3)
        val query = assertNotNull(SlashMenu.query(state))
        assertEquals("h2", query.query)
        val item = SlashMenu.filter(query.query).first()
        val edit = SlashMenu.apply(engine, state, query, item)
        assertEquals(BlockTypes.HEADING, edit.state.blocks[0].type)
        assertEquals("", edit.state.blocks[0].rich.text)
        assertNull(SlashMenu.query(state.at("a", 0)))
        assertEquals("표", SlashMenu.filter("tab").single().label)
    }
}
