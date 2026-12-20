package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val slices = listOf(0xff7db8c5, 0xffdcb67a, 0xffa2c994, 0xffc59ac9, 0xffdb8e93, 0xff91a9e6, 0xffbababa)
private val slice = Regex(""""([^"]+)"\s*:\s*(\d+(?:\.\d+)?)""")

internal fun Drawing.pie(rows: List<Pair<Int, String>>) {
    val header = rows.first().second
    var title = header.substringAfter("title ", "")
    val values = mutableListOf<Pair<String, Double>>()
    for ((i, row) in rows.drop(1)) {
        if (row.startsWith("title ")) {
            title = row.removePrefix("title ")
            continue
        }
        val item = slice.matchEntire(row)?.groupValues ?: throw Syntax(i, "따옴표로 묶은 이름과 양수 값을 입력하세요.")
        values += item[1] to item[2].toDouble()
    }
    val total = values.sumOf { it.second }
    if (!total.isFinite() || total <= 0) throw Syntax(rows.last().first, "합계는 0보다 커야 합니다.")
    val legend = values.map { (name, value) ->
        label(if ("showData" in header) "$name [$value]" else name)
    }
    val caption = label(title, 20f)
    val top = if (title.isEmpty()) 12f else caption.size.height + 24f
    width = maxOf(386f + legend.maxOf { it.size.width }, caption.size.width + 24f)
    height = top + maxOf(320f, legend.sumOf { it.size.height + 8 }.toFloat()) + 12
    if (title.isNotEmpty()) put(caption, width / 2, top / 2)
    val center = Offset(172f, top + 160f)
    var angle = -90f
    var y = top
    values.forEachIndexed { index, (_, number) ->
        val start = angle
        val sweep = (360 * number / total).toFloat()
        val color = Color(slices[index % slices.size])
        val t = legend[index]
        val cy = y + t.size.height / 2
        marks += {
            val corner = center - Offset(155f, 155f)
            val bounds = Size(310f, 310f)
            drawArc(color, start, sweep, true, corner, bounds)
            drawArc(ink.paper, start, sweep, true, corner, bounds, style = Stroke(1.5f))
            drawRect(color, Offset(344f, cy - 8), Size(16f, 16f))
        }
        put(t, 370 + t.size.width / 2f, cy)
        if (sweep >= 20) {
            val theta = (angle + sweep / 2) * kotlin.math.PI.toFloat() / 180
            val percent = label("${(100 * number / total).roundToInt()}%")
            val pos = center + Offset(cos(theta), sin(theta)) * 103f
            marks += {
                drawText(percent, Color(0xff242424), pos - Offset(percent.size.width / 2f, percent.size.height / 2f))
            }
        }
        y += t.size.height + 8
        angle += sweep
    }
}

private data class Task(val name: String, val section: String, val start: Int, val end: Int, val flags: Set<String>)

private fun day(text: String, line: Int): Int {
    val parts = text.split('-').mapNotNull { it.toIntOrNull() }
    if (parts.size != 3) throw Syntax(line, "날짜는 YYYY-MM-DD 형식으로 입력하세요.")
    val (y, m, d) = parts
    val leap = y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)
    val lengths = listOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    if (y !in 1..9999 || m !in 1..12 || d !in 1..lengths[m - 1]) throw Syntax(line, "유효하지 않은 날짜입니다.")
    val prior = y - 1
    return prior * 365 + prior / 4 - prior / 100 + prior / 400 + lengths.take(m - 1).sum() + d
}

internal fun Drawing.gantt(rows: List<Pair<Int, String>>) {
    val tasks = linkedMapOf<String, Task>()
    var title = ""
    var section = ""
    var origin = ""
    val statuses = setOf("done", "crit", "active", "milestone")
    for ((i, row) in rows) {
        when {
            row.startsWith("title ") -> title = row.substringAfter(' ')
            row.startsWith("section ") -> section = row.substringAfter(' ')
            row.matches(Regex("""dateFormat\s+YYYY-MM-DD""")) -> continue
            ':' in row -> {
                val args = row.substringAfter(':').split(',').map { it.trim() }.toMutableList()
                val flags = mutableSetOf<String>()
                while (args.firstOrNull() in statuses) flags += args.removeAt(0)
                val id = if (args.size == 3) args.removeAt(0) else "_$i"
                if (args.size !in 1..2) throw Syntax(i, "작업 시작일과 기간을 확인하세요.")
                val begin = if (args.size == 2) args.first() else ""
                val start = when {
                    begin.isEmpty() -> tasks.values.lastOrNull()?.end ?: throw Syntax(i, "시작일이 필요합니다.")
                    begin.startsWith("after ") -> begin.substringAfter(' ').split(' ').maxOf {
                        tasks[it]?.end ?: throw Syntax(i, "앞선 작업을 찾을 수 없습니다.")
                    }
                    else -> {
                        if (origin.isEmpty() || begin < origin) origin = begin
                        day(begin, i)
                    }
                }
                val duration = args.last()
                val end = if (duration.matches(Regex("""\d{1,5}[dw]"""))) {
                    start + duration.dropLast(1).toInt() * if (duration.endsWith('w')) 7 else 1
                } else day(duration, i)
                if (end < start) throw Syntax(i, "종료일이 시작일보다 빠릅니다.")
                if (id in tasks) throw Syntax(i, "작업 식별자가 중복되었습니다.")
                tasks[id] = Task(row.substringBefore(':').trim(), section, start, end, flags)
            }
            else -> throw Syntax(i, "지원하는 일정 형식을 확인하세요.")
        }
    }
    if (tasks.isEmpty()) throw Syntax(1, "작업을 입력하세요.")
    val names = tasks.values.map { label(listOf(it.section, it.name).filter { s -> s.isNotEmpty() }.joinToString(" · ")) }
    val first = tasks.values.minOf { it.start }
    val days = (tasks.values.maxOf { it.end } - first).coerceAtLeast(1)
    val left = names.maxOf { it.size.width } + 42f
    val header = label(title, 20f)
    width = maxOf(left + 560, header.size.width + 24f)
    val span = width - left - 32
    val top = if (title.isBlank()) 54f else header.size.height + 62f
    val rowHeight = maxOf(40f, names.maxOf { it.size.height } + 12f)
    height = top + tasks.size * rowHeight + 12
    if (title.isNotBlank()) put(header, width / 2, header.size.height / 2f + 8)
    val tick = (days + 5) / 6
    for (offset in 0..days step tick) {
        val x = left + span * offset / days
        val text = label(if (offset == 0) origin else "+${offset}d", 13f)
        put(text, x.coerceAtMost(width - text.size.width / 2f - 2), top - 19)
        line(Offset(x, top), Offset(x, height - 8), true, weight = .6f)
    }
    tasks.values.forEachIndexed { j, item ->
        val y = top + rowHeight * (j + .5f)
        put(names[j], names[j].size.width / 2f + 10, y)
        val x = left + span * (item.start - first) / days
        val w = maxOf(3f, span * (item.end - item.start) / days)
        val color = when {
            "crit" in item.flags -> Color(0xffcf7373)
            "done" in item.flags -> Color(0xff969696)
            "active" in item.flags -> Color(0xff659da5)
            else -> ink.note
        }
        if ("milestone" in item.flags) box(x + w / 2, y, 18f, 18f, "{", color)
        else box(x + w / 2, y, w, 22f, "[", color)
    }
}
