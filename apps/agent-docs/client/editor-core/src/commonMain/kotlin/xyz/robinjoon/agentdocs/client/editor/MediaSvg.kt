package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.JsonObject
import kotlin.math.*

private val htmlColor = Regex("#(?:[a-fA-F0-9]{3}|[a-fA-F0-9]{6}|[a-fA-F0-9]{8})|transparent|white|black")
private fun String.paint(default: String) = takeIf { htmlColor.matches(it) } ?: default
private fun String.xml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

internal fun MediaDrawingScene.renderMediaSvg(): String = buildString {
    val (x, y, w, h) = frame
    val bg = (scene["appState"] as? JsonObject)?.str("viewBackgroundColor").orEmpty().paint("#ffffff")
    append("""<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="$w" height="$h" viewBox="$x $y $w $h">""")
    append("""<rect x="$x" y="$y" width="$w" height="$h" fill="$bg"/>""")
    for (item in figures) {
        val box = item.box
        val degrees = item.angle * 180 / PI
        val raw = item.raw
        val opacity = raw.num("opacity",100f).coerceIn(0f,100f) / 100
        val stroke = raw.str("strokeColor").paint("#1e1e1e")
        val fill = raw.str("backgroundColor").paint("none")
        val weight = raw.num("strokeWidth",2f).coerceIn(0f,100f)
        val dash = when (raw.str("strokeStyle")) {
            "dashed" -> """ stroke-dasharray="10 6""""
            "dotted" -> """ stroke-dasharray="1 5""""
            else -> ""
        }
        append("""<g transform="rotate($degrees ${box.center.x} ${box.center.y})" opacity="$opacity" stroke="$stroke" fill="$fill" stroke-width="$weight" stroke-linejoin="round" stroke-linecap="round"$dash>""")
        val size = """x="${box.x}" y="${box.y}" width="${box.width}" height="${box.height}""""
        when (item.kind) {
            "ellipse" -> append("""<ellipse cx="${box.center.x}" cy="${box.center.y}" rx="${box.width/2}" ry="${box.height/2}"/>""")
            "diamond" -> append("""<polygon points="${box.center.x},${box.y} ${box.end.x},${box.center.y} ${box.center.x},${box.end.y} ${box.x},${box.center.y}"/>""")
            "rectangle" -> append("""<rect $size/>""")
            "line", "arrow", "freedraw" -> {
                val coords = item.points.joinToString(" ") { "${it.x},${it.y}" }
                append("""<polyline fill="none" points="$coords"/>""")
                if (item.points.size > 1 && item.kind == "arrow") {
                    if (raw.str("startArrowhead").isNotEmpty()) arrow(item.points[1], item.points.first())
                    if (raw.str("endArrowhead").isNotEmpty() || "endArrowhead" !in raw) {
                        arrow(item.points[item.points.lastIndex-1], item.points.last())
                    }
                }
            }
            "text" -> {
                val font = raw.num("fontSize",20f)
                val family = if (raw.str("fontFamily") == "3") "monospace" else "sans-serif"
                val (anchor, left) = when (raw.str("textAlign")) {
                    "center" -> "middle" to box.center.x
                    "right" -> "end" to box.end.x
                    else -> "start" to box.x
                }
                item.text.lines().forEachIndexed { index, line ->
                    val baseline = box.y + font * (1 + index * raw.num("lineHeight",1.25f))
                    append("""<text x="$left" y="$baseline" stroke="none" fill="$stroke" text-anchor="$anchor" font-family="$family" font-size="$font">${line.xml()}</text>""")
                }
            }
            else -> {
                val file = (scene["files"] as? JsonObject)?.get(raw.str("fileId")) as? JsonObject
                val url = file?.str("dataURL").orEmpty()
                if (item.kind == "image" && listOf("png","jpeg","webp","gif").any { url.startsWith("data:image/$it;base64,") }) {
                    append("""<image $size xlink:href="${url.xml()}"/>""")
                } else {
                    append("""<rect $size stroke-dasharray="4 6"/><text x="${box.x}" y="${box.y+16}" stroke="none" fill="#666666">${item.kind.xml()}</text>""")
                }
            }
        }
        append("</g>")
    }
    append("</svg>")
}

private fun StringBuilder.arrow(from: InkPoint, to: InkPoint) {
    val angle = atan2(to.y-from.y, to.x-from.x)
    val length = min(16f, hypot(to.x-from.x, to.y-from.y)*0.4f)
    for (delta in listOf(-0.45f, 0.45f)) {
        val x = to.x - length*cos(angle+delta)
        val y = to.y - length*sin(angle+delta)
        append("""<line x1="${to.x}" y1="${to.y}" x2="$x" y2="$y"/>""")
    }
}
