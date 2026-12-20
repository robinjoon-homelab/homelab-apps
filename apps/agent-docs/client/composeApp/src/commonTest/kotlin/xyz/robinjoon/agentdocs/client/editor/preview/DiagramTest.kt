package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DiagramTest {
    @Test
    fun zoomKeepsPointerAnchorAtBothLimits() {
        val view = Viewport(1f, Offset(20f, 40f))
        val pointer = Offset(100f, 100f)
        val enlarged = view.at(pointer, 10f)
        assertEquals(8f, enlarged.zoom)
        val reduced = enlarged.at(pointer, .001f)
        assertEquals(.1f, reduced.zoom)
        for (v in listOf(enlarged, reduced)) {
            assertEquals(pointer, v.origin + Offset(80f, 60f) * v.zoom)
        }
    }

    @Test
    fun sourceLineIncludesCommentsAndBlankRows() {
        val ink = Ink(Color.Black, Color.Black, Color.White, Color.Gray, Color.White)
        val drawing = Drawing(ink) { _, _, _ -> error("잘못된 소스는 그리지 않습니다.") }
        val error = assertFailsWith<Syntax> {
            drawing.diagram("%% comment\nsequenceDiagram\n\nA->>B", false)
        }
        assertEquals(4, error.line)
        assertFailsWith<Syntax> { drawing.diagram("graph XX", false) }
        assertFailsWith<Syntax> { drawing.diagram("\\input{file}", true) }
        assertFailsWith<Syntax> { drawing.diagram("{".repeat(100), true) }
    }

    @Test
    fun invalidTransitionsAndChartsIdentifyTheOffendingRow() {
        val ink = Ink(Color.Black, Color.Black, Color.White, Color.Gray, Color.White)
        val drawing = Drawing(ink) { _, _, _ -> error("문법 오류가 먼저 표시되어야 합니다.") }
        val sources = listOf(
            "stateDiagram-v2\n[*] -->",
            "pie\n\"음수\" : -1",
            "gantt\n테스트 :2025-02-29, 2d",
            "classDiagram\nclass Bad {",
            "erDiagram\nA ??? B",
        )
        for (source in sources) {
            val failure = assertFailsWith<Syntax> { drawing.diagram(source, false) }
            assertEquals(2, failure.line)
        }
    }
}
