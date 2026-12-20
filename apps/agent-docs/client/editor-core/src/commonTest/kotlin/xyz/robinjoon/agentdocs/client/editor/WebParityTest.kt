package xyz.robinjoon.agentdocs.client.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Behaviour copied from the web editor: input rules, autolink, suggestions, cell selection, handles, anchors. */
class WebParityTest {
    private val engine = engine()

    private fun type(state: EditorState, id: String, typed: String): Edit {
        val text = state.fieldText(FieldRef(id))!!.text
        val caret = state.caret!!.start
        val next = text.substring(0, caret) + typed + text.substring(caret)
        return engine.changeText(state, FieldRef(id), next, caret + typed.length, caret + typed.length)
    }

    @Test
    fun typedMarkdownBecomesMarksAndTheNextCharacterIsPlain() {
        val cases = listOf(
            "**굵게*" to "*" to "**굵게**",
            "__굵게_" to "_" to "**굵게**",
            "*기울임" to "*" to "*기울임*",
            "_기울임" to "_" to "*기울임*",
            "~~취소~" to "~" to "~~취소~~",
            "a `code" to "`" to "a `code`",
        )
        for ((setup, expected) in cases) {
            val (before, typed) = setup
            val state = EditorState.of(listOf(text("p", before.replace("*", "\\\\*").replace("_", "\\\\_").replace("~", "\\\\~").replace("`", "\\\\`"))))
            val plain = state.blocks[0].rich.text
            assertEquals(before, plain)
            val edit = type(state.at("p", plain.length), "p", typed)
            assertEquals(expected, edit.state.blocks[0].editorBlock.field("text"), "typed $typed after $before")
            assertNotNull(edit.undoRule)
            val after = type(edit.state, "p", "x")
            assertEquals(expected + "x", after.state.blocks[0].editorBlock.field("text"))
        }
    }

    @Test
    fun markRulesNeedASpaceOrLineStartBeforeTheDelimiter() {
        val state = EditorState.of(listOf(text("p", "snake\\\\_case"))).at("p", 10)
        val edit = type(state, "p", "_")
        assertEquals("snake_case_", edit.state.blocks[0].rich.text)
        assertNull(edit.undoRule)
    }

    @Test
    fun noRuleRunsNextToInlineCode() {
        val state = EditorState.of(listOf(text("p", "`a`"))).at("p", 1)
        val edit = type(state, "p", "*")
        assertNull(edit.undoRule)
    }

    @Test
    fun typingASpaceAfterAnAddressLinksIt() {
        val state = EditorState.of(listOf(text("p", "보기 https://example.com/a."))).at("p", 25)
        val edit = type(state, "p", " ")
        // Stored markdown drops the trailing space; the field keeps it.
        assertEquals("보기 [https://example.com/a](https://example.com/a).", edit.state.blocks[0].editorBlock.field("text"))
        val www = type(EditorState.of(listOf(text("q", "www.robinjoon.xyz"))).at("q", 17), "q", " ")
        assertEquals("[www.robinjoon.xyz](https://www.robinjoon.xyz)", www.state.blocks[0].editorBlock.field("text"))
        val plain = type(EditorState.of(listOf(text("r", "그냥.텍스트"))).at("r", 6), "r", " ")
        assertEquals("그냥.텍스트", plain.state.blocks[0].editorBlock.field("text"))
    }

    @Test
    fun pastingAnAddressOverSelectedTextLinksIt() {
        val state = EditorState.of(listOf(text("p", "여기를 보세요"))).at("p", 0, 3)
        val edit = Clipboard.paste(engine, state, "https://robinjoon.xyz", null)
        assertEquals("[여기를](https://robinjoon.xyz) 보세요", edit.state.blocks[0].editorBlock.field("text"))
    }

    @Test
    fun slashItemsFollowTheWebOrder() {
        assertEquals(
            listOf("h1", "h2", "h3", "h4", "h5", "h6", "bullet", "numbered", "task", "quote", "callout", "code", "mermaid", "table", "mockup", "drawing", "attachment", "math", "image", "divider"),
            SlashMenu.items.map { it.key },
        )
        assertEquals(listOf("image"), SlashMenu.filter("사진").map { it.key })
        assertNull(SlashMenu.query(EditorState.of(listOf(item("l", "/"))).at("l", 1)))
    }

    @Test
    fun docLinkAndMentionSuggestions() {
        val state = EditorState.of(listOf(text("p", "참고 [[운영 문서"))).at("p", 10)
        val query = assertNotNull(Suggestions.query(state))
        assertEquals(SuggestionKind.DocLink, query.kind)
        assertEquals("운영 문서", query.query)
        val linked = Suggestions.insertDocLink(engine, state, query, "d1", "운영 안내")
        assertEquals("참고 [운영 안내](doc:d1)", linked.state.blocks[0].editorBlock.field("text"))
        assertEquals("참고 운영 안내 ", linked.state.blocks[0].rich.text)
        assertEquals(9, linked.state.caret!!.start)

        val mention = EditorState.of(listOf(text("m", "안녕 @rob"))).at("m", 7)
        val at = assertNotNull(Suggestions.query(mention))
        assertEquals(SuggestionKind.Mention, at.kind)
        assertEquals("rob", at.query)
        assertEquals("안녕 @robinjoon ", Suggestions.insertMention(engine, mention, at, "robinjoon").state.blocks[0].rich.text)
        assertNull(Suggestions.query(EditorState.of(listOf(text("e", "mail@rob"))).at("e", 8)))
        assertEquals(listOf("Robin", "rob"), Suggestions.filterMentionLogins(listOf("Robin", "alice", "rob"), "RO"))
    }

    @Test
    fun cellSelectionCopiesClearsAndPastes() {
        val table = engine.newTable(EditorState(emptyList()))
        val body = table.table!!
        val filled = table.withBody(body.copy(rows = body.rows.mapIndexed { r, row -> row.copy(cells = row.cells.mapIndexed { c, _ -> TableCell(RichText.plain("$r$c")) }) }))
        val state = EditorState(listOf(filled))
        val anchor = FieldRef(filled.id, body.rows[0].id, body.columns[0].id)
        val focus = FieldRef(filled.id, body.rows[1].id, body.columns[1].id)
        val selected = engine.selectCells(state, anchor, focus).state
        assertIs<Selection.Cells>(selected.selection)
        assertEquals(listOf(filled.id), selected.selectedBlockIds())

        val clip = assertNotNull(Clipboard.copy(selected))
        val copied = clip.blocks!!.single().table!!
        assertEquals(listOf("00", "01"), copied.rows[0].cells.map { it.rich.text })
        assertEquals(listOf("10", "11"), copied.rows[1].cells.map { it.rich.text })

        val cleared = engine.clearCells(selected).state.blocks[0].table!!
        assertEquals(listOf("", "", "02"), cleared.rows[0].cells.map { it.rich.text })
        assertEquals(listOf("", "", "12"), cleared.rows[1].cells.map { it.rich.text })

        val extended = engine.extendCells(selected, 1, 0)!!.state.selection as Selection.Cells
        assertEquals(body.rows[2].id, extended.focusRow)

        val corner = FieldRef(filled.id, body.rows[1].id, body.columns[1].id)
        val pasteTarget = engine.selectCells(state, corner, FieldRef(filled.id, body.rows[2].id, body.columns[2].id)).state
        val pasted = Clipboard.paste(engine, pasteTarget, clip.text, clip).state.blocks[0].table!!
        assertEquals(listOf("10", "00", "01"), pasted.rows[1].cells.map { it.rich.text })
    }

    @Test
    fun handleActionsMoveInsertAndDropBlocks() {
        val state = EditorState.of(listOf(text("a", "A"), text("b", "B"), text("c", "C")))
        assertEquals(listOf("b", "a", "c"), engine.moveBlock(state, "a", 1).state.blocks.map { it.id })
        assertSame(state, engine.moveBlock(state, "a", -1).state)
        val dropped = engine.moveBlockTo(state, "a", 3).state
        assertEquals(listOf("b", "c", "a"), dropped.blocks.map { it.id })
        assertEquals(Selection.Blocks("a", "a"), dropped.selection)
        assertEquals(listOf("c", "a", "b"), engine.moveBlockTo(state, "c", 0).state.blocks.map { it.id })
        val added = engine.insertParagraphAfter(state, "a", "/").state
        assertEquals("/", added.blocks[1].rich.text)
        assertEquals(1, added.caret!!.start)
        assertNotNull(SlashMenu.query(added))
        assertEquals(listOf("a", "c"), engine.deleteBlock(state, "b").state.blocks.map { it.id })
    }

    @Test
    fun anchorsUseOffsetsIntoTheStoredText() {
        val state = EditorState.of(listOf(text("p", "  앞 **굵게** 뒤"))).at("p", 4, 6)
        val anchor = assertIs<CommentAnchor.Text>(Anchors.forSelection(state))
        assertEquals("굵게", anchor.quote)
        val stored = Anchors.storedText(state.blocks[0].rich)
        assertEquals("굵게", stored.substring(anchor.start, anchor.end))
        val collapsed = Anchors.forSelection(state.at("p", 2))
        assertEquals(CommentAnchor.Block("p"), collapsed)
        val marks = listOf(ThreadMark("t1", anchor, anchor.start, anchor.end))
        val highlight = Anchors.highlights(marks, state.blocks[0], FieldRef("p")).single()
        assertEquals(4 to 6, highlight.start to highlight.end)
    }
}
