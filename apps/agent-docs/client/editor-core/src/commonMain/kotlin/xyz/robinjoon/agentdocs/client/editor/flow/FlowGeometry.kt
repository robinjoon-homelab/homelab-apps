package xyz.robinjoon.agentdocs.client.editor.flow

import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject

data class FlowRect(val x: Int, val y: Int, val width: Int, val height: Int) {
    fun resized(dx: Int, dy: Int, horizontal: Int, vertical: Int): FlowRect {
        val w = (width + horizontal * dx).coerceIn(1, 16000)
        val h = (height + vertical * dy).coerceIn(1, 16000)
        return FlowRect(
            if (horizontal < 0) x + width - w else x,
            if (vertical < 0) y + height - h else y,
            w, h,
        )
    }
}

fun FlowLayer.freeRect(): FlowRect? {
    if (node.str("locked") == "true" || node.obj("position").str("mode") != "absolute") return null
    val size = node.obj("size")
    val position = node.obj("position")
    if (listOf("x", "y").any {
            val axis = position.obj(it)
            "start" !in axis || "end" in axis || size.obj(it).str("mode") != "fixed"
        }) return null
    return FlowRect(
        position.obj("x").num("start").roundToInt(), position.obj("y").num("start").roundToInt(),
        size.obj("x").num("px").roundToInt(), size.obj("y").num("px").roundToInt(),
    )
}

fun FlowScope.place(blocks: FlowBlocks, layer: FlowLayer, rect: FlowRect): FlowBlocks {
    val previous = layer.freeRect() ?: return blocks
    var next = blocks
    fun write(path: String, old: Int, new: Int) {
        if (new != old) next = editNode(next, layer.target, path, JsonPrimitive(new))
    }
    write("position.x.start", previous.x, rect.x)
    write("position.y.start", previous.y, rect.y)
    write("size.x.px", previous.width, rect.width)
    write("size.y.px", previous.height, rect.height)
    return next
}

fun FlowScope.align(blocks: FlowBlocks, layers: List<FlowLayer>, key: String): FlowBlocks {
    val bounds = layers.map { it.freeRect() ?: return blocks }
    if (bounds.size < 2) return blocks
    val left = bounds.minOf { it.x }
    val right = bounds.maxOf { it.x + it.width }
    val top = bounds.minOf { it.y }
    val bottom = bounds.maxOf { it.y + it.height }
    return layers.zip(bounds).fold(blocks) { next, (layer, box) ->
        val rect = when (key) {
            "left" -> box.copy(x = left)
            "right" -> box.copy(x = right - box.width)
            "top" -> box.copy(y = top)
            "bottom" -> box.copy(y = bottom - box.height)
            "centerX" -> box.copy(x = (left + right - box.width) / 2)
            "centerY" -> box.copy(y = (top + bottom - box.height) / 2)
            else -> box
        }
        place(next, layer, rect)
    }
}

fun FlowRect.snapped(dx: Float, dy: Float, others: List<FlowRect>, frame: FlowFrame, alt: Boolean): FlowRect {
    fun axis(at: Float, size: Int, limit: Int, anchors: List<Pair<Int, Int>>): Int {
        if (alt) return at.roundToInt()
        val origin = (at / 4f).roundToInt() * 4
        val targets = listOf(0f, limit / 2f, limit.toFloat()) + anchors.flatMap { (start, length) ->
            listOf(start.toFloat(), start + length / 2f, (start + length).toFloat())
        }
        val offsets = listOf(0f, size / 2f, size.toFloat())
        val adjustment = targets.flatMap { point -> offsets.map { point - origin - it } }
            .minByOrNull { kotlin.math.abs(it) }?.takeIf { kotlin.math.abs(it) <= 4 } ?: 0f
        return (origin + adjustment).roundToInt()
    }
    return copy(
        x = axis(x + dx, width, frame.width, others.map { it.x to it.width }).coerceIn(0, maxOf(0, frame.width - width)),
        y = axis(y + dy, height, frame.height, others.map { it.y to it.height }).coerceIn(0, 10000),
    )
}

data class AxisPlacement(val start: Float, val size: Float?)

fun JsonObject.placement(parent: Float): AxisPlacement {
    val scale = obj("scale")
    val reference = scale.num("parentExtent")
    val start = num("start", -num("end", -num("center")))
    if (!parent.isFinite()) return AxisPlacement(start, null)
    if (reference > 0 && "start" in scale && "extent" in scale) {
        val ratio = parent / reference
        return AxisPlacement(scale.num("start") * ratio, (scale.num("extent") * ratio).coerceIn(0f, 16000f))
    }
    return AxisPlacement(start, if ("start" in this && "end" in this) (parent - start - num("end")).coerceAtLeast(0f) else null)
}
