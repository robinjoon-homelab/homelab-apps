package xyz.robinjoon.agentdocs.client.editor

/**
 * Where a comment points, in the server's anchor shapes. Text offsets count the stored plain text: inline
 * text is trimmed on save and a line break counts as one "\n", so they are not editor offsets.
 */
sealed interface CommentAnchor {
    val blockId: String

    data class Text(override val blockId: String, val start: Int, val end: Int, val quote: String) : CommentAnchor

    data class Cell(override val blockId: String, val rowId: String, val columnId: String, val quote: String) : CommentAnchor

    data class Block(override val blockId: String) : CommentAnchor
}

/**
 * A comment highlight. [start] and [end] are the server-resolved current range of a text anchor in stored
 * offsets; when they are null (detached) the whole block is highlighted instead, as on the web.
 */
data class ThreadMark(val threadId: String, val anchor: CommentAnchor, val start: Int? = null, val end: Int? = null)

/** How one thread shows in a field: a text range in editor offsets, or the whole block or cell. */
data class FieldHighlight(val threadId: String, val start: Int, val end: Int, val whole: Boolean)

object Anchors {
    /** The plain text a text block stores, which text anchors count against. */
    fun storedText(rich: RichText): String = InlineMarkdown.normalize(rich).text

    /** Leading characters that saving trims: whitespace and line breaks outside code. */
    fun leadingTrim(rich: RichText): Int {
        var lead = 0
        while (lead < rich.length && rich.text[lead].isWhitespace() && rich.bitsAt(lead) and Marks.CODE == 0) lead++
        return lead
    }

    /**
     * The anchor for the current selection, like the web: the cell inside a table, the block for a collapsed
     * caret, a selected block or a block without text, otherwise the selected text clamped to its block.
     * Null when the selected text is blank, where the web asks for a text selection.
     */
    fun forSelection(state: EditorState): CommentAnchor? {
        when (val selection = state.selection) {
            null -> return null
            is Selection.Blocks -> return CommentAnchor.Block(state.selectedBlockIds().firstOrNull() ?: return null)
            is Selection.Cells -> {
                val table = state.block(selection.blockId)?.table ?: return null
                return cell(selection.blockId, table, selection.anchorRow, selection.anchorColumn)
            }
            is Selection.Caret -> {
                val field = selection.field
                val block = state.block(field.blockId) ?: return null
                if (field.isCell) return cell(block.id, block.table ?: return null, field.rowId!!, field.columnId!!)
                if (selection.collapsed) return CommentAnchor.Block(block.id)
                return when (val body = block.body) {
                    is Body.Code -> textAnchor(block.id, body.code, selection.min, selection.max)
                    is Body.Text -> {
                        val text = storedText(body.rich)
                        val lead = leadingTrim(body.rich)
                        fun clamp(offset: Int) = (offset - lead).coerceIn(0, text.length)
                        textAnchor(block.id, text, clamp(selection.min), clamp(selection.max))
                    }
                    else -> CommentAnchor.Block(block.id)
                }
            }
        }
    }

    private fun cell(blockId: String, table: Body.Table, rowId: String, columnId: String): CommentAnchor.Cell? {
        val row = table.rows.firstOrNull { it.id == rowId } ?: return null
        val column = table.columns.indexOfFirst { it.id == columnId }
        val cell = row.cells.getOrNull(column) ?: return null
        return CommentAnchor.Cell(blockId, rowId, columnId, storedText(cell.rich))
    }

    private fun textAnchor(blockId: String, text: String, start: Int, end: Int): CommentAnchor.Text? {
        val quote = text.substring(start, end)
        if (quote.isBlank()) return null
        return CommentAnchor.Text(blockId, start, end, quote)
    }

    /**
     * The highlights of one field. Text ranges move from stored offsets back to editor offsets; a block
     * anchor, a detached text anchor or a non-text block highlights the whole field.
     */
    fun highlights(marks: List<ThreadMark>, block: DocBlock, field: FieldRef): List<FieldHighlight> {
        if (marks.isEmpty()) return emptyList()
        val result = mutableListOf<FieldHighlight>()
        for (mark in marks) {
            val anchor = mark.anchor
            if (anchor.blockId != block.id) continue
            when (anchor) {
                is CommentAnchor.Cell -> if (field.rowId == anchor.rowId && field.columnId == anchor.columnId) {
                    result += FieldHighlight(mark.threadId, 0, 0, whole = true)
                }
                is CommentAnchor.Block -> if (!field.isCell) result += FieldHighlight(mark.threadId, 0, 0, whole = true)
                is CommentAnchor.Text -> {
                    if (field.isCell) continue
                    val start = mark.start
                    val end = mark.end
                    val shift = (block.body as? Body.Text)?.rich?.let(::leadingTrim) ?: 0
                    val length = state(block)
                    if (start == null || end == null || block.body !is Body.Text && block.body !is Body.Code) {
                        result += FieldHighlight(mark.threadId, 0, 0, whole = true)
                    } else {
                        val from = (start + shift).coerceIn(0, length)
                        val to = (end + shift).coerceIn(0, length)
                        if (to > from) result += FieldHighlight(mark.threadId, from, to, whole = false)
                    }
                }
            }
        }
        return result
    }

    private fun state(block: DocBlock): Int = when (val body = block.body) {
        is Body.Text -> body.rich.length
        is Body.Code -> body.code.length
        else -> 0
    }
}
