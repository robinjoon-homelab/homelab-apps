package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult

internal class Vertex(val text: TextLayoutResult, val shape: String) {
    val width = when (shape) {
        "start", "end" -> 20f
        "{" -> text.size.width + text.size.height + 44f
        "((" -> maxOf(text.size.width, text.size.height) + 30f
        else -> text.size.width + 60f
    }
    val height = if (shape in listOf("{", "((", "start", "end")) width else text.size.height + 30f
    var rank = 0
    var center = Offset.Zero
}

internal class Link(val a: String, val b: String, val arrow: String, val caption: TextLayoutResult?)
private val shapes = mapOf("((" to "))", "[(" to ")]", "[" to "]", "(" to ")", "{" to "}")
private val nodeId = Regex("[\\p{L}\\p{N}_]+(?:-[\\p{L}\\p{N}_]+)*+")
private val arrow = Regex("(<-->|-->|---|-\\.->|==>)(?:\\s*\\|([^|]*)\\|)?|--\\s+(.+?)\\s+-->")

internal fun Drawing.flow(rows: List<Pair<Int, String>>, direction: String) {
    val vertices = linkedMapOf<String, Vertex>()
    val edges = mutableListOf<Link>()
    for ((i, row) in rows) {
        var rest = row
        fun node(): String {
            val id = if (rest.contains(' ') && rest.all { it.isLetterOrDigit() || it in " _" }) rest
            else nodeId.matchAt(rest, 0)?.value ?: throw Syntax(i, "노드 이름을 확인하세요.")
            rest = rest.drop(id.length).trimStart()
            val shape = shapes.keys.firstOrNull { rest.startsWith(it) }
            if (shape != null) {
                val closing = shapes.getValue(shape)
                val quoted = rest.getOrNull(shape.length) == '"'
                val start = if (quoted) rest.indexOf('"', shape.length + 1) else shape.length
                if (start < 0) throw Syntax(i, "따옴표를 닫으세요.")
                val end = rest.indexOf(closing, start)
                if (end < 0) throw Syntax(i, "$closing 기호가 필요합니다.")
                vertices[id] = Vertex(label(rest.substring(shape.length, end)), shape)
                rest = rest.drop(end + closing.length).trimStart()
            } else if (id !in vertices) vertices[id] = Vertex(label(id), "[")
            return id
        }
        var a = node()
        while (rest.isNotEmpty()) {
            val edge = arrow.matchAt(rest, 0) ?: throw Syntax(i, "연결 화살표와 노드 모양을 확인하세요.")
            rest = rest.drop(edge.value.length).trimStart()
            val b = node()
            val caption = edge.groupValues[2].ifEmpty { edge.groupValues[3] }
            edges += Link(a, b, edge.groupValues[1].ifEmpty { "-->" }, caption.takeIf { it.isNotEmpty() }?.let { label(it) })
            if (edges.size > 600) throw Syntax(i, "연결 수가 너무 많습니다.")
            a = b
        }
    }
    graph(vertices, edges, direction)
}
