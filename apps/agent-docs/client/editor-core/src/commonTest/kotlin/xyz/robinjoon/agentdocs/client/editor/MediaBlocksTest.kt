package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.*
import kotlin.test.*

class MediaBlocksTest {
    @Test
    fun insertsAndReplacesMockupWithoutLosingMetadata() {
        val html = mediaBlock("block", "first", "sample.html", "text/html")
        assertEquals("image", html.type)
        assertEquals("mockup", html.mediaFields().getValue("caption").jsonPrimitive.content)
        val updated = html.changeMedia("assetId" to "second")
        assertEquals("sample.html", updated.mediaFields().getValue("alt").jsonPrimitive.content)
        assertEquals("second", updated.mediaFields().getValue("assetId").jsonPrimitive.content)
        assertEquals(html.id, updated.id)
        val photo = mediaBlock("photo", "a", "logo.png", "image/png")
        assertEquals("", photo.mediaFields().getValue("alt").jsonPrimitive.content)
    }

    @Test
    fun escapesFileNamesInsideDownloadLink() {
        val name = "자료 [1] (완료).pdf"
        val block = mediaBlock("file", "file-id", name, "application/pdf")
        val text = InlineMarkdown.parse(block.mediaFields().getValue("text").jsonPrimitive.content)
        assertEquals(name, text.text)
        assertEquals("asset:file-id", text.hrefAt(0))
    }

    @Test
    fun savesMatchingDrawingAndPreservesOriginalElements() {
        val scene = MediaDrawingScene()
        val stroke = InkStroke(listOf(InkPoint(2f, 3f), InkPoint(8f, 6f)), "#1971c2")
        val first = scene.add("freedraw", stroke.points, MediaPen(stroke.color))
        val svg = first.picture()
        assertContains(svg, "2.0,3.0 8.0,6.0")
        val source = first.source()
        val original = Json.parseToJsonElement(source).jsonObject.getValue("elements").jsonArray.single()
        val updated = MediaDrawingScene(source).add("freedraw", stroke.points, MediaPen(stroke.color)).source()
        val elements = Json.parseToJsonElement(updated).jsonObject.getValue("elements").jsonArray
        assertEquals(2, elements.size)
        assertEquals(original, elements.first())
        assertNotEquals(original.jsonObject["id"], elements.last().jsonObject["id"])
        assertFailsWith<IllegalArgumentException> { InkStroke(stroke.points, "url(bad)") }
        assertFails { MediaDrawingScene("{}") }
    }
}
