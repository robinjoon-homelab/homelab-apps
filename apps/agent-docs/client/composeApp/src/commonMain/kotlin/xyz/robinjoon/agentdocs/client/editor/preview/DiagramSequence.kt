package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult

private data class Event(
    val kind: String,
    val label: TextLayoutResult,
    val from: Int = 0,
    val to: Int = from,
    val tip: String = "",
    val activation: String = "",
)

private val participant = Regex("(participant|actor)\\s+(\\S+?)(?:\\s+as\\s+(.+))?")
private val message = Regex("([^\\s:]+?)\\s*(--?(?:>>?|x|\\)))\\s*([+-]?)\\s*([^\\s:]+)\\s*:\\s*(.*)")
private val note = Regex("note\\s+(over|left of|right of)\\s+([^,: ]+)(?:\\s*,\\s*([^: ]+))?\\s*:\\s*(.*)", RegexOption.IGNORE_CASE)
private val fragments = setOf("alt", "opt", "loop", "par", "critical", "break", "rect")

internal fun Drawing.sequence(rows: List<Pair<Int, String>>) {
    val names = mutableMapOf<String, String>()
    val people = mutableSetOf<String>()
    fun id(key: String): Int {
        if (key !in names) names[key] = key
        return names.keys.indexOf(key)
    }
    var auto = false
    var counter = 0
    val groups = mutableListOf<Int>()
    val events = mutableListOf<Event>()
    for ((i, row) in rows) {
        val p = participant.matchEntire(row)?.groupValues
        val m = message.matchEntire(row)?.groupValues
        val n = note.matchEntire(row)?.groupValues
        val kind = row.substringBefore(' ')
        val rest = row.substringAfter(' ', "")
        when {
            p != null -> {
                names[p[2]] = p[3].ifEmpty { p[2] }
                if (p[1] == "actor") people += p[2]
            }
            n != null -> {
                val a = id(n[2])
                events += Event(n[1].lowercase(), label(n[4]), a, if (n[3].isBlank()) a else id(n[3]))
            }
            m != null -> {
                val prefix = if (auto) "${++counter}. " else ""
                events += Event("send", label(prefix + m[5]), id(m[1]), id(m[4]), m[2], m[3])
            }
            row == "autonumber" -> auto = true
            kind in listOf("activate", "deactivate") && rest.isNotBlank() ->
                events += Event(kind, label(""), id(rest))
            kind in fragments -> {
                if (groups.size >= 24) throw Syntax(i, "구간 중첩이 너무 깊습니다.")
                groups += i
                events += Event(kind, label("$kind  [$rest]"))
            }
            kind in listOf("else", "and", "option") && groups.isNotEmpty() ->
                events += Event(kind, label("[$rest]"))
            row == "end" && groups.isNotEmpty() -> {
                groups.removeAt(groups.lastIndex)
                events += Event(kind, label(""))
            }
            else -> throw Syntax(i, "참여자, 메시지 화살표와 콜론 또는 구간 이름을 확인하세요.")
        }
    }
    if (groups.isNotEmpty()) throw Syntax(groups.last(), "end가 필요합니다.")
    if (names.isEmpty()) throw Syntax(1, "참여자나 메시지를 입력하세요.")
    val labels = names.values.map { label(it) }
    val widths = labels.map { maxOf(150f, it.size.width + 32f) }
    val head = maxOf(if (people.isEmpty()) 65f else 98f, labels.maxOf { it.size.height } + 24f)
    val xs = widths.map { it / 2 + 16 }.toMutableList()
    for (e in events) {
        if (e.kind == "left of") xs[e.from] = maxOf(xs[e.from], maxOf(150f, e.label.size.width + 24f) + 26f)
        if (e.kind == "over" && e.from == e.to) xs[e.from] = maxOf(xs[e.from], e.label.size.width / 2 + 24f)
    }
    for (j in xs.indices) {
        if (j > 0) xs[j] = maxOf(xs[j], xs[j - 1] + (widths[j - 1] + widths[j]) / 2 + 50)
        for (e in events) {
            val left = minOf(e.from, e.to)
            if (left < j && maxOf(e.from, e.to) == j) {
                val padding = if (e.kind == "over") -26 else 36
                xs[j] = maxOf(xs[j], xs[left] + e.label.size.width + padding)
            }
            if (e.kind in listOf("send", "right of") && e.from == e.to && left == j - 1) {
                xs[j] = maxOf(xs[j], xs[left] + e.label.size.width + 60)
            }
        }
    }
    width = xs.last() + widths.last() / 2 + 16
    events.forEach {
        width = maxOf(width, when {
            it.kind == "right of" || it.kind == "send" && it.from == it.to -> xs[it.from] + it.label.size.width + 65
            it.kind == "over" && it.from == it.to -> xs[it.from] + it.label.size.width / 2 + 24
            else -> it.label.size.width + 48f
        })
    }
    var y = head + 10
    val start = y
    val active = mutableMapOf<Int, MutableList<Float>>()
    val frames = mutableListOf<Float>()
    fun finish(index: Int) {
        val stack = active[index] ?: return
        val top = stack.removeLastOrNull() ?: return
        box(xs[index] + stack.size * 4, (top + y) / 2, 10f, y - top, fill = ink.note)
    }
    for (e in events) {
        val a = xs[e.from]
        val b = xs[e.to]
        val h = e.label.size.height.toFloat()
        when (e.kind) {
            "send" -> {
                y += h + 20
                put(e.label, if (a == b) a + 14 + e.label.size.width / 2 else (a + b) / 2, y - h / 2 - 6)
                val dash = e.tip.startsWith("--")
                if (a == b) {
                    line(Offset(a, y), Offset(a + 45, y), dash)
                    line(Offset(a + 45, y), Offset(a + 45, y + 26), dash)
                    y += 26
                }
                line(Offset(if (a == b) a + 45 else a, y), Offset(b, y), dash, e.tip.trimStart('-'))
                if (e.activation == "+") active.getOrPut(e.to) { mutableListOf() }.add(y)
                if (e.activation == "-") finish(e.from)
                y += 12
            }
            "activate" -> active.getOrPut(e.from) { mutableListOf() }.add(y)
            "deactivate" -> finish(e.from)
            "over", "left of", "right of" -> {
                val w = maxOf(150f, e.label.size.width + 24f, kotlin.math.abs(b - a) + 50)
                val x = when (e.kind) {
                    "left of" -> a - w / 2 - 10
                    "right of" -> a + w / 2 + 10
                    else -> (a + b) / 2
                }
                y += 20 + h / 2
                box(x, y, w, h + 16, fill = ink.note)
                put(e.label, x, y)
                y += h / 2 + 8
            }
            "end" -> {
                val top = frames.removeAt(frames.lastIndex)
                val inset = 4f + frames.size * 3
                y += 10
                box(width / 2, (top + y) / 2, width - inset * 2, y - top, fill = Color.Transparent)
            }
            else -> {
                y += 10
                if (e.kind in fragments) frames += y else line(Offset(5f, y), Offset(width - 5, y), true)
                put(e.label, width / 2, y + h / 2 + 4)
                y += h + 8
            }
        }
    }
    y += 18
    active.forEach { (j, stack) -> repeat(stack.size) { finish(j) } }
    height = y + head + 10
    val foreground = marks.toList()
    marks.clear()
    xs.forEachIndexed { j, x ->
        line(Offset(x, start), Offset(x, y), weight = 1f)
        for (cy in listOf(10 + head / 2, y + head / 2)) {
            if (names.keys.elementAt(j) in people) {
                val c = cy - 16
                marks += { drawCircle(ink.line, 10f, Offset(x, c - 20), style = androidx.compose.ui.graphics.drawscope.Stroke(2f)) }
                line(Offset(x, c - 10), Offset(x, c + 12))
                line(Offset(x - 18, c), Offset(x + 18, c))
                for (side in listOf(-1, 1)) line(Offset(x, c + 12), Offset(x + 14 * side, c + 28))
                put(labels[j], x, cy + 30)
            } else {
                box(x, cy, widths[j], head, "(")
                put(labels[j], x, cy)
            }
        }
    }
    marks += foreground
}
