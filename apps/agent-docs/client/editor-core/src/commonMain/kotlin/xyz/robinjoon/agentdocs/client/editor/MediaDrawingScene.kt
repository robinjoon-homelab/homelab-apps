package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.*
import kotlin.math.*

data class InkPoint(val x: Float, val y: Float)
data class InkStroke(val points: List<InkPoint>, val color: String) {
    init {
        require(points.isNotEmpty() && points.all { it.x.isFinite() && it.y.isFinite() })
        require(Regex("#[0-9a-fA-F]{6}").matches(color))
    }

    fun element(origin: InkPoint, id: String): JsonObject = buildJsonObject {
        val start = points.first()
        put("id", id)
        put("type", "freedraw")
        put("x", origin.x + start.x)
        put("y", origin.y + start.y)
        put("width", points.maxOf { it.x } - points.minOf { it.x })
        put("height", points.maxOf { it.y } - points.minOf { it.y })
        put("angle", 0)
        put("strokeColor", color)
        put("backgroundColor", "transparent")
        put("fillStyle", "solid")
        put("strokeWidth", 2)
        put("strokeStyle", "solid")
        put("roughness", 0)
        put("opacity", 100)
        put("groupIds", JsonArray(emptyList()))
        put("seed", id.hashCode())
        put("version", 1)
        put("versionNonce", id.hashCode())
        put("isDeleted", false)
        put("locked", false)
        put("simulatePressure", true)
        put("pressures", JsonArray(emptyList()))
        put("points", buildJsonArray {
            points.forEach { point ->
                add(buildJsonArray { add(point.x - start.x); add(point.y - start.y) })
            }
        })
    }
}

private const val EMPTY_SCENE = """{"type":"excalidraw","version":2,"elements":[],"appState":{"viewBackgroundColor":"#ffffff"},"files":{}}"""

data class MediaPen(val color: String = "#1e1e1e", val fill: String = "transparent", val thickness: Int = 2, val font: Int = 20) {
    init {
        require(color.matches(Regex("#[a-fA-F0-9]{6}")) && (fill == "transparent" || fill.matches(Regex("#[a-fA-F0-9]{6}"))))
        require(thickness in 1..32 && font in 8..200)
    }
}

data class MediaBounds(val x: Float, val y: Float, val width: Float, val height: Float) {
    val end get() = InkPoint(x + width, y + height)
    val center get() = InkPoint(x + width / 2, y + height / 2)
    fun contains(p: InkPoint, margin: Float) = p.x in x-margin..end.x+margin && p.y in y-margin..end.y+margin
}

data class MediaViewport(val scale: Float = 1f, val dx: Float = 0f, val dy: Float = 0f) {
    fun screen(p: InkPoint) = InkPoint(p.x * scale + dx, p.y * scale + dy)
    fun scene(p: InkPoint) = InkPoint((p.x - dx) / scale, (p.y - dy) / scale)
    fun zoom(factor: Float, at: InkPoint): MediaViewport {
        val fixed = scene(at)
        val next = (scale * factor).coerceIn(0.001f, 16f)
        return MediaViewport(next, at.x - next * fixed.x, at.y - next * fixed.y)
    }
}

internal fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonObject.num(key: String, fallback: Float = 0f) =
    str(key).toFloatOrNull()?.takeIf { it.isFinite() } ?: fallback

internal fun InkPoint.turn(center: InkPoint, angle: Float): InkPoint {
    val u = x - center.x
    val v = y - center.y
    return InkPoint(center.x + u*cos(angle) - v*sin(angle), center.y + u*sin(angle) + v*cos(angle))
}

private val paths = setOf("line", "arrow", "freedraw")
private val tools = paths + setOf("rectangle", "ellipse", "diamond", "text")

class MediaFigure(val raw: JsonObject) {
    val id = raw.str("id")
    val kind = raw.str("type")
    val editable = kind in tools && raw["locked"] != JsonPrimitive(true)
    val angle = raw.num("angle")
    val origin = InkPoint(raw.num("x"), raw.num("y"))
    val points = if (kind in paths) (raw["points"] as? JsonArray).orEmpty().mapNotNull {
        val pair = it as? JsonArray ?: return@mapNotNull null
        if (pair.size < 2) return@mapNotNull null
        InkPoint(origin.x + pair[0].jsonPrimitive.float, origin.y + pair[1].jsonPrimitive.float)
    } else emptyList()
    val box = if (points.isEmpty()) MediaBounds(origin.x, origin.y, raw.num("width").coerceAtLeast(0f), raw.num("height").coerceAtLeast(0f))
        else boundsOf(points)
    val bounds = if (angle == 0f) box else boundsOf(listOf(
        InkPoint(box.x, box.y), box.end, InkPoint(box.x, box.end.y), InkPoint(box.end.x, box.y),
    ).map { it.turn(box.center, angle) })
    val text = raw.str("text")

    fun hit(p: InkPoint, tolerance: Float): Boolean {
        val q = p.turn(box.center, -angle)
        if (!box.contains(q, tolerance)) return false
        if (points.size < 2) return true
        return (1 until points.size).any { i ->
            val a = points[i - 1]
            val b = points[i]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val t = (((q.x-a.x)*dx + (q.y-a.y)*dy) / max(0.00001f, dx*dx+dy*dy)).coerceIn(0f,1f)
            hypot(q.x-a.x-t*dx, q.y-a.y-t*dy) <= tolerance + raw.num("strokeWidth", 2f)/2
        }
    }
}

private fun boundsOf(points: List<InkPoint>): MediaBounds {
    val x = points.minOf { it.x }
    val y = points.minOf { it.y }
    return MediaBounds(x, y, points.maxOf { it.x } - x, points.maxOf { it.y } - y)
}

// 편집 좌표와 저장 좌표를 동일하게 유지한다. 화면 확대와 SVG viewBox는 내보내는 장면을 바꾸지 않는다.
class MediaDrawingScene private constructor(internal val scene: JsonObject, internal val elements: List<JsonObject>) {
    private constructor(root: JsonObject) : this(root, root.getValue("elements").jsonArray.map { it.jsonObject })
    constructor(source: String = EMPTY_SCENE) : this(Json.parseToJsonElement(source).jsonObject)

    init {
        require(scene.str("type") == "excalidraw")
        require(elements.all { it.str("id").isNotBlank() } && elements.distinctBy { it.str("id") }.size == elements.size)
    }

    val figures = elements.filterNot { it["isDeleted"] == JsonPrimitive(true) }.map(::MediaFigure)
    val frame = if (figures.isEmpty()) MediaBounds(0f, 0f, 960f, 540f) else {
        val bounds = boundsOf(figures.flatMap { listOf(InkPoint(it.bounds.x, it.bounds.y), it.bounds.end) })
        MediaBounds(bounds.x-20, bounds.y-20, bounds.width+40, bounds.height+40)
    }

    fun source() = JsonObject(scene + ("elements" to JsonArray(elements))).toString()
    fun picture() = renderMediaSvg()
    fun hit(p: InkPoint, tolerance: Float) = figures.lastOrNull { it.editable && it.hit(p, tolerance) }
    fun figure(id: String?) = figures.find { it.id == id }

    fun add(kind: String, points: List<InkPoint>, pen: MediaPen = MediaPen(), label: String = ""): MediaDrawingScene {
        require(kind in tools && points.isNotEmpty())
        require(kind != "text" || label.isNotBlank())
        val id = IdSource().next(elements.mapTo(mutableSetOf()) { it.str("id") })
        val stroke = InkStroke(points, pen.color).element(InkPoint(0f, 0f), id)
        val box = boundsOf(points)
        val element = buildJsonObject {
            for ((key, value) in stroke) {
                if (key == "points" && kind !in paths) continue
                if (key in setOf("pressures","simulatePressure") && kind != "freedraw") continue
                put(key, value)
            }
            put("type", kind)
            put("strokeWidth", pen.thickness)
            if (kind !in paths) {
                put("x", box.x)
                put("y", box.y)
                put("width", max(1f, box.width))
                put("height", max(1f, box.height))
                put("backgroundColor", pen.fill)
            }
            if (kind == "arrow") put("endArrowhead", "arrow")
            if (kind == "text") {
                put("fontFamily", 2)
                put("lineHeight", 1.25)
                put("textAlign", "left")
                put("verticalAlign", "top")
                put("autoResize", true)
                textFields(label, pen.font)
            }
        }
        return MediaDrawingScene(scene, elements + element)
    }

    private fun change(id: String, edit: JsonObjectBuilder.(MediaFigure) -> Unit): MediaDrawingScene {
        val item = figure(id)?.takeIf { it.editable } ?: return this
        val next = buildJsonObject {
            item.raw.forEach { (k,v) -> put(k,v) }
            edit(item)
            put("version", item.raw.num("version", 1f).toInt()+1)
            put("versionNonce", kotlin.random.Random.nextInt(1, Int.MAX_VALUE))
        }
        return MediaDrawingScene(scene, elements.map { if (it.str("id") == id) next else it })
    }

    fun move(id: String, dx: Float, dy: Float) = change(id) {
        require(dx.isFinite() && dy.isFinite())
        put("x", it.origin.x + dx)
        put("y", it.origin.y + dy)
    }

    fun resize(id: String, width: Float, height: Float) = change(id) { item ->
        require(width.isFinite() && height.isFinite())
        val box = item.box
        val sx = if (box.width == 0f) 1f else max(1f, width)/box.width
        val sy = if (box.height == 0f) 1f else max(1f, height)/box.height
        val w = box.width*sx
        val h = box.height*sy
        val oldCorner = InkPoint(box.x, box.y).turn(box.center, item.angle)
        val newCorner = InkPoint(box.x, box.y).turn(InkPoint(box.x+w/2,box.y+h/2), item.angle)
        put("x", box.x + (item.origin.x-box.x)*sx + oldCorner.x-newCorner.x)
        put("y", box.y + (item.origin.y-box.y)*sy + oldCorner.y-newCorner.y)
        put("width", w)
        put("height", h)
        if (item.points.isNotEmpty()) put("points", buildJsonArray {
            for (point in item.points) add(buildJsonArray {
                add((point.x-item.origin.x)*sx)
                add((point.y-item.origin.y)*sy)
            })
        })
        if (item.kind == "text") {
            put("fontSize", (item.raw.num("fontSize",20f)*sy).coerceIn(1f,1000f))
            put("autoResize", false)
        }
    }

    fun delete(id: String) = change(id) { put("isDeleted", true) }

    fun style(id: String, pen: MediaPen) = change(id) {
        put("strokeColor", pen.color)
        put("strokeWidth", pen.thickness)
        put("backgroundColor", pen.fill)
        put("fillStyle", "solid")
        if (it.kind == "text") textFields(it.text, pen.font)
    }

    fun rename(id: String, label: String) = change(id) {
        require(it.kind == "text" && label.isNotBlank())
        textFields(label, it.raw.num("fontSize",20f).toInt())
    }
}

private fun JsonObjectBuilder.textFields(label: String, size: Int) {
    put("text", label)
    put("originalText", label)
    put("fontSize", size)
    put("height", label.lines().size * size * 1.25f)
    put("width", label.lines().maxOf { line -> line.sumOf { if (it.code > 255) 1.0 else 0.62 } } * size)
}

class MediaHistory(initial: MediaDrawingScene) {
    private val entries = mutableListOf(initial)
    private var index = 0
    private val start = initial
    val current get() = entries[index]
    val dirty get() = current !== start
    val canUndo get() = index > 0
    val canRedo get() = index < entries.lastIndex

    fun commit(next: MediaDrawingScene) {
        if (next === current) return
        entries.subList(index+1, entries.size).clear()
        entries.add(next)
        if (entries.size > 101) entries.removeAt(0)
        index = entries.lastIndex
    }

    fun undo() { if (canUndo) index-- }
    fun redo() { if (canRedo) index++ }
}
