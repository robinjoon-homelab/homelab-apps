package xyz.robinjoon.agentdocs.client.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class DocBlockTest {
    private fun block(json: String): EditorBlock {
        val obj = Json.parseToJsonElement(json).jsonObject
        return EditorBlock(obj.getValue("id").jsonPrimitive.content, obj.getValue("type").jsonPrimitive.content, json)
    }

    private fun fields(block: EditorBlock): JsonObject = Json.parseToJsonElement(block.text).jsonObject

    @Test
    fun untouchedBlocksComeBackAsTheSameObject() {
        val original = block("""{"id":"p1","type":"paragraph","hash":"abcd1234","text":"__그대로__","future":1}""")
        assertSame(original, DocBlock.decode(original).editorBlock)
    }

    @Test
    fun editsKeepUnknownFieldsAndDropTheStaleHash() {
        val original = block("""{"id":"p1","type":"paragraph","hash":"abcd1234","text":"원래","future":{"a":[1,2]}}""")
        val edited = DocBlock.decode(original).withText(RichText.plain("바뀜")).editorBlock
        val obj = fields(edited)
        assertEquals("바뀜", obj.getValue("text").jsonPrimitive.content)
        assertEquals(Json.parseToJsonElement("""{"a":[1,2]}"""), obj["future"])
        assertFalse("hash" in obj)
        assertEquals("p1", edited.id)
    }

    @Test
    fun editingBackToTheOriginalReturnsTheOriginalText() {
        val original = block("""{"id":"p1","type":"paragraph","text":"원래"}""")
        val decoded = DocBlock.decode(original)
        val reverted = decoded.withText(RichText.plain("x")).withText(InlineMarkdown.parse("원래"))
        assertEquals(original, reverted.editorBlock)
    }

    @Test
    fun convertingKeepsIdAndForeignFieldsAndSetsServerFields() {
        val original = block("""{"id":"p1","type":"paragraph","text":"할 일","extra":true}""")
        val task = DocBlock.decode(original).convertTo(BlockKind.ListItem("task", checked = true))
        val obj = fields(task.editorBlock)
        assertEquals(listOf("id", "type", "style", "depth", "checked", "extra", "text"), obj.keys.toList())
        assertEquals(JsonPrimitive(true), obj["checked"])
        assertEquals("p1", task.id)
        val heading = task.convertTo(BlockKind.Heading(2))
        val headingFields = fields(heading.editorBlock)
        assertFalse("style" in headingFields)
        assertEquals(JsonPrimitive(2), headingFields["level"])
    }

    @Test
    fun unsupportedBlocksArePreservedAsIs() {
        val flow = block("""{"id":"f1","type":"flowElement","kind":"button","x":1.5,"actions":[{"when":"tap","to":null,"mode":"page"}]}""")
        val decoded = DocBlock.decode(flow)
        assertEquals(Body.Opaque, decoded.body)
        assertSame(flow, decoded.editorBlock)
        val image = DocBlock.decode(block("""{"id":"i1","type":"image","assetId":"a","alt":"","caption":"c"}"""))
        val captioned = image.withAttr("caption", JsonPrimitive("새 캡션")).editorBlock
        assertEquals("a", fields(captioned).getValue("assetId").jsonPrimitive.content)
    }

    @Test
    fun tablesKeepRowAndColumnIds() {
        val table = block(
            """{"id":"t1","type":"table","columns":[{"id":"c1","align":"left"},{"id":"c2","align":"none"}],""" +
                """"rows":[{"id":"r1","cells":["**머리**","b"]},{"id":"r2","cells":["1","2"]}]}""",
        )
        val decoded = DocBlock.decode(table)
        val body = assertNotNull(decoded.table)
        assertEquals(listOf("c1", "c2"), body.columns.map { it.id })
        assertEquals(Marks.BOLD, body.rows[0].cells[0].rich.bitsAt(0))
        assertSame(table, decoded.editorBlock)
        val raggedJson = """{"id":"t2","type":"table","columns":[{"id":"c1","align":"none"}],"rows":[{"id":"r1","cells":["a","b"]}]}"""
        val ragged = DocBlock.decode(block(raggedJson))
        assertEquals(Body.Opaque, ragged.body)
    }

    @Test
    fun plainTextIsAcceptedWhenTheHostSendsNoJson() {
        val decoded = DocBlock.decode(EditorBlock("p1", "paragraph", "**굵게**"))
        assertEquals("굵게", decoded.rich.text)
        assertTrue(fields(decoded.editorBlock).getValue("text").jsonPrimitive.content == "**굵게**")
    }
}
