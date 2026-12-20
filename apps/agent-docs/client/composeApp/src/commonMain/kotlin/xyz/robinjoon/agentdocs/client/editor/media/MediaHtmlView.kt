package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private fun String?.px(fallback: Float = 0f): Float {
    val value = this ?: return fallback
    val n = value.takeWhile { it.isDigit() || it == '.' }.toFloatOrNull()?.takeIf { it.isFinite() } ?: return fallback
    return (when {
        value.endsWith("em") -> n*16
        value.endsWith("pt") -> n*4/3
        else -> n
    }).coerceIn(0f,2048f)
}

private fun String?.shade(fallback: Color): Color {
    val value = this?.trim()?.substringBefore(' ') ?: return fallback
    return when (value) {
        "white" -> Color.White
        "black" -> Color.Black
        "red" -> Color.Red
        "blue" -> Color.Blue
        "green" -> Color(0xff008000)
        "gray","grey" -> Color.Gray
        "transparent" -> Color.Transparent
        else -> {
            if (!value.startsWith('#')) return fallback
            val hex = value.drop(1)
            val expanded = if (hex.length == 3) hex.map { "$it$it" }.joinToString("") else hex
            if (expanded.length != 6) return fallback
            val n = expanded.toIntOrNull(16) ?: return fallback
            Color(0xff000000.toInt() or n)
        }
    }
}

private fun Map<String,String>.inset(key: String): PaddingValues {
    val values = get(key).orEmpty().split(' ').map { it.px() }
    fun side(name: String, index: Int, default: Int) = get("$key-$name").px(values.getOrNull(index) ?: values[default]).dp
    return PaddingValues(side("left",3,if (values.size > 1) 1 else 0),side("top",0,0),side("right",1,0),side("bottom",2,0))
}

private fun HtmlBox.boxStyle(base: Modifier): Modifier {
    val rounded = RoundedCornerShape(css["border-radius"].px().dp)
    var m = base.padding(css.inset("margin"))
    val width = css["width"]
    if (width?.endsWith('%') == true) m = m.fillMaxWidth((width.px()/100).coerceIn(0f,1f))
    else if (width.px() > 0) m = m.width(width.px().dp)
    else if (tag in setOf("html","body","section","div","main","header","footer","article","p","nav","table","tr","root")) m = m.fillMaxWidth()
    if (css["height"].px() > 0) m = m.height(css["height"].px().dp)
    val border = css["border"]
    if (border != null && border.px() > 0) m = m.border(border.px().dp,border.substringAfterLast(' ').shade(Color.Gray),rounded)
    val bg = css["background-color"] ?: css["background"]
    return m.background(bg.shade(Color.Transparent),rounded).padding(css.inset("padding"))
}

private fun HtmlBox.span(): SpanStyle {
    val family = css["font-family"].orEmpty()
    return SpanStyle(
        color = css["color"].shade(Color.Black),
        fontSize = css["font-size"].px(16f).coerceIn(6f,128f).sp,
        fontFamily = when {
            "mono" in family || "courier" in family -> FontFamily.Monospace
            "times" in family || family == "serif" -> FontFamily.Serif
            else -> FontFamily.SansSerif
        },
        fontWeight = when (val weight = css["font-weight"]) {
            "bold" -> FontWeight.Bold
            else -> FontWeight(weight?.toIntOrNull()?.coerceIn(1,1000) ?: 400)
        },
        fontStyle = if (css["font-style"] == "italic") FontStyle.Italic else FontStyle.Normal,
        textDecoration = if (css["text-decoration"] == "underline") TextDecoration.Underline else TextDecoration.None,
    )
}

private val inlineTags = setOf("#text","a","strong","b","i","em","u","small","code","span","br")
private fun AnnotatedString.Builder.appendInline(node: HtmlBox) {
    if (node.css["display"] == "none") return
    if (node.tag == "br") { append("\n"); return }
    if (node.tag == "#text") {
        if (length > 0) append(" ")
        withStyle(node.span()) { append(node.text) }
    } else node.children.forEach { appendInline(it) }
}

@Composable
private fun MediaInlineImage(node: HtmlBox, modifier: Modifier) {
    val uri = node.attributes["src"]
    var image by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        if (uri != null) image = withContext(Dispatchers.Default) {
            inlinePicture(uri)?.let { runCatching { decodeMedia(it) }.getOrNull() }
        }
    }
    val alt = node.attributes["alt"] ?: "표시할 수 없는 이미지"
    val bitmap = image
    if (bitmap == null) Text(alt, modifier, color = Color.DarkGray)
    else Image(bitmap,alt,modifier)
}

@Composable
internal fun MediaHtmlView(node: HtmlBox, modifier: Modifier = Modifier) {
    val css = node.css
    if (css["display"] == "none" || css["visibility"] == "hidden") return
    val m = node.boxStyle(modifier)
    val nodes = node.children.filterNot { it.css["display"] == "none" }
    val gap = css["gap"].px().dp
    val horizontal = css["display"] == "flex" && css["flex-direction"] != "column"
    when {
        node.tag == "img" -> MediaInlineImage(node,m)
        node.tag == "input" -> Text(node.attributes["placeholder"].orEmpty(), m, color = Color.Gray)
        node.tag == "br" || node.tag == "hr" -> Spacer(m.fillMaxWidth().height(if (node.tag == "hr") 1.dp else 16.dp)
            .background(if (node.tag == "hr") Color.LightGray else Color.Transparent))
        horizontal || css["display"] == "grid" -> {
            val columns = if (horizontal) nodes.size.coerceAtLeast(1) else {
                val spec = css["grid-template-columns"].orEmpty()
                (spec.substringAfter("repeat(").substringBefore(',').toIntOrNull()
                    ?: spec.split(' ').size).coerceIn(1,12)
            }
            Column(m, verticalArrangement = Arrangement.spacedBy(gap)) {
                for (cells in nodes.chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalAlignment = if (css["align-items"] == "center") Alignment.CenterVertically else Alignment.Top) {
                        cells.forEach { MediaHtmlView(it, Modifier.weight(1f)) }
                        if (cells.size < columns) Spacer(Modifier.weight((columns-cells.size).toFloat()))
                    }
                }
            }
        }
        node.tag == "#text" || nodes.all { it.tag in inlineTags && it.children.none { child -> child.tag == "img" } } -> {
            val body = remember(node) { buildAnnotatedString {
                if (node.tag == "li") append("•")
                appendInline(node)
            } }
            val size = css["font-size"].px(16f).coerceIn(6f,128f)
            val height = css["line-height"]?.toFloatOrNull()?.takeIf { it in 0.5f..5f }?.times(size)
                ?: css["line-height"].px(size*1.4f)
            Text(body,m,color = Color.Black,lineHeight = height.coerceIn(1f,512f).sp,
                textAlign = when (css["text-align"]) {
                    "center" -> TextAlign.Center
                    "right" -> TextAlign.Right
                    else -> TextAlign.Left
                })
        }
        else -> Column(m,verticalArrangement = Arrangement.spacedBy(gap)) {
            nodes.forEach { MediaHtmlView(it) }
        }
    }
}
