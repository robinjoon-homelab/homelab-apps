package xyz.robinjoon.agentdocs.client.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class ClipboardTest {
    private val engine = engine()

    @Test
    fun copiedBlocksBecomeMarkdownLikeTheWeb() {
        val state = EditorState.of(
            listOf(
                text("h", "제목", BlockTypes.HEADING, ""","level":2"""),
                item("a", "하나", depth = 1),
                item("b", "**둘**", "task", 2),
                text("q", "인용", BlockTypes.QUOTE),
                text("c", "주의", BlockTypes.CALLOUT, ""","kind":"warning""""),
                text("p", "# 문단"),
            ),
        )
        val clip = assertNotNull(Clipboard.copy(engine.selectAllBlocks(state).state))
        assertEquals("## 제목\n\n- 하나\n    - [ ] **둘**\n\n> 인용\n\n> [!WARNING]\n> 주의\n\n\\# 문단", clip.text)
    }

    @Test
    fun cutAndPasteKeepsIdsAndAllFields() {
        val state = EditorState.of(listOf(text("a", "1", extra = ""","future":3"""), text("b", "2"), text("c", "3")))
        val (clip, cut) = assertNotNull(Clipboard.cut(engine, engine.selectBlocks(state, "a").state))
        val pasted = Clipboard.paste(engine, cut.state.at("c", 1), clip.text, clip).state
        assertEquals(listOf("b", "c", "a"), pasted.blocks.map { it.id })
        assertSame(state.blocks[0].editorBlock, pasted.blocks[2].editorBlock)
    }

    @Test
    fun pastedCopiesWhoseIdsAreTakenGetNewIds() {
        val state = EditorState.of(listOf(text("a", "1"), text("b", "2")))
        val clip = assertNotNull(Clipboard.copy(engine.selectBlocks(state, "a", "b").state))
        val pasted = Clipboard.paste(engine, state.at("b", 1), clip.text, clip).state
        assertEquals(4, pasted.blocks.map { it.id }.toSet().size)
        assertEquals(listOf("1", "2", "1", "2"), pasted.blocks.map { it.rich.text })
        assertEquals(listOf("a", "b"), pasted.blocks.take(2).map { it.id })
        assertNotEquals("b", pasted.blocks[3].id)
    }

    @Test
    fun copiedTextKeepsMarksWhenPastedBack() {
        val state = EditorState.of(listOf(text("a", "x **굵게** y"))).at("a", 2, 4)
        val clip = assertNotNull(Clipboard.copy(state))
        assertEquals("**굵게**", clip.text)
        val pasted = Clipboard.paste(engine, state.at("a", 0), clip.text, clip).state
        assertEquals("**굵게**x **굵게** y", InlineMarkdown.serialize(pasted.blocks[0].rich))
    }

    @Test
    fun markdownTextBecomesBlocks() {
        val markdown = "# 제목\n- 항목\n  1. 번호\n- [x] 완료\n> 인용\n---\n```kt\nval a = 1\n```\n| a | b |\n| :--- | ---: |\n| 1 | 2 |"
        val blocks = assertNotNull(Clipboard.parse(markdown) { "id" + kotlin.random.Random.nextInt() })
        assertEquals(
            listOf("heading", "listItem", "listItem", "listItem", "quote", "divider", "code", "table"),
            blocks.map { it.type },
        )
        assertEquals("task", blocks[3].style)
        assertEquals("kt", blocks[6].language)
        assertEquals(listOf("left", "right"), blocks[7].table!!.columns.map { it.align })
        assertNull(Clipboard.parse("그냥 문장입니다") { "x" })
    }

    @Test
    fun tabSeparatedTextBecomesATable() {
        val blocks = assertNotNull(Clipboard.parse("a\tb\n1\t2\n") { "id" + kotlin.random.Random.nextInt() })
        val table = blocks.single().table!!
        assertEquals(2, table.rows.size)
        assertEquals("2", table.rows[1].cells[1].rich.text)
    }

    @Test
    fun multiLineTextSplitsTheParagraphAroundTheCaret() {
        val state = EditorState.of(listOf(text("a", "앞뒤"))).at("a", 1)
        val edit = Clipboard.paste(engine, state, "하나\n\n둘\n셋", null)
        assertEquals(listOf("앞하나", "둘", "셋뒤"), edit.state.blocks.map { it.rich.text })
        assertEquals("a", edit.state.blocks[0].id)
    }

    @Test
    fun structuredPasteSplitsTheBlockAndKeepsTheTail() {
        val state = EditorState.of(listOf(text("a", "앞뒤"))).at("a", 1)
        val edit = Clipboard.paste(engine, state, "| a | b |\n| --- | --- |\n| 1 | 2 |", null)
        assertEquals(listOf("paragraph", "table", "paragraph"), edit.state.blocks.map { it.type })
        assertEquals("a", edit.state.blocks[0].id)
        assertEquals("뒤", edit.state.blocks[2].rich.text)
    }

    @Test
    fun aTablePastedIntoACellFillsCells() {
        val table = engine.newTable(EditorState(emptyList()))
        val body = table.table!!
        val state = EditorState(listOf(table), Selection.Caret(FieldRef(table.id, body.rows[2].id, body.columns[2].id), 0))
        val filled = Clipboard.paste(engine, state, "x\ty\nz\tw", null).state.blocks[0].table!!
        assertEquals(4, filled.columns.size)
        assertEquals(4, filled.rows.size)
        assertEquals("w", filled.rows[3].cells[3].rich.text)
        assertEquals(body.rows[0].id, filled.rows[0].id)
    }

    @Test
    fun pasteIntoCodeIsRawText() {
        val code = EditorBlock("c", "code", """{"id":"c","type":"code","language":"","code":""}""")
        val state = EditorState.of(listOf(code)).at("c", 0)
        assertEquals("# 제목\n- a", Clipboard.paste(engine, state, "# 제목\n- a", null).state.blocks[0].code)
    }
}
