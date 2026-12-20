package xyz.robinjoon.agentdocs.client.editor

import kotlin.random.Random

/** One editable text field: a text or code block, or a table cell when [rowId] and [columnId] are set. */
data class FieldRef(val blockId: String, val rowId: String? = null, val columnId: String? = null) {
    val isCell: Boolean get() = rowId != null && columnId != null
}

sealed interface Selection {
    /** A text range inside one field; [start] is the anchor and [end] the focus, as in a text field. */
    data class Caret(val field: FieldRef, val start: Int, val end: Int = start) : Selection {
        val min: Int get() = minOf(start, end)
        val max: Int get() = maxOf(start, end)
        val collapsed: Boolean get() = start == end
    }

    /** Whole blocks from [anchor] to [focus] in document order, either direction. */
    data class Blocks(val anchor: String, val focus: String) : Selection

    /**
     * A rectangle of cells in one table, from the anchor cell to the focus cell, by row and column ids so
     * it survives edits that move rows or columns.
     */
    data class Cells(
        val blockId: String,
        val anchorRow: String,
        val anchorColumn: String,
        val focusRow: String,
        val focusColumn: String,
    ) : Selection
}

/**
 * The editor's document. [storedMarks] are marks the user toggled with a collapsed caret; the next typed
 * characters take them.
 */
data class EditorState(
    val blocks: List<DocBlock>,
    val selection: Selection? = null,
    val storedMarks: Int? = null,
) {
    fun indexOf(id: String): Int = blocks.indexOfFirst { it.id == id }

    fun block(id: String): DocBlock? = blocks.firstOrNull { it.id == id }

    val caret: Selection.Caret? get() = selection as? Selection.Caret

    val caretBlock: DocBlock? get() = caret?.let { block(it.field.blockId) }

    /** Selected block ids in document order. A caret selects its own block. */
    fun selectedBlockIds(): List<String> = when (val current = selection) {
        is Selection.Blocks -> {
            val from = indexOf(current.anchor)
            val to = indexOf(current.focus)
            if (from < 0 || to < 0) emptyList() else blocks.subList(minOf(from, to), maxOf(from, to) + 1).map { it.id }
        }
        is Selection.Caret -> listOf(current.field.blockId)
        is Selection.Cells -> listOf(current.blockId)
        null -> emptyList()
    }

    /** The field's text in editing form; code is plain text without marks. */
    fun fieldText(field: FieldRef): RichText? {
        val block = block(field.blockId) ?: return null
        return when (val body = block.body) {
            is Body.Text -> if (field.isCell) null else body.rich
            is Body.Code -> if (field.isCell) null else RichText.plain(body.code)
            is Body.Table -> {
                val row = body.rows.firstOrNull { it.id == field.rowId } ?: return null
                val column = body.columns.indexOfFirst { it.id == field.columnId }
                row.cells.getOrNull(column)?.rich
            }
            Body.Opaque -> null
        }
    }

    /** Every id in the document: blocks, table rows and columns. Pasted copies must not reuse them. */
    fun allIds(): Set<String> = buildSet {
        for (block in blocks) {
            add(block.id)
            block.table?.let { table ->
                table.columns.forEach { add(it.id) }
                table.rows.forEach { add(it.id) }
            }
        }
    }

    fun withBlock(block: DocBlock): EditorState = copy(blocks = blocks.map { if (it.id == block.id) block else it })

    companion object {
        fun of(blocks: List<EditorBlock>): EditorState = EditorState(blocks.map(DocBlock::decode))
    }
}

/** New ids are 10 characters of `[a-z0-9]`, like the web editor's. */
class IdSource(private val random: Random = Random.Default) {
    fun next(taken: Set<String> = emptySet()): String {
        while (true) {
            val id = buildString { repeat(10) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
            if (id !in taken) return id
        }
    }

    private companion object {
        const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
    }
}
