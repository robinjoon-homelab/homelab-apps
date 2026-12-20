package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Drives the real DocumentEditor through Compose semantics, headless: text goes in through the same
 * input path as an IME commit, keys through the same handlers as a hardware keyboard. The editor treats
 * Meta and Ctrl alike as the modifier, so these key presses hold on every desktop OS. The clipboard is an
 * in-memory fake: a headless JVM has no system clipboard, and a test must not overwrite the user's.
 */
@OptIn(ExperimentalTestApi::class)
class DocumentEditorUiTest {
    private class Host(initial: List<EditorBlock>) {
        var blocks by mutableStateOf(initial)
        var emits = 0
    }

    // quality-exception: DocumentEditor reads the deprecated LocalClipboardManager, so the fake must implement it.
    @Suppress("DEPRECATION")
    private class FakeClipboard : ClipboardManager {
        var stored: AnnotatedString? = null

        override fun setText(annotatedString: AnnotatedString) {
            stored = annotatedString
        }

        override fun getText(): AnnotatedString? = stored
    }

    private val clipboard = FakeClipboard()

    private class FakeUris : UriHandler {
        val opened = mutableListOf<String>()

        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private val uris = FakeUris()

    private fun para(id: String, text: String) =
        EditorBlock(id, "paragraph", """{"id":"$id","type":"paragraph","text":"$text"}""")

    private fun field(block: EditorBlock, key: String) =
        Json.parseToJsonElement(block.text).jsonObject[key]?.jsonPrimitive?.content

    private fun textOf(block: EditorBlock) = field(block, "text")

    // quality-exception: same deprecated LocalClipboardManager as above, provided only to swap in the fake.
    @Suppress("DEPRECATION")
    private fun ComposeUiTest.editor(host: Host, readOnly: Boolean = false, editorHost: EditorHost = EditorHost.None) = setContent {
        CompositionLocalProvider(LocalClipboardManager provides clipboard, LocalUriHandler provides uris) {
            MaterialTheme {
                DocumentEditor("doc", host.blocks, { host.blocks = it; host.emits++ }, Modifier.fillMaxSize(), readOnly = readOnly, host = editorHost)
            }
        }
    }

    private fun ComposeUiTest.input(text: String) =
        onAllNodesWithText(text, substring = false).filterToOne(hasSetTextAction())

    // The field's semantics text carries the mark styles, so compare only the characters.
    private fun editable(text: String) = SemanticsMatcher("EditableText is '$text'") {
        it.config.getOrNull(SemanticsProperties.EditableText)?.text == text
    }

    private fun cells(block: EditorBlock) = Json.parseToJsonElement(block.text).jsonObject["rows"]!!.let { rows ->
        (rows as kotlinx.serialization.json.JsonArray).map { row ->
            (row.jsonObject["cells"] as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content }
        }
    }

    @Test
    fun `typing keeps the block id`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "가나")))
        editor(host)
        input("가나").let {
            it.performClick()
            it.performTextInputSelection(TextRange(2))
            it.performTextInput("다")
        }
        waitForIdle()
        assertEquals("p1", host.blocks.single().id)
        assertEquals("가나다", textOf(host.blocks.single()))
    }

    @Test
    fun `enter splits and backspace at the start joins back into the same id`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "앞뒤")))
        editor(host)
        input("앞뒤").let {
            it.performClick()
            it.performTextInputSelection(TextRange(1))
            it.performTextInput("\n")
        }
        waitForIdle()
        assertEquals(listOf("앞", "뒤"), host.blocks.map(::textOf))
        assertEquals("p1", host.blocks[0].id)
        input("뒤").performKeyInput { pressKey(Key.Backspace) }
        waitForIdle()
        assertEquals(listOf("앞뒤"), host.blocks.map(::textOf))
        assertEquals("p1", host.blocks[0].id)
    }

    @Test
    fun `markdown shortcut makes a heading and undo steps back`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "")))
        editor(host)
        val first = onAllNodes(hasSetTextAction())[0]
        first.performClick()
        first.performTextInput("#")
        first.performTextInput(" ")
        first.performTextInput("제목")
        waitForIdle()
        val heading = host.blocks.single()
        assertEquals("heading", heading.type)
        assertEquals("p1", heading.id)
        assertEquals("제목", textOf(heading))
        onAllNodes(hasSetTextAction())[0].performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Z) } }
        waitForIdle()
        assertEquals("heading", host.blocks.single().type)
        assertEquals("", textOf(host.blocks.single()))
        onAllNodes(hasSetTextAction())[0].performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.Z) } }
        waitForIdle()
        assertEquals("paragraph", host.blocks.single().type)
    }

    @Test
    fun `slash menu inserts a table followed by a paragraph`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "")))
        editor(host)
        val first = onAllNodes(hasSetTextAction())[0]
        first.performClick()
        first.performTextInput("/table")
        waitForIdle()
        onNodeWithText("표").assertExists()
        first.performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(listOf("table", "paragraph"), host.blocks.map { it.type })
        // Three columns by a header and two rows, plus the paragraph after the table.
        assertEquals(9 + 1, onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
    }

    @Test
    fun `block selection cuts and pastes whole blocks and leaves unknown blocks untouched`() = runComposeUiTest {
        val flowBlock = EditorBlock("f", "flowScreen", """{"id":"f","type":"flowScreen","name":"x"}""")
        val host = Host(listOf(para("a", "하나"), para("b", "둘"), flowBlock))
        editor(host)
        input("하나").performClick().performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onRoot().performKeyInput {
            withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionDown) }
            withKeyDown(Key.MetaLeft) { pressKey(Key.X) }
        }
        waitForIdle()
        assertEquals(listOf("paragraph", "flowScreen"), host.blocks.map { it.type })
        val copied = clipboard.stored?.text.orEmpty()
        assertTrue(copied.contains("하나") && copied.contains("둘"), copied)
        val kept = host.blocks[1]
        onRoot().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.V) } }
        waitForIdle()
        assertEquals(listOf("a", "b", "f"), host.blocks.map { it.id })
        assertSame(kept, host.blocks[2])
    }

    @Test
    fun `a list the host did not get from the editor replaces the content without emitting`() = runComposeUiTest {
        val host = Host(listOf(para("a", "하나")))
        editor(host)
        waitForIdle()
        host.blocks = listOf(para("a", "원격"), para("c", "추가"))
        waitForIdle()
        onNodeWithText("원격").assertExists()
        onNodeWithText("추가").assertExists()
        assertEquals(0, host.emits)
    }

    @Test
    fun `table cells edit in place and tab keeps row and column ids`() = runComposeUiTest {
        val table = EditorBlock(
            "t",
            "table",
            """{"id":"t","type":"table","columns":[{"id":"c1","align":"none"},{"id":"c2","align":"none"}],""" +
                """"rows":[{"id":"r1","cells":["h1","h2"]},{"id":"r2","cells":["x","y"]}]}""",
        )
        val host = Host(listOf(table))
        editor(host)
        input("y").let {
            it.performClick()
            it.performTextInputSelection(TextRange(1))
            it.performTextInput("z")
        }
        // Tab in the last cell adds a row, so the table gains exactly one new row id.
        input("yz").performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        val rows = Json.parseToJsonElement(host.blocks.single().text).jsonObject["rows"].toString()
        assertTrue(rows.contains("\"r1\"") && rows.contains("\"r2\"") && rows.contains("yz"), rows)
        assertEquals(3, Regex("\"id\"").findAll(rows).count())
    }

    @Test
    fun `list shortcut keeps focus and enter continues the list`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "")))
        editor(host)
        val first = onAllNodes(hasSetTextAction())[0]
        first.performClick()
        first.performTextInput("-")
        first.performTextInput(" ")
        first.performTextInput("항목")
        waitForIdle()
        assertEquals("listItem", host.blocks.single().type)
        assertEquals("항목", textOf(host.blocks.single()))
        first.performTextInput("\n")
        waitForIdle()
        onAllNodes(hasSetTextAction())[1].assertIsFocused().performTextInput("둘")
        waitForIdle()
        assertEquals(listOf("항목", "둘"), host.blocks.map(::textOf))
        assertEquals(listOf("listItem", "listItem"), host.blocks.map { it.type })
    }

    @Test
    fun `shift enter is a soft break and mod b bolds the selection`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "ab")))
        editor(host)
        input("ab").let {
            it.performClick()
            it.performTextInputSelection(TextRange(1))
        }
        input("ab").performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        waitForIdle()
        assertEquals("a<br>b", textOf(host.blocks.single()))
        val first = onAllNodes(hasSetTextAction())[0]
        first.performTextInputSelection(TextRange(0, 3))
        first.performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.B) } }
        waitForIdle()
        // Same output as the web editor: a break inside bold closes and reopens the mark.
        assertEquals("**a**<br>**b**", textOf(host.blocks.single()))
    }

    @Test
    fun `read only shows the text with no editable field and never emits`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "읽기")))
        editor(host, readOnly = true)
        onNodeWithText("읽기").assertExists()
        assertEquals(0, onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        waitForIdle()
        assertEquals(0, host.emits)
        assertEquals("읽기", textOf(host.blocks.single()))
    }

    @Test
    fun `an image without alt text shows the warning until alt text is typed`() = runComposeUiTest {
        val image = EditorBlock("i1", "image", """{"id":"i1","type":"image","assetId":"a1","alt":"","caption":"그림"}""")
        val host = Host(listOf(image, para("p1", "끝")))
        editor(host)
        onNodeWithText("대체 텍스트 없음").assertExists()
        val emptyField = SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        onAllNodes(hasSetTextAction()).filterToOne(emptyField).performTextInput("상태 전이")
        waitForIdle()
        onNodeWithText("대체 텍스트 없음").assertDoesNotExist()
        assertEquals("상태 전이", field(host.blocks.first(), "alt"))
        assertEquals("a1", field(host.blocks.first(), "assetId"))
    }

    @Test
    fun `read only hides the alt text warning`() = runComposeUiTest {
        val image = EditorBlock("i1", "image", """{"id":"i1","type":"image","assetId":"a1","alt":""}""")
        editor(Host(listOf(image)), readOnly = true)
        onNodeWithText("이미지").assertExists()
        onNodeWithText("대체 텍스트 없음").assertDoesNotExist()
    }
    @Test
    fun `typed bold markdown hides its delimiters and backspace brings them back`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "")))
        editor(host)
        val first = onAllNodes(hasSetTextAction())[0]
        first.performClick()
        for (char in "**굵게**") first.performTextInput(char.toString())
        waitForIdle()
        first.assert(editable("굵게"))
        assertEquals("**굵게**", textOf(host.blocks.single()))
        first.performKeyInput { pressKey(Key.Backspace) }
        waitForIdle()
        first.assert(editable("**굵게**"))
    }

    @Test
    fun `the selection toolbar comments on the selected text and bolds it`() = runComposeUiTest {
        val anchors = mutableListOf<CommentAnchor>()
        val host = Host(listOf(para("p1", "가나다라")))
        editor(host, editorHost = EditorHost(onComment = { anchors += it }))
        input("가나다라").let {
            it.performClick()
            it.performTextInputSelection(TextRange(1, 3))
        }
        waitForIdle()
        onNodeWithContentDescription("댓글 (⌘⌥M)").performClick()
        waitForIdle()
        assertEquals(listOf<CommentAnchor>(CommentAnchor.Text("p1", 1, 3, "나다")), anchors)
        onNodeWithContentDescription("굵게").performClick()
        waitForIdle()
        assertEquals("가**나다**라", textOf(host.blocks.single()))
    }

    @Test
    fun `reading offers only the comment button for a selection`() = runComposeUiTest {
        val anchors = mutableListOf<CommentAnchor>()
        editor(Host(listOf(para("p1", "읽는 글"))), readOnly = true, editorHost = EditorHost(onComment = { anchors += it }))
        onNodeWithText("읽는 글").performTextInputSelection(TextRange(0, 2))
        waitForIdle()
        onNodeWithContentDescription("굵게").assertDoesNotExist()
        onNodeWithContentDescription("댓글 (⌘⌥M)").performClick()
        waitForIdle()
        assertEquals(listOf<CommentAnchor>(CommentAnchor.Text("p1", 0, 2, "읽는")), anchors)
    }

    @Test
    fun `mention and document link suggestions insert the picked entry`() = runComposeUiTest {
        val host = Host(listOf(para("p1", "")))
        val documents = listOf(DocLinkSuggestion("d2", "설계 문서", "공간"))
        editor(
            host,
            editorHost = EditorHost(
                mentionLogins = listOf("robin", "rose", "amy"),
                searchDocuments = { query -> documents.filter { query in it.title } },
            ),
        )
        val first = onAllNodes(hasSetTextAction())[0]
        first.performClick()
        first.performTextInput("@ro")
        waitForIdle()
        onNodeWithText("@robin").assertExists()
        onNodeWithText("@amy").assertDoesNotExist()
        first.performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.Enter)
        }
        waitForIdle()
        first.assert(editable("@rose "))
        first.performTextInput("[[설계")
        waitForIdle()
        onNodeWithText("공간").assertExists()
        first.performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        first.assert(editable("@rose 설계 문서 "))
        assertEquals("@rose [설계 문서](doc:d2)", textOf(host.blocks.single()))
    }

    @Test
    fun `the placeholder shows only on the empty paragraph holding the caret`() = runComposeUiTest {
        editor(Host(listOf(para("p1", ""), para("p2", "끝"))))
        onAllNodes(hasSetTextAction())[0].performClick()
        waitForIdle()
        onNodeWithText(PARAGRAPH_PLACEHOLDER).assertExists()
        input("끝").performClick()
        waitForIdle()
        onNodeWithText(PARAGRAPH_PLACEHOLDER).assertDoesNotExist()
    }

    @Test
    fun `the hover handle adds a block below and its menu moves and deletes blocks`() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val host = Host(listOf(para("a", "하나"), para("b", "둘")))
        editor(host)
        input("하나").performMouseInput { moveTo(center) }
        waitForIdle()
        onNodeWithContentDescription("아래에 블록 추가").performClick()
        waitForIdle()
        assertEquals(listOf("하나", "/", "둘"), host.blocks.map(::textOf))
        onNodeWithContentDescription("블록").assertExists()
        input("/").performKeyInput { pressKey(Key.Escape) }
        input("둘").performMouseInput { moveTo(center) }
        waitForIdle()
        onNodeWithContentDescription("블록 메뉴").performClick()
        waitForIdle()
        onNodeWithText("위로 이동").performClick()
        waitForIdle()
        assertEquals(listOf("하나", "둘", "/"), host.blocks.map(::textOf))
        onNodeWithText("삭제").performClick()
        waitForIdle()
        assertEquals(listOf("하나", "/"), host.blocks.map(::textOf))
    }

    @Test
    fun `shift arrows select table cells that copy and clear together`() = runComposeUiTest {
        val table = EditorBlock(
            "t",
            "table",
            """{"id":"t","type":"table","columns":[{"id":"c1","align":"none"},{"id":"c2","align":"none"}],""" +
                """"rows":[{"id":"r1","cells":["h1","h2"]},{"id":"r2","cells":["x","y"]}]}""",
        )
        val host = Host(listOf(table))
        editor(host)
        input("h1").performClick().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionDown) } }
        waitForIdle()
        onRoot().performKeyInput { withKeyDown(Key.MetaLeft) { pressKey(Key.C) } }
        val copied = clipboard.stored?.text.orEmpty()
        assertTrue("h1" in copied && "x" in copied && "h2" !in copied && "y" !in copied, copied)
        onRoot().performKeyInput { pressKey(Key.Backspace) }
        waitForIdle()
        assertEquals(listOf(listOf("", "h2"), listOf("", "y")), cells(host.blocks.single()))
        assertEquals(1, host.blocks.size)
    }

    @Test
    fun `a link follows on click while reading`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val doc = para("p1", "[설계](doc:d2)")
        val site = para("p2", "[사이트](https://example.com)")
        editor(Host(listOf(doc, site)), readOnly = true, editorHost = EditorHost(onOpenDocument = { opened += it }))
        onNodeWithText("설계").performMouseInput { click(Offset(4f, centerY)) }
        onNodeWithText("사이트").performMouseInput { click(Offset(4f, centerY)) }
        waitForIdle()
        assertEquals(listOf("d2"), opened)
        assertEquals(listOf("https://example.com"), uris.opened)
    }

    @Test
    fun `a plain click on a link while editing places the caret instead of following it`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val host = Host(listOf(para("p1", "[설계](doc:d2)")))
        editor(host, editorHost = EditorHost(onOpenDocument = { opened += it }))
        input("설계").performMouseInput { click(Offset(4f, centerY)) }
        waitForIdle()
        assertEquals(emptyList(), opened)
        input("설계").assertIsFocused()
        assertEquals(0, host.emits)
    }

    @Test
    fun `choosing mermaid in the code language menu shows the diagram views`() = runComposeUiTest {
        val code = EditorBlock("c", "code", """{"id":"c","type":"code","language":"kotlin","code":"graph TD"}""")
        val host = Host(listOf(code))
        editor(host)
        onNodeWithContentDescription("다이어그램 보기").assertDoesNotExist()
        onNodeWithContentDescription("코드 언어").performClick()
        waitForIdle()
        onNodeWithText("다이어그램 (mermaid)").performClick()
        waitForIdle()
        assertEquals("mermaid", field(host.blocks.single(), "language"))
        assertEquals("graph TD", field(host.blocks.single(), "code"))
        onNodeWithContentDescription("다이어그램 보기").assertExists()
    }
}
