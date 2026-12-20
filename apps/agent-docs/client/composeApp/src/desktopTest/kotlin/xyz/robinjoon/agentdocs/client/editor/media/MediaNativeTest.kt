package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import kotlin.test.*
import xyz.robinjoon.agentdocs.client.editor.*

@OptIn(ExperimentalTestApi::class)
class MediaNativeTest {
    @Test
    fun staticLayoutShowsLocalContentWithoutNavigationOrScript() = runComposeUiTest {
        val page = parseMediaHtml("""
            <style>.row { display:flex; gap: 12px } #cta {background:#123456; color:white}</style>
            <div class="row"><h1>제목</h1><button id="cta" onclick="alert('x')">보내기</button></div>
            <div style="display:grid;grid-template-columns:repeat(2,1fr)"><a href="https://example.org">링크</a>
            <img src="https://example.org/example.png" alt="설명"></div>
            <script>test()</script><p style="display:none">숨김</p>""")
        val row = page.children.first()
        assertEquals("flex",row.css["display"])
        assertEquals("#123456",row.children.last().css["background"])
        assertNull(row.children.last().attributes["onclick"])
        assertNull(page.children[1].children.last().attributes["src"])
        setContent { MediaHtmlView(page) }
        onNodeWithText("제목").assertExists()
        onNodeWithText("보내기").assertHasNoClickAction()
        onNodeWithText("링크").assertHasNoClickAction()
        onNodeWithText("설명").assertExists()
        onNodeWithText("숨김").assertDoesNotExist()
    }

    @Test
    fun validatesRasterBeforeDecoding() {
        val png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII="
        assertEquals(1, decodeMedia(assertNotNull(inlinePicture(png))).width)
        assertNull(inlinePicture("data:image/png;base64,PHN2Zy8+"))
        assertNull(inlinePicture("https://example.org/a.png"))
        assertNull(inlinePicture("data:image/svg+xml;base64,PHN2Zy8+"))
    }

    @Test
    fun changesSelectionStyleAndUndoesDeletion() = runComposeUiTest {
        val state = MediaCanvasState(MediaDrawingScene().add("rectangle", listOf(InkPoint(1f,2f),InkPoint(100f,70f))))
        setContent { androidx.compose.foundation.layout.Column { MediaCanvas(state,true) } }
        val canvas = onNodeWithContentDescription("손그림 캔버스")
        canvas.performTouchInput { click(center) }
        runOnIdle { assertNotNull(state.item) }
        val scale = state.view.scale
        canvas.performTouchInput { swipe(center,center+Offset(30f,15f)) }
        runOnIdle {
            assertEquals(1f+30/scale, state.item!!.box.x, 0.02f)
            assertEquals(2f+15/scale, state.item!!.box.y, 0.02f)
        }
        val corner = state.view.screen(state.item!!.bounds.end).let { Offset(it.x,it.y) }
        canvas.performTouchInput { swipe(corner,corner-Offset(30f,15f)) }
        runOnIdle {
            assertEquals(99f-30/scale, state.item!!.box.width, 0.02f)
            assertEquals(68f-15/scale, state.item!!.box.height, 0.02f)
        }
        onNodeWithText("4px").performClick()
        runOnIdle { assertEquals("4", state.item!!.raw.field("strokeWidth")) }
        onNodeWithText("삭제").performClick()
        runOnIdle {
            assertTrue(state.scene.figures.isEmpty())
            state.undo()
            assertEquals(1,state.scene.figures.size)
        }
    }
}
