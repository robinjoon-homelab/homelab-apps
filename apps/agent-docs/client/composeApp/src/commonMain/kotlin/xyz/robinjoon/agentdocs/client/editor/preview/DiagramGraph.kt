package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult

private class Route(val edge: Link, val a: Vertex, val b: Vertex) {
    val first = minOf(a.rank, b.rank)
    val last = maxOf(a.rank, b.rank)
    val loop = a === b
    val direct = last == first + 1
    var lane = 0f
    var start = 0f
    var end = 0f
}

private fun rank(vertices: Map<String, Vertex>, edges: List<Link>) {
    val remaining = vertices.keys.toMutableSet()
    val incoming = edges.filter { it.a != it.b }.groupingBy { it.b }.eachCount().toMutableMap()
    val outgoing = edges.groupBy { it.a }
    while (remaining.isNotEmpty()) {
        val key = remaining.minWith(compareBy<String> { incoming[it] ?: 0 }.thenByDescending { vertices.getValue(it).rank })
        remaining.remove(key)
        for (edge in outgoing[key].orEmpty()) {
            if (edge.b !in remaining) continue
            incoming[edge.b] = incoming.getValue(edge.b) - 1
            val next = vertices.getValue(edge.b)
            next.rank = maxOf(next.rank, vertices.getValue(key).rank + 1)
        }
    }
}

internal fun Drawing.graph(vertices: Map<String, Vertex>, edges: List<Link>, direction: String) {
    if (vertices.isEmpty()) throw Syntax(1, "노드를 입력하세요.")
    rank(vertices, edges)
    val routes = edges.map { Route(it, vertices.getValue(it.a), vertices.getValue(it.b)) }
    GraphLayout(this, vertices.values, routes, direction).paint()
}

private class GraphLayout(
    val drawing: Drawing,
    val nodes: Collection<Vertex>,
    routes: List<Route>,
    direction: String,
) {
    private val horizontal = direction in listOf("LR", "RL")
    private val reverse = direction in listOf("BT", "RL")
    fun Vertex.along() = if (horizontal) width else height
    fun Vertex.across() = if (horizontal) height else width
    fun TextLayoutResult.along() = if (horizontal) size.width else size.height
    fun TextLayoutResult.across() = if (horizontal) size.height else size.width
    val levels = nodes.groupBy { it.rank }.entries.sortedBy { it.key }.map { it.value }
    val gaps = levels.indices.map { level ->
        routes.filter { !it.loop && (level == it.first || level + 1 == it.last) }
    }
    val loops = routes.filter { it.loop }.groupBy { it.a }
    fun loopSpace(v: Vertex) = loops[v].orEmpty().sumOf { (it.edge.caption?.across() ?: 0) + 54 }.toFloat()
    val spans = levels.map { level -> level.sumOf { (it.across() + loopSpace(it)).toDouble() }.toFloat() + 50 * (level.size - 1) }
    val extent = levels.map { level ->
        maxOf(level.maxOf { it.along() }, level.flatMap { loops[it].orEmpty() }.maxOfOrNull { (it.edge.caption?.along() ?: 0) + 8f } ?: 0f)
    }
    val gap = gaps.map { group ->
        val caption = group.maxOfOrNull { it.edge.caption?.along() ?: 0 } ?: 0
        if (group.isEmpty()) 0f else maxOf(62f, caption + 54f)
    }
    val length = extent.sum() + gap.sum() + 24
    val captionSpan = gaps.mapIndexed { j, group ->
        group.sumOf { (if (it.first == j) it.edge.caption?.across() ?: 0 else 0) + 28 }
    }.max()
    val breadth = maxOf(spans.max(), captionSpan.toFloat()) + 24
    fun point(u: Float, v: Float): Offset {
        val main = if (reverse) length - u else u
        return if (horizontal) Offset(main, v) else Offset(v, main)
    }
    fun Vertex.v() = if (horizontal) center.y else center.x
    val mid = mutableListOf<Float>()
    val detours = routes.filter { !it.direct && !it.loop }.sortedBy { it.last - it.first }
    val captions = mutableListOf<Pair<TextLayoutResult, Offset>>()
    var shift = 0f

    fun paint() {
        placeNodes()
        placeDetours()
        gaps.forEachIndexed { j, group -> if (group.isNotEmpty()) drawGap(j, group) }
        drawLoops()
        drawLabels()
        nodes.forEach { drawing.drawVertex(it) }
    }

    private fun placeNodes() {
        var u = 12f
        levels.forEachIndexed { j, level ->
            var v = (breadth - spans[j]) / 2
            mid += u + extent[j] / 2
            for (node in level) {
                node.center = point(mid[j], v + node.across() / 2)
                v += node.across() + 50 + loopSpace(node)
            }
            u += gap[j] + extent[j]
        }
    }

    // 여러 단계를 건너뛰는 연결은 중간 노드의 바깥을 지나도록 한다.
    private fun placeDetours() {
        val leftRoutes = detours.filter { it.a.v() + it.b.v() < breadth }
        shift = leftRoutes.size * 28f
        for (node in nodes) node.center += if (horizontal) Offset(0f, shift) else Offset(shift, 0f)
        var outside = breadth + shift
        var before = shift
        for (r in detours) {
            if (r in leftRoutes) {
                r.lane = before - 12
                before -= 28
            } else {
                r.lane = outside + 12
                outside += 28
            }
            if (r.last - r.first > 2) {
                drawing.line(point(mid[r.first + 1], r.lane), point(mid[r.last - 1], r.lane), r.edge.arrow.contains('.'))
            }
        }
        drawing.width = if (horizontal) length else outside
        drawing.height = if (horizontal) outside else length
    }

    fun Route.low() = if (a.rank < b.rank) a else b
    fun Route.high() = if (a.rank < b.rank) b else a
    fun Route.from(j: Int) = if (j == first) low().v() else lane
    fun Route.to(j: Int) = if (j + 1 == last) high().v() else lane

    private fun drawGap(j: Int, group: List<Route>) {
        val center = mid[j] + (extent[j] + gap[j]) / 2
        val ordered = group.sortedBy { it.from(j) + it.to(j) }
        spreadPorts(j, ordered)
        val sizes = ordered.map { (if (it.first == j) it.edge.caption?.across() ?: 0 else 0) + 28f }
        var remaining = sizes.sum()
        var left = 12f + shift
        for (r in ordered) {
            val first = j == r.first
            val last = j + 1 == r.last
            val x = r.from(j) + if (first) r.start else 0f
            val y = r.to(j) + if (last) r.end else 0f
            val caption = r.edge.caption?.takeIf { first }
            val size = (caption?.across() ?: 0) + 28f
            val min = left + size / 2
            val max = breadth + shift - 12 - remaining + size / 2
            val slot = ((x + y) / 2).coerceIn(min, maxOf(min, max))
            left = slot + size / 2
            remaining -= size
            drawSegment(j, r, point(center, slot))
            if (caption != null) captions += caption to point(center, slot)
        }
    }

    // 공유하는 노드에서도 각 화살촉이 별도 위치에 닿도록 한다.
    private fun spreadPorts(j: Int, ordered: List<Route>) {
        for (node in levels[j] + levels[j + 1]) {
            val ports = ordered.filter { it.a === node || it.b === node }
            val step = minOf(18f, node.across() / (ports.size + 1))
            ports.forEachIndexed { index, r ->
                val offset = (index - (ports.size - 1) / 2f) * step
                if (node.rank == j) r.start = offset else r.end = offset
            }
        }
    }

    private fun drawSegment(j: Int, r: Route, slot: Offset) {
        val first = j == r.first
        val last = j + 1 == r.last
        val a = r.low()
        val b = r.high()
        val start = if (first) mid[j] + a.along() / 2 else mid[j]
        val end = if (last) mid[j + 1] - b.along() / 2 else mid[j + 1]
        val x = r.from(j) + if (first) r.start else 0f
        val y = r.to(j) + if (last) r.end else 0f
        val half = ((gap[j] - 54) / 2 + 2).coerceAtLeast(3f)
        val delta = if (horizontal) Offset(half, 0f) else Offset(0f, half)
        val spacing = if (reverse) -delta else delta
        val points = listOf(
            point(start, x), point(start + 11, x),
            slot - spacing, slot + spacing,
            point(end - 11, y), point(end, y),
        )
        if (a === r.a) drawing.drawRoute(r.edge, points, first, last)
        else drawing.drawRoute(r.edge, points.reversed(), last, first)
    }

    private fun drawLoops() {
        for ((node, self) in loops) {
            val start = node.v() + node.across() / 2
            val main = mid[node.rank]
            var lane = start
            for (r in self) {
                val caption = r.edge.caption
                val delta = node.along() * .35f
                lane += 27 + (caption?.across() ?: 0) / 2
                val points = listOf(point(main - delta, start), point(main - delta, lane), point(main + delta, lane), point(main + delta, start))
                drawing.drawRoute(r.edge, points, true, true)
                if (caption != null) captions += caption to point(main, lane)
                lane += 27 + (caption?.across() ?: 0) / 2
            }
        }
    }

    private fun drawLabels() = with(drawing) {
        for ((t, p) in captions) {
            marks += {
                drawRect(ink.paper, p - Offset(t.size.width / 2f + 2, t.size.height / 2f),
                    androidx.compose.ui.geometry.Size(t.size.width + 4f, t.size.height.toFloat()))
            }
            put(t, p.x, p.y)
        }
    }
}

private fun Drawing.drawVertex(v: Vertex) {
    if (v.shape == "start" || v.shape == "end") {
        marks += {
            if (v.shape == "end") drawCircle(ink.text, 10f, v.center, style = Stroke(1.5f))
            drawCircle(ink.text, if (v.shape == "end") 6f else 9f, v.center)
        }
    } else {
        box(v.center.x, v.center.y, v.width, v.height, v.shape)
        put(v.text, v.center.x, v.center.y)
    }
}

private fun Drawing.drawRoute(edge: Link, points: List<Offset>, first: Boolean, last: Boolean) {
    points.zipWithNext().forEachIndexed { j, (from, to) ->
        val tip = if (last && j == points.size - 2 && edge.arrow.endsWith(">") && !edge.arrow.endsWith("|>")) ">>" else ""
        line(from, to, edge.arrow.contains('.'), tip, if (edge.arrow == "==>") 3f else 1.5f)
        if (first && j == 0) marker(from, to, edge.arrow.substringBefore("--").substringBefore(".."))
        if (last && j == points.size - 2 && tip.isEmpty()) {
            marker(to, from, edge.arrow.substringAfter("--").substringAfter("..").reversed())
        }
    }
}

private fun Drawing.marker(at: Offset, toward: Offset, kind: String) {
    if (kind == "<") {
        line(toward, at, tip = ">>")
        return
    }
    val unit = (toward - at) / (toward - at).getDistance()
    val side = Offset(-unit.y, unit.x) * 5f
    val middle = at + unit * 6f
    when (kind) {
        "<|", ">|", "o", "*" -> {
            val diamond = kind.length == 1
            val center = if (diamond) middle else at + unit * 11f
            val p = Path().apply {
                moveTo(at.x, at.y)
                lineTo(center.x + side.x, center.y + side.y)
                if (diamond) lineTo(at.x + unit.x * 12, at.y + unit.y * 12)
                lineTo(center.x - side.x, center.y - side.y)
                close()
            }
            marks += {
                drawPath(p, if (kind == "*") ink.text else ink.paper)
                drawPath(p, ink.line, style = Stroke(1.5f))
            }
        }
        "||", "|o", "}o", "}|", "{o", "{|" -> {
            if (kind.first() == '|') line(middle - side, middle + side)
            else {
                line(at - side, middle)
                line(at + side, middle)
            }
            val outer = at + unit * 11f
            if (kind.last() == 'o') marks += {
                drawCircle(ink.paper, 3.5f, outer)
                drawCircle(ink.line, 3.5f, outer, style = Stroke(1.5f))
            } else line(outer - side, outer + side)
        }
    }
}
