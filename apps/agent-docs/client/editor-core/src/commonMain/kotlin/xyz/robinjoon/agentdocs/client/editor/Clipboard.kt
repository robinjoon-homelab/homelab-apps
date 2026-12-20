package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.JsonPrimitive

/**
 * What the editor put on the system clipboard. The clipboard only carries [text] (markdown, as the web
 * editor's text/plain); when a paste brings back exactly that text, [blocks] or [inline] are pasted
 * instead so ids, attributes and marks survive.
 */
data class Clip(val text: String, val blocks: List<DocBlock>? = null, val inline: RichText? = null)

object Clipboard {
    fun copy(state: EditorState): Clip? {
        when (val selection = state.selection) {
            is Selection.Caret -> {
                if (selection.collapsed) return null
                val block = state.block(selection.field.blockId) ?: return null
                val text = state.fieldText(selection.field) ?: return null
                val slice = text.slice(selection.min, selection.max)
                if (block.body is Body.Code) return Clip(slice.text)
                return Clip(InlineMarkdown.serializeKeepingEdges(slice), inline = slice)
            }
            is Selection.Blocks -> {
                val ids = state.selectedBlockIds().toSet()
                val blocks = state.blocks.filter { it.id in ids }
                return Clip(markdown(blocks), blocks = blocks)
            }
            is Selection.Cells -> {
                val range = EditorEngine().cellRange(state, selection) ?: return null
                val table = Body.Table(
                    range.table.columns.slice(range.columns),
                    range.table.rows.slice(range.rows).map { row -> row.copy(cells = row.cells.slice(range.columns)) },
                )
                val block = range.block.withBody(table)
                return Clip(markdown(listOf(block)), blocks = listOf(block))
            }
            null -> return null
        }
    }

    /** Copies, then deletes the selection. Cut blocks keep their ids when pasted back. */
    fun cut(engine: EditorEngine, state: EditorState): Pair<Clip, Edit>? {
        val clip = copy(state) ?: return null
        val edit = when (state.selection) {
            is Selection.Blocks -> engine.deleteBlocks(state)
            is Selection.Cells -> engine.clearCells(state)
            else -> engine.insertRich(state, RichText.EMPTY)
        }
        return clip to edit
    }

    /* Markdown out (clipboardMarkdown.ts) ------------------------------------------------------ */

    fun markdown(blocks: List<DocBlock>): String {
        val out = StringBuilder()
        var baseDepth = 0
        var previous: DocBlock? = null
        for (block in blocks) {
            if (block.type == BlockTypes.LIST_ITEM) {
                baseDepth = if (previous?.type == BlockTypes.LIST_ITEM) minOf(baseDepth, block.depth) else block.depth
            }
            val text = blockMarkdown(block, baseDepth) ?: continue
            if (previous != null) {
                out.append(if (block.type == BlockTypes.LIST_ITEM && previous.type == BlockTypes.LIST_ITEM) "\n" else "\n\n")
            }
            out.append(text)
            previous = block
        }
        return out.toString()
    }

    private fun inline(text: RichText) = InlineMarkdown.serializeKeepingEdges(text)

    private val ORDERED = Regex("^\\d+[.)]\\s")
    private val STARTS_BLOCK = Regex("^(#{1,6}(\\s|$)|>|[-*+]\\s|`{3,}|~{3,}|\\||<!--|(-{3,}|\\*{3,}|_{3,})\\s*$)")

    private fun paragraphMarkdown(text: String): String {
        val indentation = Regex("^ {0,3}").find(text)?.value ?: ""
        val body = text.substring(indentation.length)
        if (ORDERED.containsMatchIn(body)) return indentation + body.replaceFirst(Regex("^(\\d+)([.)])"), "$1\\\\$2")
        if (body == "$$") return "$indentation\\$body"
        return indentation + if (STARTS_BLOCK.containsMatchIn(body)) "\\$body" else body
    }

    private fun blockMarkdown(block: DocBlock, baseDepth: Int): String? = when (block.type) {
        BlockTypes.PARAGRAPH -> paragraphMarkdown(inline(block.rich))
        BlockTypes.HEADING -> "${"#".repeat(block.level)} ${inline(block.rich)}"
        BlockTypes.LIST_ITEM -> {
            val marker = if (block.style == "numbered") "1." else "-"
            val task = if (block.style == "task") if (block.checked) "[x] " else "[ ] " else ""
            val text = inline(block.rich)
            val body = if (block.style != "task" && Regex("^\\[[ xX]]\\s").containsMatchIn(text)) "\\$text" else text
            "${"    ".repeat(maxOf(0, block.depth - baseDepth))}$marker $task$body"
        }
        BlockTypes.QUOTE -> {
            val text = inline(block.rich)
            "> ${if (text.startsWith("[!")) "\\" else ""}$text"
        }
        BlockTypes.CALLOUT -> "> [!${block.kind.uppercase()}]\n> ${inline(block.rich)}"
        BlockTypes.CODE -> codeMarkdown(block)
        BlockTypes.TABLE -> block.table?.let { tableMarkdown(it) }
        BlockTypes.IMAGE -> imageMarkdown(block.attrString("alt") ?: "", block.attrString("assetId") ?: "", block.attrString("caption") ?: "")
        BlockTypes.DRAWING -> imageMarkdown(block.attrString("alt") ?: "", block.attrString("svgAssetId") ?: "", "")
        BlockTypes.DIVIDER -> "---"
        else -> null
    }

    private fun codeMarkdown(block: DocBlock): String {
        val code = block.code
        if (block.displayMath) return "$$\n$code\n$$"
        val longest = Regex("`+").findAll(code).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(maxOf(3, longest + 1))
        return "$fence${block.language}\n$code${if (code.endsWith("\n")) "" else "\n"}$fence"
    }

    private fun tableMarkdown(table: Body.Table): String {
        val delimiters = mapOf("none" to "---", "left" to ":---", "center" to ":---:", "right" to "---:")
        val rows = table.rows.map { row -> "| ${row.cells.joinToString(" | ") { inline(it.rich).replace("|", "\\|") }} |" }
        val delimiter = "| ${table.columns.joinToString(" | ") { delimiters[it.align] ?: "---" }} |"
        return (listOf(rows.first(), delimiter) + rows.drop(1)).joinToString("\n")
    }

    /** Outside the app only the asset reference is meaningful; pasting inside the editor keeps the block itself. */
    private fun imageMarkdown(alt: String, assetId: String, caption: String): String {
        val escapedAlt = alt.replace(Regex("[\\\\\\[\\]]")) { "\\${it.value}" }
        val title = if (caption.isEmpty()) "" else " \"${caption.replace(Regex("[\\\\\"]")) { "\\${it.value}" }}\""
        return "![$escapedAlt](<asset:$assetId>$title)"
    }

    /* Paste --------------------------------------------------------------------------------------- */

    /** Pastes [text] at the selection; [clip] is the editor's own last copy, used when the text matches it. */
    fun paste(engine: EditorEngine, state: EditorState, text: String, clip: Clip?): Edit {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val own = clip?.takeIf { it.text == text || it.text == normalized }
        var target = state
        (state.selection as? Selection.Cells)?.let { cells ->
            val range = engine.cellRange(state, cells) ?: return Edit(state, EditKind.Selection)
            val corner = FieldRef(cells.blockId, range.table.rows[range.rows.first].id, range.table.columns[range.columns.first].id)
            val table = (own?.blocks ?: parse(normalized) { engine.newId(state) })?.singleOrNull()?.table
                ?: Body.Table(listOf(TableColumn(corner.columnId!!)), listOf(TableRow(corner.rowId!!, listOf(TableCell(own?.inline ?: RichText.plain(normalized))))))
            return fillCells(engine, state.copy(selection = Selection.Caret(corner, 0)), table)
        }
        if (state.selection is Selection.Blocks) {
            val ids = state.selectedBlockIds().toSet()
            val first = state.blocks.indexOfFirst { it.id in ids }
            val remaining = state.blocks.filter { it.id !in ids }
            val pasted = own?.blocks ?: parse(normalized) { engine.newId(target) }
                ?: listOf(DocBlock.paragraph(engine.newId(state), own?.inline ?: RichText.plain(normalized)))
            return insertBlocksAt(engine, state.copy(blocks = remaining), first, pasted)
        }
        val caret = target.caret ?: return Edit(state, EditKind.Selection)
        val block = target.block(caret.field.blockId) ?: return Edit(state, EditKind.Selection)
        if (block.body is Body.Code) return engine.insertRich(target, RichText.plain(own?.inline?.text ?: normalized))
        // linkOnPaste: an address pasted over selected text links that text.
        if (own == null && !caret.collapsed) {
            normalized.trim().takeIf { it.none(Char::isWhitespace) }?.let(Autolink::href)?.let { return engine.setLink(target, it) }
        }
        if (caret.field.isCell) {
            val table = (own?.blocks ?: parse(normalized) { engine.newId(target) })?.singleOrNull()?.table
            if (table != null) return fillCells(engine, target, table)
            return engine.insertRich(target, own?.inline ?: Autolink.linkAll(RichText.plain(normalized)))
        }
        own?.inline?.let { return engine.insertRich(target, it) }
        val pasted = own?.blocks ?: parse(normalized) { engine.newId(target) }
        if (pasted == null) {
            if (!normalized.contains('\n')) return engine.insertRich(target, Autolink.linkAll(RichText.plain(normalized)))
            val lines = normalized.split(Regex("\n+")).filter { it.isNotEmpty() }
            if (lines.size <= 1) return engine.insertRich(target, RichText.plain(lines.firstOrNull() ?: ""))
            val taken = target.allIds().toMutableSet()
            val paragraphs = lines.map { line -> DocBlock.paragraph(engine.newId(taken).also { taken += it }, RichText.plain(line)) }
            return insertIntoText(engine, target, paragraphs)
        }
        if (pasted.isEmpty()) return Edit(state, EditKind.Selection)
        // Whole blocks copied from a block selection stay whole; pasted text joins the text at the caret.
        return insertIntoText(engine, target, pasted, closed = own?.blocks != null)
    }

    /** Pasted blocks, rows and columns whose id is already in the document get new ids. */
    private fun withFreshIds(engine: EditorEngine, state: EditorState, pasted: List<DocBlock>): List<DocBlock> {
        val taken = state.allIds().toMutableSet()
        fun claim(id: String): String = if (id in taken) engine.newId(taken).also { taken += it } else id.also { taken += it }
        return pasted.map { block ->
            var copy = block
            val id = claim(block.id)
            if (id != block.id) copy = copy.withId(id)
            val table = copy.table
            if (table != null) {
                val columns = table.columns.map { column -> claim(column.id).let { if (it == column.id) column else column.copy(id = it) } }
                val rows = table.rows.map { row -> claim(row.id).let { if (it == row.id) row else row.copy(id = it) } }
                if (columns != table.columns || rows != table.rows) copy = copy.withBody(table.copy(columns = columns, rows = rows))
            }
            copy
        }
    }

    private fun insertBlocksAt(engine: EditorEngine, state: EditorState, index: Int, pasted: List<DocBlock>): Edit {
        val fresh = withFreshIds(engine, state, pasted)
        val blocks = state.blocks.toMutableList()
        val at = index.coerceIn(0, blocks.size)
        blocks.addAll(at, fresh)
        var selection = engine.caretAt(fresh.last(), atEnd = true)
        if (fresh.last().body !is Body.Text && blocks.getOrNull(at + fresh.size)?.isText != true) {
            val id = engine.newId(state.copy(blocks = blocks))
            blocks.add(at + fresh.size, DocBlock.paragraph(id))
            selection = Selection.Caret(FieldRef(id), 0)
        }
        return Edit(EditorState(blocks, selection), EditKind.Structure)
    }

    /**
     * Pastes blocks into a text block at the caret. Text blocks join the text around the caret (the first
     * keeps the current block and id); structured blocks split it, with the tail in a new block.
     */
    private fun insertIntoText(engine: EditorEngine, state: EditorState, pasted: List<DocBlock>, closed: Boolean = false): Edit {
        val caret = state.caret ?: return Edit(state, EditKind.Selection)
        val block = state.block(caret.field.blockId) ?: return Edit(state, EditKind.Selection)
        val text = block.rich
        val head = text.slice(0, caret.min)
        val tail = text.slice(caret.max, text.length)
        val index = state.indexOf(block.id)
        val fresh = withFreshIds(engine, state, pasted)
        val allText = !closed && fresh.all { it.body is Body.Text }
        if (allText && fresh.size == 1) return engine.insertRich(state, fresh.single().rich)
        val blocks = state.blocks.toMutableList()
        if (allText) {
            val last = fresh.last()
            val middle = fresh.subList(1, fresh.size - 1)
            blocks[index] = block.withText(head + fresh.first().rich)
            blocks.addAll(index + 1, middle + last.withText(last.rich + tail))
            val selection = Selection.Caret(FieldRef(last.id), last.rich.length)
            return Edit(EditorState(blocks, selection), EditKind.Structure)
        }
        val inserted = mutableListOf<DocBlock>()
        val keepHead = head.length > 0
        if (keepHead) blocks[index] = block.withText(head) else blocks.removeAt(index)
        inserted += fresh
        var selection = engine.caretAt(fresh.last(), atEnd = true)
        if (tail.length > 0 || fresh.last().body !is Body.Text || (!keepHead && closed && fresh.last().body !is Body.Text)) {
            val taken = state.allIds() + fresh.map { it.id }
            val tailId = if (keepHead) engine.newId(taken) else block.id
            val tailBlock = if (keepHead) {
                DocBlock.create(tailId, block.type, block.attrs.filterKeys { it !in setOf("id", "type", "text", "hash") }.toList(), Body.Text(tail))
            } else {
                block.withText(tail)
            }
            inserted += tailBlock
            selection = Selection.Caret(FieldRef(tailId), 0)
        }
        blocks.addAll(if (keepHead) index + 1 else index, inserted)
        return Edit(EditorState(blocks, selection), EditKind.Structure)
    }

    /** A table pasted into a cell fills cells from there, growing the table as needed (paste.ts overlayGrid). */
    private fun fillCells(engine: EditorEngine, state: EditorState, source: Body.Table): Edit {
        val caret = state.caret ?: return Edit(state, EditKind.Selection)
        val block = state.block(caret.field.blockId) ?: return Edit(state, EditKind.Selection)
        val target = block.table ?: return Edit(state, EditKind.Selection)
        val row = target.rows.indexOfFirst { it.id == caret.field.rowId }
        val column = target.columns.indexOfFirst { it.id == caret.field.columnId }
        val taken = state.allIds().toMutableSet()
        fun fresh() = engine.newId(taken).also { taken += it }
        val width = maxOf(target.columns.size, column + source.columns.size)
        val columns = List(width) { c -> target.columns.getOrNull(c) ?: TableColumn(fresh()) }
        val height = maxOf(target.rows.size, row + source.rows.size)
        val rows = List(height) { r ->
            val existing = target.rows.getOrNull(r)
            TableRow(
                existing?.id ?: fresh(),
                List(width) { c ->
                    source.rows.getOrNull(r - row)?.cells?.getOrNull(c - column) ?: existing?.cells?.getOrNull(c) ?: TableCell.EMPTY
                },
                existing?.raw,
            )
        }
        val updated = block.withBody(Body.Table(columns, rows))
        return Edit(state.withBlock(updated), EditKind.Structure)
    }

    /* Markdown and delimited text in (pasteText.ts) ------------------------------------------- */

    fun delimitedRows(text: String, delimiter: Char): List<List<String>>? {
        val rows = mutableListOf(mutableListOf<String>())
        val field = StringBuilder()
        var quoted = false
        var closed = false
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (quoted) {
                if (ch == '"' && text.getOrNull(index + 1) == '"') {
                    field.append('"')
                    index++
                } else if (ch == '"') {
                    quoted = false
                    closed = true
                } else {
                    field.append(ch)
                }
            } else if (ch == delimiter || ch == '\n') {
                rows.last() += field.toString()
                field.clear()
                closed = false
                if (ch == '\n') rows += mutableListOf<String>()
            } else if (ch == '"' && field.isEmpty() && !closed) {
                quoted = true
            } else if (closed || ch == '"') {
                return null
            } else {
                field.append(ch)
            }
            index++
        }
        if (quoted) return null
        rows.last() += field.toString()
        if (text.endsWith("\n")) rows.removeAt(rows.size - 1)
        return rows
    }

    /** Blocks for pasted plain text, or null when it is ordinary prose to insert as text. */
    fun parse(text: String, csv: Boolean = false, newId: () -> String): List<DocBlock>? {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        for (delimiter in if (csv) listOf(',') else listOf('\t', ',')) {
            if (!normalized.contains(delimiter) && !(csv && delimiter == ',')) continue
            val rows = delimitedRows(normalized, delimiter) ?: continue
            val width = rows.firstOrNull()?.size ?: 0
            if ((width > 1 || csv) && rows.all { it.size == width } && (csv || delimiter == '\t' || rows.size > 1)) {
                return listOf(grid(rows, List(width) { "none" }, markdown = false, newId))
            }
        }
        return markdownBlocks(normalized, newId)
    }

    private fun grid(rows: List<List<String>>, aligns: List<String>, markdown: Boolean, newId: () -> String): DocBlock {
        val taken = mutableSetOf<String>()
        fun fresh(): String {
            var id = newId()
            while (id in taken) id = newId()
            taken += id
            return id
        }
        val id = fresh()
        val columns = aligns.map { TableColumn(fresh(), it) }
        val tableRows = rows.map { cells ->
            TableRow(fresh(), aligns.indices.map { index ->
                val cell = cells.getOrNull(index) ?: ""
                TableCell(if (markdown) InlineMarkdown.parse(cell) else RichText.plain(cell))
            })
        }
        return DocBlock.create(id, BlockTypes.TABLE, body = Body.Table(columns, tableRows))
    }

    private fun pipeCells(line: String): List<String> {
        var body = line.trim().removePrefix("|")
        if (body.endsWith("|") && !body.endsWith("\\|")) body = body.dropLast(1)
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var index = 0
        while (index < body.length) {
            if (body[index] == '\\' && body.getOrNull(index + 1) == '|') {
                cell.append('|')
                index += 2
                continue
            }
            if (body[index] == '|') {
                cells += cell.toString().trim()
                cell.clear()
            } else {
                cell.append(body[index])
            }
            index++
        }
        cells += cell.toString().trim()
        return cells
    }

    private val SEPARATOR_CELL = Regex("^:?-{3,}:?$")

    private fun tableAt(lines: List<String>, index: Int, newId: () -> String): Pair<DocBlock, Int>? {
        val header = lines.getOrNull(index) ?: return null
        val separatorLine = lines.getOrNull(index + 1) ?: return null
        val separator = pipeCells(separatorLine)
        if (!header.contains('|') || !separator.all { SEPARATOR_CELL.matches(it) }) return null
        val cells = pipeCells(header)
        if (cells.size != separator.size) return null
        val aligns = separator.map {
            when {
                it.startsWith(":") && it.endsWith(":") -> "center"
                it.startsWith(":") -> "left"
                it.endsWith(":") -> "right"
                else -> "none"
            }
        }
        val rows = mutableListOf(cells)
        var next = index + 2
        while (next < lines.size && lines[next].contains('|')) {
            rows += pipeCells(lines[next])
            next++
        }
        return grid(rows, aligns, markdown = true, newId) to rows.size
    }

    private val HEADING = Regex("^(#{1,6})\\s+(.+)$")
    private val LIST = Regex("^(\\s*)([-+*]|\\d+[.)])\\s+(?:\\[([ xX])]\\s+)?(.*)$")
    private val QUOTE = Regex("^>\\s?")
    private val DIVIDER = Regex("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$")
    private val FENCE = Regex("^(`{3,}|~{3,})(\\S*)\\s*$")

    private fun textBlock(id: String, type: String, text: String, fields: List<Pair<String, JsonPrimitive>> = emptyList()) =
        DocBlock.create(id, type, fields, Body.Text(InlineMarkdown.parse(text)))

    private fun lineBlock(line: String, newId: () -> String): DocBlock? {
        HEADING.find(line)?.let { match ->
            return textBlock(newId(), BlockTypes.HEADING, match.groupValues[2], listOf("level" to JsonPrimitive(match.groupValues[1].length)))
        }
        LIST.find(line)?.let { match ->
            val task = match.groups[3]
            val style = when {
                task != null -> "task"
                match.groupValues[2].any { it.isDigit() } -> "numbered"
                else -> "bullet"
            }
            return textBlock(
                newId(),
                BlockTypes.LIST_ITEM,
                match.groupValues[4],
                listOf(
                    "style" to JsonPrimitive(style),
                    "depth" to JsonPrimitive(minOf(MAX_LIST_DEPTH, match.groupValues[1].length / 4)),
                    "checked" to JsonPrimitive(task?.value?.lowercase() == "x"),
                ),
            )
        }
        if (QUOTE.containsMatchIn(line)) return textBlock(newId(), BlockTypes.QUOTE, line.replaceFirst(QUOTE, ""))
        if (DIVIDER.matches(line)) return DocBlock.create(newId(), BlockTypes.DIVIDER, body = Body.Opaque)
        return null
    }

    private fun markdownBlocks(text: String, newId: () -> String): List<DocBlock>? {
        val lines = text.split('\n')
        val blocks = mutableListOf<DocBlock>()
        var recognized = false
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val fence = FENCE.find(line)
            val table = if (fence == null && line.trim() != "$$") tableAt(lines, index, newId) else null
            when {
                line.trim() == "$$" -> {
                    val code = mutableListOf<String>()
                    index++
                    while (index < lines.size && lines[index].trim() != "$$") code += lines[index++]
                    if (index >= lines.size) return null
                    blocks += DocBlock.create(
                        newId(),
                        BlockTypes.CODE,
                        listOf("language" to JsonPrimitive("math"), "displayMath" to JsonPrimitive(true)),
                        Body.Code(code.joinToString("\n")),
                    )
                    recognized = true
                }
                fence != null -> {
                    val marker = fence.groupValues[1]
                    val close = Regex("^${Regex.escape(marker[0].toString())}{${marker.length},}\\s*$")
                    val code = mutableListOf<String>()
                    index++
                    while (index < lines.size && !close.matches(lines[index])) code += lines[index++]
                    blocks += DocBlock.create(newId(), BlockTypes.CODE, listOf("language" to JsonPrimitive(fence.groupValues[2])), Body.Code(code.joinToString("\n")))
                    recognized = true
                }
                table != null -> {
                    blocks += table.first
                    index += table.second
                    recognized = true
                }
                line.isNotEmpty() -> {
                    val block = lineBlock(line, newId)
                    val parsed = InlineMarkdown.parse(line)
                    recognized = recognized || block != null || parsed != RichText.plain(line)
                    blocks += block ?: DocBlock.paragraph(newId(), parsed)
                }
            }
            index++
        }
        return if (recognized) blocks else null
    }
}
