package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText

internal class Syntax(val line: Int, message: String) : IllegalArgumentException(message)

internal data class Ink(val text: Color, val line: Color, val fill: Color, val note: Color, val paper: Color)

internal class Drawing(val ink: Ink, val measure: (String, Float, Boolean) -> TextLayoutResult) {
    var width = 1f
    var height = 1f
    val marks = mutableListOf<DrawScope.() -> Unit>()
    fun paint(scope: DrawScope) = marks.forEach { it(scope) }

    fun label(raw: String, size: Float = 16f) =
        measure(raw.trim().removeSurrounding("\"").replace(Regex("(?i)<br\\s*/?>"), "\n"), size, false)

    fun put(t: TextLayoutResult, x: Float, y: Float) {
        marks += { drawText(t, ink.text, Offset(x - t.size.width / 2f, y - t.size.height / 2f)) }
    }

    fun box(x: Float, y: Float, w: Float, h: Float, shape: String = "[", fill: Color = ink.fill) {
        marks += {
            val at = Offset(x - w / 2, y - h / 2)
            val size = Size(w, h)
            val border = Stroke(1f)
            when (shape) {
                "{" -> {
                    val p = Path().apply {
                        moveTo(x, at.y)
                        lineTo(x + w / 2, y)
                        lineTo(x, y + h / 2)
                        lineTo(at.x, y)
                        close()
                    }
                    drawPath(p, fill)
                    drawPath(p, ink.line, style = border)
                }
                "((" -> {
                    drawCircle(fill, w / 2, Offset(x, y))
                    drawCircle(ink.line, w / 2, Offset(x, y), style = border)
                }
                "[(" -> {
                    val cap = Size(w, 14f)
                    val bottom = Offset(at.x, at.y + h - 14)
                    drawOval(fill, bottom, cap)
                    drawArc(ink.line, 0f, 180f, false, bottom, cap, style = border)
                    drawRect(fill, at + Offset(0f, 7f), Size(w, h - 14))
                    drawOval(fill, at, cap)
                    drawOval(ink.line, at, cap, style = border)
                    for (side in listOf(at.x, at.x + w)) {
                        drawLine(ink.line, Offset(side, at.y + 7), Offset(side, bottom.y + 7))
                    }
                }
                else -> {
                    val r = androidx.compose.ui.geometry.CornerRadius(if (shape == "(") 7f else 2f)
                    drawRoundRect(fill, at, size, r)
                    drawRoundRect(ink.line, at, size, r, style = border)
                }
            }
        }
    }

    fun line(a: Offset, b: Offset, dash: Boolean = false, tip: String = "", weight: Float = 1.5f) {
        marks += {
            val effect = if (dash) PathEffect.dashPathEffect(floatArrayOf(4f, 4f)) else null
            drawLine(ink.line, a, b, weight, pathEffect = effect)
            if (tip.isNotEmpty() && a != b) {
                val v = (b - a) / (b - a).getDistance()
                val n = Offset(-v.y, v.x) * 4.5f
                val l = b - v * 10f + n
                val r = l - n * 2f
                val path = Path().apply {
                    moveTo(l.x, l.y)
                    lineTo(b.x, b.y)
                    lineTo(r.x, r.y)
                }
                when (tip) {
                    ">", ")" -> drawPath(path, ink.line, style = Stroke(1.5f))
                    "x" -> {
                        drawLine(ink.line, l, b - n, 2f)
                        drawLine(ink.line, r, b + n, 2f)
                    }
                    else -> drawPath(path, ink.line)
                }
            }
        }
    }
}

internal fun Drawing.diagram(source: String, math: Boolean) {
    if (source.length > 32000) throw Syntax(1, "미리보기 크기를 초과했습니다.")
    if (math) return formula(source)
    val rows = source.lines().flatMapIndexed { i, raw ->
        val line = raw.trim()
        when {
            line.isEmpty() || line.startsWith("%%") -> emptyList()
            line.length > 4096 -> throw Syntax(i + 1, "한 줄의 미리보기 크기를 초과했습니다.")
            else -> statements(line).map { i + 1 to it }
        }
    }
    if (rows.size > 500) throw Syntax(rows[500].first, "미리보기 크기를 초과했습니다.")
    val (i, header) = rows.firstOrNull() ?: throw Syntax(1, "다이어그램 종류를 입력하세요.")
    when {
        header == "sequenceDiagram" -> sequence(rows.drop(1))
        header.matches(Regex("(flowchart|graph)\\s+(TD|TB|BT|LR|RL)")) -> flow(rows.drop(1), header.takeLast(2))
        header in setOf("stateDiagram", "stateDiagram-v2") -> states(rows.drop(1))
        header in setOf("classDiagram", "erDiagram") -> relations(rows.drop(1), header == "erDiagram")
        header == "mindmap" -> mindmap(rows.drop(1), source.lines())
        header == "pie" || header.startsWith("pie ") -> pie(rows)
        header == "gantt" -> gantt(rows.drop(1))
        else -> throw Syntax(i, "지원하는 다이어그램 종류와 방향을 확인하세요.")
    }
}

// Mermaid 레이블 안의 세미콜론은 문장 구분자가 아니다.
private fun statements(line: String): List<String> = buildList {
    var quoted = false
    var start = 0
    for ((i, c) in line.withIndex()) {
        if (c == '"') quoted = !quoted
        if (c == ';' && !quoted) {
            line.substring(start, i).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
            start = i + 1
        }
    }
    line.substring(start).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
}
