package xyz.robinjoon.agentdocs.client.editor

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun text(id: String, markdown: String, type: String = BlockTypes.PARAGRAPH, extra: String = ""): EditorBlock =
    EditorBlock(id, type, """{"id":"$id","type":"$type"$extra,"text":"$markdown"}""")

internal fun item(id: String, markdown: String, style: String = "bullet", depth: Int = 0): EditorBlock =
    text(id, markdown, BlockTypes.LIST_ITEM, ""","style":"$style","depth":$depth,"checked":false""")

internal fun engine() = EditorEngine(IdSource(Random(7)))

internal fun EditorBlock.field(key: String): String? =
    (kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject)[key]
        ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }

internal fun EditorState.at(blockId: String, start: Int, end: Int = start) = copy(selection = Selection.Caret(FieldRef(blockId), start, end))

class EditorEngineTest {
    private val engine = engine()

    @Test
    fun typedCharactersTakeTheMarksBeforeThem() {
        val state = EditorState.of(listOf(text("p1", "**굵**"))).at("p1", 1)
        val edit = engine.changeText(state, FieldRef("p1"), "굵게", 2, 2)
        assertEquals(EditKind.Typing, edit.kind)
        assertEquals("**굵게**", edit.state.blocks[0].editorBlock.field("text"))
    }

    @Test
    fun hangulCompositionStepsOnlyReplaceText() {
        var state = EditorState.of(listOf(text("p1", "가"))).at("p1", 1)
        for (step in listOf("가ㅎ", "가하", "가한")) {
            val edit = engine.changeText(state, FieldRef("p1"), step, step.length, step.length, composing = true)
            assertEquals(EditKind.Typing, edit.kind)
            state = edit.state
        }
        assertEquals("가한", state.blocks.single().rich.text)
        assertEquals("p1", state.blocks.single().id)
    }

    @Test
    fun enterInTheMiddleKeepsTheIdOnTheHead() {
        val state = EditorState.of(listOf(text("p1", "앞뒤", BlockTypes.HEADING, ""","level":2"""))).at("p1", 1)
        val edit = engine.changeText(state, FieldRef("p1"), "앞\n뒤", 2, 2)
        val (head, tail) = edit.state.blocks
        assertEquals("p1", head.id)
        assertEquals("앞", head.rich.text)
        assertEquals(BlockTypes.HEADING, tail.type)
        assertEquals(2, tail.level)
        assertEquals("뒤", tail.rich.text)
        assertEquals(Selection.Caret(FieldRef(tail.id), 0), edit.state.selection)
    }

    @Test
    fun enterAtTheEndOfAHeadingStartsAParagraph() {
        val state = EditorState.of(listOf(text("h1", "제목", BlockTypes.HEADING, ""","level":1"""))).at("h1", 2)
        val blocks = engine.splitBlock(state).state.blocks
        assertEquals(listOf(BlockTypes.HEADING, BlockTypes.PARAGRAPH), blocks.map { it.type })
    }

    @Test
    fun enterAtTheStartInsertsAnEmptyBlockAboveAndKeepsTheId() {
        val state = EditorState.of(listOf(item("l1", "항목", "numbered", 2))).at("l1", 0)
        val edit = engine.splitBlock(state)
        val (above, current) = edit.state.blocks
        assertEquals("l1", current.id)
        assertEquals("항목", current.rich.text)
        assertEquals("numbered", above.style)
        assertEquals(2, above.depth)
        assertEquals("", above.rich.text)
        assertEquals(Selection.Caret(FieldRef("l1"), 0), edit.state.selection)
    }

    @Test
    fun listsContinueAndAnEmptyItemLeavesTheList() {
        val state = EditorState.of(listOf(item("l1", "하나", "task"))).at("l1", 2)
        val continued = engine.splitBlock(state).state
        assertEquals(listOf("task", "task"), continued.blocks.map { it.style })
        val left = engine.splitBlock(continued).state
        assertEquals(BlockTypes.PARAGRAPH, left.blocks[1].type)
        assertEquals(continued.blocks[1].id, left.blocks[1].id)
    }

    @Test
    fun backspaceAtStartOutdentsThenLeavesTheList() {
        val state = EditorState.of(listOf(item("l1", "a", depth = 1))).at("l1", 0)
        val outdented = assertNotNull(engine.backspaceAtStart(state)).state
        assertEquals(0, outdented.blocks[0].depth)
        val paragraph = assertNotNull(engine.backspaceAtStart(outdented)).state
        assertEquals(BlockTypes.PARAGRAPH, paragraph.blocks[0].type)
        assertEquals("l1", paragraph.blocks[0].id)
    }

    @Test
    fun backspaceAtStartJoinsAParagraphIntoThePreviousBlock() {
        val state = EditorState.of(listOf(text("p1", "**앞**"), text("p2", "뒤"))).at("p2", 0)
        val edit = assertNotNull(engine.backspaceAtStart(state))
        val merged = edit.state.blocks.single()
        assertEquals("p1", merged.id)
        assertEquals("앞뒤", merged.rich.text)
        assertEquals(Marks.BOLD, merged.rich.bitsAt(0))
        assertEquals(0, merged.rich.bitsAt(1))
        assertEquals(Selection.Caret(FieldRef("p1"), 1), edit.state.selection)
    }

    @Test
    fun backspaceAfterADividerSelectsItFirst() {
        val divider = EditorBlock("d1", "divider", """{"id":"d1","type":"divider"}""")
        val state = EditorState.of(listOf(divider, text("p1", "글"))).at("p1", 0)
        val selected = assertNotNull(engine.backspaceAtStart(state)).state
        assertEquals(Selection.Blocks("d1", "d1"), selected.selection)
        assertEquals(1, engine.deleteBlocks(selected).state.blocks.size)
    }

    @Test
    fun markdownShortcutsChangeTheKindAndKeepTheId() {
        val state = EditorState.of(listOf(text("p1", "제목"))).at("p1", 0)
        val typed = engine.changeText(state, FieldRef("p1"), "##제목", 2, 2).state
        val edit = engine.changeText(typed, FieldRef("p1"), "## 제목", 3, 3)
        val block = edit.state.blocks.single()
        assertEquals(BlockTypes.HEADING, block.type)
        assertEquals(2, block.level)
        assertEquals("p1", block.id)
        assertEquals("제목", block.rich.text)
        val task = engine.changeText(EditorState.of(listOf(text("p2", "[x]"))).at("p2", 3), FieldRef("p2"), "[x] ", 4, 4).state.blocks.single()
        assertEquals("task", task.style)
        assertTrue(task.checked)
    }

    @Test
    fun shortcutsDoNotFireWhileComposing() {
        val state = EditorState.of(listOf(text("p1", "#"))).at("p1", 1)
        val edit = engine.changeText(state, FieldRef("p1"), "# ", 2, 2, composing = true)
        assertEquals(BlockTypes.PARAGRAPH, edit.state.blocks.single().type)
    }

    @Test
    fun tripleEnterAtTheEndLeavesACodeBlock() {
        val code = EditorBlock("c1", "code", """{"id":"c1","type":"code","language":"kotlin","code":"val a\n\n"}""")
        val state = EditorState.of(listOf(code)).at("c1", 7)
        val edit = engine.changeText(state, FieldRef("c1"), "val a\n\n\n", 8, 8)
        assertEquals("val a", edit.state.blocks[0].code)
        assertEquals(BlockTypes.PARAGRAPH, edit.state.blocks[1].type)
        val inside = engine.changeText(state.at("c1", 3), FieldRef("c1"), "val\n a\n\n", 4, 4)
        assertEquals(1, inside.state.blocks.size)
    }

    @Test
    fun marksToggleOnSelectionAndAsStoredMarksAtACaret() {
        val state = EditorState.of(listOf(text("p1", "abc"))).at("p1", 0, 2)
        val bold = engine.toggleMark(state, Marks.BOLD).state
        assertEquals("**ab**c", InlineMarkdown.serialize(bold.blocks[0].rich))
        val unbold = engine.toggleMark(bold, Marks.BOLD).state
        assertEquals("abc", InlineMarkdown.serialize(unbold.blocks[0].rich))
        val stored = engine.toggleMark(unbold.at("p1", 3), Marks.ITALIC).state
        val typed = engine.changeText(stored, FieldRef("p1"), "abcd", 4, 4).state
        assertEquals("abc*d*", InlineMarkdown.serialize(typed.blocks[0].rich))
    }

    @Test
    fun linksApplyToTheSelectionAndCanBeRemoved() {
        val state = EditorState.of(listOf(text("p1", "abc"))).at("p1", 1, 3)
        val linked = engine.setLink(state, "https://x.y").state
        assertEquals("a[bc](https://x.y)", InlineMarkdown.serialize(linked.blocks[0].rich))
        val removed = engine.setLink(linked.at("p1", 2), null).state
        assertEquals("abc", InlineMarkdown.serialize(removed.blocks[0].rich))
    }

    @Test
    fun indentClampsListDepth() {
        val state = EditorState.of(listOf(item("l1", "a", depth = 5))).at("l1", 0)
        assertEquals(EditKind.Selection, engine.indent(state, 1).kind)
        assertEquals(4, engine.indent(state, -1).state.blocks[0].depth)
    }

    @Test
    fun tableEditsKeepIdsAndProtectTheHeader() {
        val table = engine.newTable(EditorState(emptyList()))
        val body = assertNotNull(table.table)
        val state = EditorState(listOf(table), Selection.Caret(FieldRef(table.id, body.rows[0].id, body.columns[1].id), 0))
        val above = engine.tableOp(state, TableOp.InsertRowAbove).state.blocks[0].table!!
        assertEquals(body.rows[0].id, above.rows[0].id)
        assertEquals(4, above.rows.size)
        val withColumn = engine.tableOp(state, TableOp.InsertColumnRight).state.blocks[0].table!!
        assertEquals(listOf(body.columns[0].id, body.columns[1].id), withColumn.columns.take(2).map { it.id })
        assertEquals(4, withColumn.columns.size)
        val aligned = engine.setColumnAlign(state, "center").state.blocks[0].table!!
        assertEquals("center", aligned.columns[1].align)
        val lastCell = state.copy(selection = Selection.Caret(FieldRef(table.id, body.rows.last().id, body.columns.last().id), 0))
        val grown = engine.moveCell(lastCell, 1).state
        assertEquals(4, grown.blocks[0].table!!.rows.size)
    }

    @Test
    fun enterInACellIsALineBreak() {
        val table = engine.newTable(EditorState(emptyList()))
        val body = table.table!!
        val field = FieldRef(table.id, body.rows[1].id, body.columns[0].id)
        val state = EditorState(listOf(table), Selection.Caret(field, 0))
        val typed = engine.changeText(state, field, "a\nb", 3, 3).state
        assertEquals("a<br>b", InlineMarkdown.serialize(typed.blocks[0].table!!.rows[1].cells[0].rich))
    }

    @Test
    fun insertingATableIntoAnEmptyParagraphReplacesIt() {
        val state = EditorState.of(listOf(text("p1", ""))).at("p1", 0)
        val edit = engine.insertBlock(state, engine.newTable(state))
        assertEquals(listOf(BlockTypes.TABLE, BlockTypes.PARAGRAPH), edit.state.blocks.map { it.type })
        assertTrue(edit.state.caret!!.field.isCell)
    }

    @Test
    fun blockSelectionMovesAndDeletesWholeBlocks() {
        val state = EditorState.of(listOf(text("a", "1"), text("b", "2"), text("c", "3")))
        val selected = engine.selectBlocks(state, "b", "c").state
        val moved = engine.moveBlocks(selected, -1).state
        assertEquals(listOf("b", "c", "a"), moved.blocks.map { it.id })
        val deleted = engine.deleteBlocks(selected).state
        assertEquals(listOf("a"), deleted.blocks.map { it.id })
        assertEquals(Selection.Caret(FieldRef("a"), 1), deleted.selection)
        val divider = EditorBlock("d", "divider", """{"id":"d","type":"divider"}""")
        val beforeDivider = EditorState.of(listOf(text("x", "1"), divider))
        val marked = engine.deleteBlocks(engine.selectBlocks(beforeDivider, "x").state).state
        assertEquals(listOf(BlockTypes.PARAGRAPH, BlockTypes.DIVIDER), marked.blocks.map { it.type })
        assertEquals(Selection.Caret(FieldRef(marked.blocks[0].id), 0), marked.selection)
        val all = engine.deleteBlocks(engine.selectAllBlocks(state).state).state
        assertEquals(1, all.blocks.size)
        assertNotEquals("a", all.blocks[0].id)
    }

    @Test
    fun remoteContentKeepsACaretThatStillFits() {
        val state = EditorState.of(listOf(text("a", "긴 문장"))).at("a", 4)
        val next = engine.replaceContent(state, listOf(DocBlock.decode(text("a", "짧"))))
        assertEquals(Selection.Caret(FieldRef("a"), 1), next.selection)
        assertNull(engine.replaceContent(state, listOf(DocBlock.decode(text("b", "x")))).selection)
    }

    @Test
    fun selectingPastTheEdgeStartsABlockSelection() {
        val state = EditorState.of(listOf(text("a", "1"), text("b", "2"))).at("a", 1)
        val edit = engine.extendBlockSelection(state, 1)
        assertIs<Selection.Blocks>(edit.state.selection)
        assertEquals(listOf("a", "b"), edit.state.selectedBlockIds())
    }
}
