package xyz.robinjoon.agentdocs.client.editor.preview

import androidx.compose.ui.geometry.Offset

private val stateName = Regex("""state\s+"([^"]+)"\s+as\s+([\p{L}\p{N}_-]+)""")
private val stateTransition = Regex("""(\[\*]|[\p{L}\p{N}_-]+)\s*(-->|<-->)\s*(\[\*]|[\p{L}\p{N}_-]+)(?:\s*:\s*(.+))?""")
private val directionLine = Regex("""direction\s+(TD|TB|LR|RL|BT)""")

internal fun Drawing.states(rows: List<Pair<Int, String>>) {
    val vertices = linkedMapOf<String, Vertex>()
    val edges = mutableListOf<Link>()
    var direction = "TB"
    fun state(id: String, source: Boolean): String {
        val key = if (id != "[*]") id else if (source) "*start" else "*end"
        if (key !in vertices) vertices[key] = Vertex(label(id), if (id == "[*]") key.drop(1) else "(")
        return key
    }
    for ((i, row) in rows) {
        val alias = stateName.matchEntire(row)?.groupValues
        val link = stateTransition.matchEntire(row)?.groupValues
        when {
            directionLine.matches(row) -> direction = row.takeLast(2)
            alias != null -> vertices[alias[2]] = Vertex(label(alias[1]), "(")
            link != null -> edges += Link(state(link[1], true), state(link[3], false), link[2], link[4].ifBlank { null }?.let { label(it) })
            row.matches(Regex("""[\p{L}\p{N}_-]+\s*:.+""")) -> {
                val id = row.substringBefore(':').trim()
                vertices[id] = Vertex(label(id + "\n" + row.substringAfter(':').trim()), "(")
            }
            row.matches(Regex("""state\s+[\p{L}\p{N}_-]+""")) -> state(row.substringAfter(' ').trim(), true)
            else -> throw Syntax(i, "상태 이름과 전이 화살표를 확인하세요.")
        }
    }
    graph(vertices, edges, direction)
}

private val classLink = Regex("""([\p{L}\p{N}_-]+)\s*(?:"([^"]*)"\s*)?([<>|*o]*(?:--|\.\.)[<>|*o]*)\s*(?:"([^"]*)"\s*)?([\p{L}\p{N}_-]+)(?:\s*:\s*(.+))?""")
private val entityLink = Regex("""([\p{L}\p{N}_-]+)\s*([|o}{]{2})(--|\.\.)([|o}{]{2})\s*([\p{L}\p{N}_-]+)(?:\s*:\s*(.+))?""")

internal fun Drawing.relations(rows: List<Pair<Int, String>>, er: Boolean) {
    val fields = linkedMapOf<String, MutableList<String>>()
    val links = mutableListOf<Link>()
    var current: String? = null
    var direction = "TB"
    fun members(id: String) = fields.getOrPut(id) { mutableListOf() }
    for ((i, row) in rows) {
        val match = (if (er) entityLink else classLink).matchEntire(row)?.groupValues
        when {
            current != null -> {
                if (row == "}") current = null else members(current).add(row)
            }
            directionLine.matches(row) -> direction = row.takeLast(2)
            match != null -> {
                members(match[1])
                members(match[5])
                val arrow = if (er) match[2] + match[3] + match[4] else match[3]
                val caption = if (er) match[6].removeSurrounding("\"")
                    else listOf(match[2], match[6], match[4]).filter { it.isNotEmpty() }.joinToString("  ")
                links += Link(match[1], match[5], arrow, caption.ifBlank { null }?.let { label(it) })
            }
            !er && ':' in row -> members(row.substringBefore(':').trim()).add(row.substringAfter(':').trim())
            else -> {
                val id = row.removePrefix("class ").removeSuffix("{").trim()
                if (!id.matches(Regex("""[\p{L}\p{N}_-]+"""))) throw Syntax(i, "이름, 속성 또는 관계 기호를 확인하세요.")
                members(id)
                if (row.endsWith("{")) current = id
            }
        }
    }
    if (current != null) throw Syntax(rows.last().first, "닫는 중괄호가 필요합니다.")
    val vertices = fields.mapValues { (name, members) ->
        Vertex(label((listOf(name) + members).joinToString("\n")), "[")
    }
    graph(vertices, links, direction)
    fields.forEach { (name, members) ->
        if (members.isNotEmpty()) {
            val node = vertices.getValue(name)
            val y = node.center.y - node.height / 2 + 15 + node.text.getLineBottom(0)
            line(Offset(node.center.x - node.width / 2, y), Offset(node.center.x + node.width / 2, y), weight = 1f)
        }
    }
}

internal fun Drawing.mindmap(rows: List<Pair<Int, String>>, lines: List<String>) {
    val vertices = linkedMapOf<String, Vertex>()
    val edges = mutableListOf<Link>()
    val ancestors = mutableListOf<Pair<Int, String>>()
    for ((i, text) in rows) {
        val indent = lines[i - 1].takeWhile { it.isWhitespace() }.sumOf { if (it == '\t') 4L else 1L }.toInt()
        while (ancestors.isNotEmpty() && ancestors.last().first >= indent) ancestors.removeAt(ancestors.lastIndex)
        if (ancestors.isEmpty() && vertices.isNotEmpty()) throw Syntax(i, "하위 항목은 들여쓰기하세요.")
        val id = vertices.size.toString()
        val shape = when {
            "((" in text && text.endsWith("))") -> "(("
            "[" in text && text.endsWith("]") -> "["
            "(" in text && text.endsWith(")") -> "("
            else -> ""
        }
        val value = if (shape.isEmpty()) text else text.substringAfter(shape).dropLast(shape.length)
        vertices[id] = Vertex(label(value), shape.ifEmpty { "(" })
        ancestors.lastOrNull()?.let { edges += Link(it.second, id, "---", null) }
        ancestors += indent to id
    }
    graph(vertices, edges, "LR")
}
