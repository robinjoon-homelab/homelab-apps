package xyz.robinjoon.agentdocs.client.editor.media

import kotlin.test.*
import xyz.robinjoon.agentdocs.client.editor.*

class MediaDecodeTest {
    @Test
    fun rendersSvgAndRejectsBrokenBitmap() {
        val stroke = InkStroke(listOf(InkPoint(1f, 2f), InkPoint(5f, 7f)), "#000000")
        val svg = MediaDrawingScene().picture()
        val bitmap = decodeMedia(svg.encodeToByteArray())
        assertEquals(16f / 9, bitmap.width.toFloat() / bitmap.height)
        assertEquals(88, decodeMedia(MediaDrawingScene().add("freedraw", stroke.points).picture().encodeToByteArray()).width)
        assertFails { decodeMedia(byteArrayOf(1, 2)) }
    }
}
