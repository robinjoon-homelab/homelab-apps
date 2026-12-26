package xyz.robinjoon.agentdocs.client.ui.common

import java.util.Base64
import kotlin.test.*

class MediaDecodeTest {
    @Test
    fun rendersSvgAndRasterAndRejectsBrokenPictures() {
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 160 90" width="160" height="90"><rect width="160" height="90"/></svg>"""
        val drawn = decodeMedia(svg.encodeToByteArray())
        assertEquals(16f / 9, drawn.width.toFloat() / drawn.height)
        val png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=",
        )
        assertEquals(1, decodeMedia(png).width)
        assertFails { decodeMedia(byteArrayOf(1, 2)) }
    }
}
