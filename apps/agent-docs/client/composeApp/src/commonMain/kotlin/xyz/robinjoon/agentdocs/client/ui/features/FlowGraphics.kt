package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.*
import kotlin.math.*
import kotlinx.serialization.json.JsonArray
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import xyz.robinjoon.agentdocs.client.editor.flow.*

private val glyphs = mapOf(
    "flow" to "M4 6.5v5h5.5 M1.5 2.5h5v4h-5z M9.5 9.5h5v4h-5z",
    "comment" to "M2.5 3.5h11V11H7l-3 2.5V11H2.5z",
    "left" to "M10 4L6 8l4 4",
    "right" to "M6 4l4 4-4 4",
    "panel" to "M10 2.5v11 M1.5 2.5h13v11h-13z",
    "plus" to "M8 3v10M3 8h10",
    "eye" to "M1.5 8s2.5-4.5 6.5-4.5S14.5 8 14.5 8 12 12.5 8 12.5 1.5 8 1.5 8z M6 8a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
    "edit" to "M10.5 2.5l3 3L6 13H3v-3z",
    "menu" to "M2.5 4.5h11M2.5 8h11M2.5 11.5h11",
    "search" to "M10.5 10.5L14 14 M2.5 7a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0",
    "image" to "M2 12l4-4 3 3 2-2 3 3 M1.5 2.5h13v11h-13z M4.3 6a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0",
    "info" to "M8 7v5M8 4h.01",
    "chevron-down" to "M4 6l4 4 4-4",
)

@Composable
internal fun FlowGlyph(name: String, color: Color, description: String? = null) {
    val vector = remember(name) {
        ImageVector.Builder(name, 16.dp, 16.dp, 16f, 16f).addPath(
            pathData = addPathNodes(glyphs[name] ?: "M8 1L15 8 8 15 1 8z"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = when (name) { "comment" -> 2f; "info" -> 2.4f; else -> 1.6f },
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
    Icon(vector, description, Modifier.size(16.dp), tint = color)
}

private fun Path.connect(from: JsonObject, to: JsonObject, out: JsonObject, into: JsonObject) {
    val x = to.num("x")
    val y = to.num("y")
    if (out.isEmpty() && into.isEmpty()) lineTo(x, y)
    else cubicTo(from.num("x") + out.num("x"), from.num("y") + out.num("y"),
        x + into.num("x"), y + into.num("y"), x, y)
}

private fun outline(node: JsonObject) = Path().apply {
    if (node.str("fillRule") == "evenodd") fillType = PathFillType.EvenOdd
    node.rows("contours").forEach { contour ->
        val points = contour.rows("vertices")
        val first = points.firstOrNull() ?: return@forEach
        moveTo(first.num("x"), first.num("y"))
        points.zipWithNext().forEach { (a, b) -> connect(a, b, a.obj("out"), b.obj("in")) }
        if (contour.str("closed") == "true") {
            val last = points.last()
            connect(last, first, last.obj("out"), first.obj("in"))
            close()
        }
    }
    val network = node.obj("network")
    val vertices = network.rows("vertices").associateBy { it.flowId }
    network.rows("segments").forEach { segment ->
        val a = vertices[segment.str("from")] ?: return@forEach
        val b = vertices[segment.str("to")] ?: return@forEach
        moveTo(a.num("x"), a.num("y"))
        connect(a, b, segment.obj("out"), segment.obj("in"))
    }
}

private fun primitive(geometry: JsonObject): Path = Path().apply {
    val center = geometry.obj("center")
    val radii = geometry.obj("radii")
    val cx = center.num("x", 50f)
    val cy = center.num("y", 50f)
    val rx = radii.num("x", 50f)
    val ry = radii.num("y", 50f)
    val bounds = Rect(cx - rx, cy - ry, cx + rx, cy + ry)
    when (geometry.kind) {
        "ellipse" -> addOval(bounds)
        "arc" -> {
            val start = geometry.num("startAngle")
            val sweep = geometry.num("sweepAngle")
            arcTo(bounds, start, sweep, true)
            if (geometry.str("closure") == "sector") {
                val ratio = geometry.num("innerRatio")
                if (ratio > 0f) arcTo(Rect(cx - rx * ratio, cy - ry * ratio, cx + rx * ratio, cy + ry * ratio), start + sweep, -sweep, false)
                else lineTo(cx, cy)
            }
            if (geometry.str("closure") != "open") close()
        }
        "line" -> {
            val from = geometry.obj("from")
            val to = geometry.obj("to")
            moveTo(from.num("x"), from.num("y"))
            lineTo(to.num("x"), to.num("y"))
        }
        "polygon", "star" -> {
            val star = geometry.kind == "star"
            val count = geometry.num(if (star) "points" else "sides", 5f).toInt().coerceIn(3, 1024) * if (star) 2 else 1
            repeat(count) { index ->
                val angle = (index * 2 * PI / count + (geometry.num("rotation") - 90) * PI / 180).toFloat()
                val ratio = if (star && index % 2 == 1) geometry.num("innerRatio", .5f) else 1f
                val x = cx + rx * cos(angle) * ratio
                val y = cy + ry * sin(angle) * ratio
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        else -> {
            val origin = geometry.obj("origin")
            val x = origin.num("x")
            val y = origin.num("y")
            fun corner(key: String): CornerRadius {
                val radius = geometry.obj("corners").obj(key)
                return CornerRadius(radius.num("x"), radius.num("y"))
            }
            addRoundRect(RoundRect(x, y, x + geometry.num("width", 100f), y + geometry.num("height", 100f),
                corner("topLeft"), corner("topRight"), corner("bottomRight"), corner("bottomLeft")))
        }
    }
}

private fun regions(network: JsonObject): List<Pair<Path, JsonObject>> {
    val vertices = network.rows("vertices").associateBy { it.flowId }
    val segments = network.rows("segments").associateBy { it.flowId }
    return network.rows("regions").map { region ->
        val path = Path()
        if (region.str("fillRule") == "evenodd") path.fillType = PathFillType.EvenOdd
        for (loop in (region["loops"] as? JsonArray).orEmpty()) {
            var first = true
            for (step in (loop as? JsonArray).orEmpty().filterIsInstance<JsonObject>()) {
                val edge = segments[step.str("segment")] ?: continue
                val reverse = step.str("reverse") == "true"
                val from = vertices[edge.str(if (reverse) "to" else "from")] ?: continue
                val to = vertices[edge.str(if (reverse) "from" else "to")] ?: continue
                if (first) path.moveTo(from.num("x"), from.num("y"))
                path.connect(from, to, edge.obj(if (reverse) "in" else "out"), edge.obj(if (reverse) "out" else "in"))
                first = false
            }
            path.close()
        }
        path to region
    }
}

@Composable
internal fun FlowVector(node: JsonObject, fill: Color, ink: Color) {
    val geometry = node.obj("geometry")
    val path = remember(node) { if (node.kind == "shape") primitive(geometry) else outline(node) }
    val areas = remember(node) { regions(node.obj("network")) }
    val box = node.obj("viewBox")
    val bounds = path.getBounds()
    val strokes = node.obj("style").rows("strokes").filter { it.str("visible") != "false" }
    val open = geometry.kind == "line" || geometry.kind == "arc" && geometry.str("closure") == "open"
    Canvas(Modifier.fillMaxSize()) {
        val w = box.num("width", bounds.width).coerceAtLeast(.001f)
        val h = box.num("height", bounds.height).coerceAtLeast(.001f)
        val scaleX = size.width / w
        val scaleY = size.height / h
        val fixed = when (box.str("fit")) {
            "cover" -> maxOf(scaleX, scaleY)
            "contain" -> minOf(scaleX, scaleY)
            else -> null
        }
        val sx = fixed ?: scaleX
        val sy = fixed ?: scaleY
        withTransform({
            translate((size.width - w * sx) / 2, (size.height - h * sy) / 2)
            scale(sx, sy, Offset.Zero)
            translate(-box.num("x", bounds.left), -box.num("y", bounds.top))
        }) {
            if (areas.isEmpty() && !open && fill != Color.Transparent) drawPath(path, fill)
            for ((area, region) in areas) {
                val color = region.rows("fills").firstOrNull()?.str("color")
                if (color != null || "fills" !in region) drawPath(area, paint(color.orEmpty(), fill))
            }
            if (strokes.isEmpty() && (open || fill == Color.Transparent && areas.isEmpty())) {
                drawPath(path, if (open) fill else ink, style = Stroke(if (open) 2f else 1f))
            }
            for (stroke in strokes) {
                val color = stroke.obj("paint").str("color", stroke.str("color"))
                val cap = when (stroke.str("cap")) { "round" -> StrokeCap.Round; "square" -> StrokeCap.Square; else -> StrokeCap.Butt }
                drawPath(path, paint(color, ink), alpha = stroke.num("opacity", 1f).coerceIn(0f, 1f),
                    style = Stroke(width = stroke.num("width", 1f), cap = cap))
            }
        }
    }
}
