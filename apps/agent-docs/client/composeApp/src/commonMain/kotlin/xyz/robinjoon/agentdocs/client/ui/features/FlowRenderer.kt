package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*
import xyz.robinjoon.agentdocs.client.ui.common.decodeMedia

internal fun paint(raw: String, fallback: Color): Color {
    val hex = raw.removePrefix("#")
    return when (hex.length) {
        3 -> paint(hex.map { "$it$it" }.joinToString(""), fallback)
        6 -> hex.toLongOrNull(16)?.let { Color(it or 0xff000000L) } ?: fallback
        8 -> (hex.takeLast(2) + hex.take(6)).toLongOrNull(16)?.let { Color(it) } ?: fallback
        else -> fallback
    }
}

private fun JsonObject.spacing() = PaddingValues(
    num("left").coerceAtLeast(0f).dp, num("top").coerceAtLeast(0f).dp,
    num("right").coerceAtLeast(0f).dp, num("bottom").coerceAtLeast(0f).dp,
)

private fun Modifier.dimensions(node: JsonObject, weighted: String): Modifier {
    var result = this
    val padding = node.obj("layout").obj("padding")
    val contentBox = node.str("boxSizing") == "content-box"
    for (axis in listOf("x", "y")) {
        if (axis in weighted) continue
        val size = node.obj("size").obj(axis)
        val fraction = (size.num("percent", 100f) / 100).coerceIn(0f, 1f)
        val extra = when {
            !contentBox -> 0f
            axis == "x" -> padding.num("left") + padding.num("right")
            else -> padding.num("top") + padding.num("bottom")
        }
        val minimum = size.num("min").coerceIn(0f, 16000f)
        val maximum = size.num("max", 16000f).coerceIn(minimum, 16000f)
        if ("min" in size || "max" in size) result = if (axis == "x") result.widthIn(minimum.dp, maximum.dp)
            else result.heightIn(minimum.dp, maximum.dp)
        val fixed = (size.num("px") + extra).coerceIn(minimum, maximum).dp
        result = when (size.str("mode")) {
            "fixed" -> if (axis == "x") result.width(fixed) else result.height(fixed)
            "fill", "percent" -> if (axis == "x") result.fillMaxWidth(fraction) else result.fillMaxHeight(fraction)
            else -> result
        }
    }
    val ratio = node.num("aspectRatio")
    return if (ratio > 0f) result.aspectRatio(ratio) else result
}

internal class FlowRenderer(
    private val session: FlowSession,
    marks: Map<JsonObject, JsonObject>,
    private val numbers: Boolean,
    private val theme: String,
) {
    private val indices = marks.keys.withIndex().associate { it.value to it.index + 1 }
    private val action = if (theme == "minimal") Color(0xff2445df) else Color(0xff006358)
    private val ink = if (theme == "minimal") Color(0xff10182d) else Color(0xff192424)
    private val edge = if (theme == "minimal") Color(0xff707d9b) else Color(0xff7b8783)

    @Composable
    fun Layer(layer: FlowLayer, modifier: Modifier, root: Boolean = false, weighted: String = "") {
        val node = layer.node
        val style = node.obj("style")
        val radius = style.obj("radius").num("topLeft", style.num("radius")).coerceAtLeast(0f)
        val shape = RoundedCornerShape(radius.dp)
        val border = style.obj("border").obj("top")
        val stroke = border.num("width")
        val color = style.rows("fills").firstOrNull()?.str("color").orEmpty()
        val fill = paint(style.str("fill", color), Color.Transparent)
        val text = style.obj("text")
        val fontSize = text.num("size", 14f).coerceIn(1f, 512f)
        val base = LocalTextStyle.current
        val type = base.copy(
            color = paint(text.rows("fills").firstOrNull()?.str("color") ?: text.str("color"), if (root) ink else base.color),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            fontStyle = if (text.str("italic") == "true") FontStyle.Italic else base.fontStyle,
            letterSpacing = if ("letterSpacing" in text) text.num("letterSpacing").sp else base.letterSpacing,
            textDecoration = when {
                text.str("underline") == "true" -> TextDecoration.Underline
                text.str("strike") == "true" -> TextDecoration.LineThrough
                else -> base.textDecoration
            },
            fontSize = if ("size" in text || root) fontSize.sp else base.fontSize,
            lineHeight = if ("size" in text || "lineHeight" in text || root)
                text.num("lineHeight", fontSize * text.obj("lineHeight").num("multiple", 1.4f)).coerceAtLeast(1f).sp else base.lineHeight,
            fontWeight = if ("weight" in text) FontWeight(text.num("weight").toInt().coerceIn(1, 1000)) else base.fontWeight,
            fontFamily = if (text.str("family") == "mono") FontFamily.Monospace else base.fontFamily,
            textAlign = when (text.str("align")) {
                "center" -> TextAlign.Center
                "right", "end" -> TextAlign.End
                else -> base.textAlign
            },
        )
        val layout = node.obj("layout")
        val transform = style.obj("transform")
        val opacity = style.num("opacity", 1f).coerceIn(0f, 1f)
        val graph = if (transform.isNotEmpty() || opacity < 1f || node.kind in setOf("mask", "boolean")) Modifier.graphicsLayer {
            if (node.kind == "mask" || node.kind == "boolean") compositingStrategy = CompositingStrategy.Offscreen
            alpha = opacity
            translationX = transform.num("translateX").dp.toPx()
            translationY = transform.num("translateY").dp.toPx()
            scaleX = transform.num("scale", 1f)
            scaleY = scaleX
            rotationZ = transform.num("rotate")
        } else Modifier
        val clip = radius > 0f || node.str("clipContent") == "true" || style.obj("overflow").str("x") == "hidden"
        val box = graph.then(if (clip) Modifier.clip(shape) else Modifier)
            .background(if (node.kind in listOf("shape", "vector", "boolean")) Color.Transparent else fill, shape)
            .then(if (stroke > 0f && style.obj("border").size == 4) Modifier.border(stroke.dp, paint(border.str("color"), edge), shape)
                else Modifier.edgeLines(style.obj("border")))
            .then(if (style.obj("overflow").str("y") in setOf("auto", "scroll") &&
                (root || node.obj("size").obj("y").str("mode") == "fixed") &&
                layer.children.none { it.node.obj("position").str("mode") == "absolute" }) {
                Modifier.verticalScroll(rememberScrollState())
            } else Modifier)
            .padding(layout.obj("padding").spacing())
        val content: @Composable () -> Unit = {
            CompositionLocalProvider(LocalTextStyle provides type) {
                Box(box, propagateMinConstraints = true) {
                    when {
                        "library" in node -> Library(layer)
                        node.kind == "text" -> Text(designText(node), style = type)
                        node.kind == "image" -> Picture(node)
                        node.kind == "shape" -> FlowVector(node, if (fill == Color.Transparent) action else fill, action)
                        node.kind == "icon" && "svgAsset" in node.obj("icon") -> Picture(node.field("asset", node.obj("icon").str("svgAsset")))
                        node.kind == "icon" -> FlowGlyph(node.obj("icon").str("builtin"), paint(node.str("ink"), type.color))
                        node.kind == "unresolved" -> Text("부품 없음 · " + layer.title, color = Color.Gray)
                        node.kind == "vector" -> FlowVector(node, fill, type.color)
                        node.kind == "mask" -> {
                            Children(layer)
                            layer.mask?.let { mask ->
                                Box(Modifier.matchParentSize().graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                    blendMode = BlendMode.DstIn
                                    if (node.str("mode") == "luminance") colorFilter = luminanceMask
                                }) { Silhouette(mask, node.str("mode") == "outline") }
                            }
                        }
                        node.kind == "boolean" -> {
                            layer.children.forEachIndexed { index, child ->
                                Box(Modifier.matchParentSize().graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                    blendMode = if (index == 0) BlendMode.SrcOver else when (node.str("operation")) {
                                        "intersect" -> BlendMode.DstIn
                                        "subtract", "difference" -> BlendMode.DstOut
                                        "xor" -> BlendMode.Xor
                                        else -> BlendMode.SrcOver
                                    }
                                }) { Silhouette(child, true) }
                            }
                            Box(Modifier.matchParentSize().graphicsLayer { blendMode = BlendMode.SrcIn }
                                .background(if (fill == Color.Transparent) ink else fill))
                        }
                        else -> Children(layer)
                    }
                }
            }
        }
        if (root) Box(modifier, propagateMinConstraints = true) { content() }
        else FlowHit(session, layer, modifier.padding(node.obj("margin").spacing()).dimensions(node, weighted),
            indices[layer.target], numbers, content)
    }

    @Composable
    private fun Silhouette(layer: FlowLayer, outline: Boolean) {
        val position = layer.node.obj("position")
        val offset = Modifier.offset(position.obj("x").num("start").dp, position.obj("y").num("start").dp)
        val frame = offset.dimensions(layer.node, "")
        when {
            outline && layer.node.kind == "shape" -> Box(frame) { FlowVector(layer.node, Color.White, Color.White) }
            outline && layer.node.kind == "vector" -> Box(frame) { FlowVector(layer.node, Color.White, Color.White) }
            else -> Layer(layer, frame, root = true)
        }
    }

    @Composable
    private fun Children(layer: FlowLayer) {
        val raw = layer.node.obj("layout")
        val lib = layer.node.obj("library")
        val props = lib.obj("props")
        val layout = if (raw.size <= 1 && raw.str("mode", "column") == "column" && lib.str("component").startsWith("hl-")) {
            buildJsonObject {
                val mode = when (lib.str("component")) {
                    "hl-grid" -> "grid"
                    "hl-cluster" -> "row"
                    else -> props.str("direction", "column")
                }
                put("mode", mode)
                put("columns", props.num("columns", 2f))
                put("align", props.str("align"))
                put("gap", props.num("gap", 12f))
                put("wrap", lib.str("component") == "hl-cluster" || props.str("wrap") == "true")
            }
        } else raw
        val gap = layout.num("gap").coerceAtLeast(0f).dp
        val align = layout.str("align")
        val (absolute, normal) = layer.children.partition { it.node.obj("position").str("mode") == "absolute" }
        val row = layout.str("mode") == "row" || layer.node.obj("library").str("component") == "hl-cluster"
        when {
            row && layout.str("wrap") == "true" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap)) { normal.forEach { Layer(it, Modifier) } }
            row -> Row(horizontalArrangement = when (layout.str("justify")) {
                "space-between" -> Arrangement.SpaceBetween
                "space-around" -> Arrangement.SpaceAround
                "space-evenly" -> Arrangement.SpaceEvenly
                "center" -> Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
                "end" -> Arrangement.spacedBy(gap, Alignment.End)
                else -> Arrangement.spacedBy(gap)
            },
                verticalAlignment = when (align) {
                    "center" -> Alignment.CenterVertically
                    "end" -> Alignment.Bottom
                    else -> Alignment.Top
                }) {
                normal.forEach {
                    val fill = it.node.obj("size").obj("x").str("mode") == "fill"
                    val weight = it.node.obj("flexItem").num("grow", if (fill) 1f else 0f)
                    val base = if (weight > 0f) Modifier.weight(weight) else Modifier
                    val child = when (it.node.str("alignSelf", align)) {
                        "center" -> base.align(Alignment.CenterVertically)
                        "end" -> base.align(Alignment.Bottom)
                        "stretch" -> if ("y" !in it.node.obj("size")) base.fillMaxHeight() else base
                        else -> base
                    }
                    Layer(it, child, weighted = if (weight > 0f) "x" else "")
                }
            }
            layout.str("mode") == "grid" || layer.node.obj("library").str("component") == "hl-grid" -> {
                val columns = layout.num("columns", layout.rows("columns").size.takeIf { it > 0 }?.toFloat() ?: 2f).toInt().coerceIn(1, 64)
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    normal.chunked(columns).forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            line.forEach { Layer(it, Modifier.weight(1f), weighted = "x") }
                            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            layout.str("mode") == "column" -> Column(verticalArrangement = when (layout.str("justify")) {
                "space-between" -> Arrangement.SpaceBetween
                "space-around" -> Arrangement.SpaceAround
                "space-evenly" -> Arrangement.SpaceEvenly
                "center" -> Arrangement.spacedBy(gap, Alignment.CenterVertically)
                "end" -> Arrangement.spacedBy(gap, Alignment.Bottom)
                else -> Arrangement.spacedBy(gap)
            },
                horizontalAlignment = when (align) {
                    "center" -> Alignment.CenterHorizontally
                    "end" -> Alignment.End
                    else -> Alignment.Start
                }) {
                normal.forEach {
                    val fill = it.node.obj("size").obj("y").str("mode") == "fill"
                    val weight = it.node.obj("flexItem").num("grow", if (fill) 1f else 0f)
                    val base = if (weight > 0f) Modifier.weight(weight) else Modifier
                    val child = when (it.node.str("alignSelf", align)) {
                        "center" -> base.align(Alignment.CenterHorizontally)
                        "end" -> base.align(Alignment.End)
                        "stretch" -> if ("x" !in it.node.obj("size")) base.fillMaxWidth() else base
                        else -> base
                    }
                    Layer(it, child, weighted = if (weight > 0f) "y" else "")
                }
            }
            else -> normal.forEach { Layer(it, Modifier) }
        }
        absolute.forEach { child ->
            val position = child.node.obj("position")
            val x = position.obj("x")
            val y = position.obj("y")
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val horizontal = if ("end" in x && "start" !in x) Alignment.End else if ("center" in x) Alignment.CenterHorizontally else Alignment.Start
                val vertical = if ("end" in y && "start" !in y) Alignment.Bottom else if ("center" in y) Alignment.CenterVertically else Alignment.Top
                val dx = x.placement(maxWidth.value)
                val dy = y.placement(maxHeight.value)
                var placement = Modifier.offset(dx.start.dp, dy.start.dp)
                dx.size?.let { placement = placement.width(it.dp) }
                dy.size?.let { placement = placement.height(it.dp) }
                val pinned = (if (dx.size != null) "x" else "") + (if (dy.size != null) "y" else "")
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(0.dp, vertical), horizontalAlignment = horizontal) {
                    Layer(child, placement, weighted = pinned)
                }
            }
        }
    }

    @Composable
    private fun Library(layer: FlowLayer) {
        val lib = layer.node.obj("library")
        val props = lib.obj("props")
        val key = lib.str("component")
        val caption = lib.str("text", props.str("value", props.str("placeholder", props.str("label"))))
        val userInput = key in listOf("wa-input", "wa-textarea")
        val strong = key == "wa-button" && props.str("appearance", "accent") in listOf("accent", "filled")
        val shape = RoundedCornerShape(if (key == "wa-badge" || props.str("pill") == "true") 50.dp else if (theme == "minimal") 3.dp else 8.dp)
        val color = when (props.str("variant")) {
            "danger" -> Color(0xffb13521)
            "warning" -> Color(0xff8a4e00)
            "success" -> Color(0xff226444)
            else -> action
        }
        if (userInput) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (props.str("label").isNotBlank()) Text(props.str("label"), fontSize = 13.sp, color = ink)
                Box(Modifier.fillMaxWidth().weight(1f).border(1.dp, edge, shape).padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = if (key == "wa-input") Alignment.CenterStart else Alignment.TopStart) {
                    Text(props.str("value").ifEmpty { props.str("placeholder") }, color = if (props.str("value").isEmpty()) edge else ink)
                }
                if (props.str("hint").isNotBlank()) Text(props.str("hint"), fontSize = 12.sp, color = edge)
            }
            return
        }
        val surface = when {
            strong -> color
            key == "wa-callout" || key == "wa-badge" -> color.copy(alpha = .12f)
            else -> Color.Transparent
        }
        val framed = key in listOf("wa-button", "wa-input", "wa-textarea", "wa-callout", "wa-card")
        val decoration = if (framed) Modifier.border(1.dp, if (strong) color else edge, shape) else Modifier
        Box(Modifier.background(surface, shape).then(decoration).padding(if (key.startsWith("hl-")) 0.dp else 8.dp),
            contentAlignment = if (key in listOf("wa-button", "wa-badge")) Alignment.Center else Alignment.CenterStart) {
            if (layer.children.isNotEmpty()) Children(layer)
            else {
                val checked = props.str("checked") == "true"
                val prefix = when (key) {
                    "wa-checkbox" -> if (checked) "☑  " else "☐  "
                    "wa-switch" -> if (checked) "●  " else "○  "
                    else -> ""
                }
                Text(prefix + caption, color = if (strong) Color.White else ink, fontSize = 14.sp)
            }
        }
    }

    @Composable
    private fun Picture(node: JsonObject) {
        val id = node.str("asset")
        var loaded by remember { mutableStateOf("") }
        // 저장 전의 이미지는 서버가 주지 않는다. 읽지 못했으면 문서가 저장돼 버전이 바뀔 때 다시 읽는다.
        val retry = if (loaded == id) 0 else session.document.version
        val image by produceState<ImageBitmap?>(null, id, session.document.id, retry) {
            if (id.isNotBlank() && loaded != id) try {
                value = decodeMedia(session.imageBytes(id))
                loaded = id
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                value = null
                loaded = ""
            }
        }
        image?.let { Image(it, node.str("alt"), Modifier.fillMaxSize(), contentScale = if (node.str("fit") == "cover") ContentScale.Crop else ContentScale.Fit) }
            ?: Text(node.str("alt", "이미지"), color = Color.Gray)
    }
}

private fun designText(node: JsonObject) = buildAnnotatedString {
    append(node.str("text"))
    val rich = node.obj("text")
    rich.rows("paragraphs").ifEmpty { listOf(rich) }.forEachIndexed { index, paragraph ->
        if (index != 0) append("\n")
        if (paragraph.obj("list").kind == "bullet") append("• ")
        paragraph.rows("runs").forEach { run ->
            val style = run.obj("style")
            withStyle(SpanStyle(color = paint(style.str("color"), Color.Unspecified),
                fontWeight = if (style.num("weight") > 500) FontWeight.Bold else null)) { append(run.str("text")) }
        }
    }
}

private val luminanceMask = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    0f, 0f, 0f, 0f, 0f,
    0f, 0f, 0f, 0f, 0f,
    0f, 0f, 0f, 0f, 0f,
    .2126f, .7152f, .0722f, 0f, 0f,
)))

private fun Modifier.edgeLines(edges: JsonObject): Modifier {
    if (edges.isEmpty()) return this
    return drawBehind {
        edges.forEach { (side, value) ->
            val edge = value as? JsonObject ?: return@forEach
            val stroke = edge.num("width").dp.toPx()
            if (stroke <= 0) return@forEach
            val color = paint(edge.str("color"), Color.Gray)
            val d = stroke / 2f
            val w = size.width
            val h = size.height
            when (side) {
                "left" -> drawLine(color, Offset(d, 0f), Offset(d, h), stroke)
                "right" -> drawLine(color, Offset(w - d, 0f), Offset(w - d, h), stroke)
                "top" -> drawLine(color, Offset(0f, d), Offset(w, d), stroke)
                "bottom" -> drawLine(color, Offset(0f, h - d), Offset(w, h - d), stroke)
            }
        }
    }
}
