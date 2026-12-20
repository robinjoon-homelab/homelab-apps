package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class EditKind {
    /** Only the selection moved: no history entry, nothing to emit. */
    Selection,

    /** Text typed into one field; consecutive typing merges into one undo step. */
    Typing,

    /** Anything else: its own undo step. */
    Structure,
}

/**
 * One command's result. [undoRule] is set when typing triggered a markdown rule: Backspace right after
 * goes back to that state, the typed text without the rule (Tiptap's undoInputRule).
 */
data class Edit(val state: EditorState, val kind: EditKind, val field: FieldRef? = null, val undoRule: EditorState? = null)

enum class TableOp { InsertRowAbove, InsertRowBelow, DeleteRow, MoveRowUp, MoveRowDown, InsertColumnLeft, InsertColumnRight, DeleteColumn, MoveColumnLeft, MoveColumnRight }

/**
 * Pure editing commands on [EditorState], following the web editor's rules (behavior.ts, commands.ts):
 * ids stay with the text they belong to, new blocks get new ids, changing a kind keeps the id.
 */
class EditorEngine(private val ids: IdSource = IdSource()) {
    fun newId(state: EditorState): String = ids.next(state.allIds())

    fun newId(taken: Set<String>): String = ids.next(taken)

    private fun unchanged(state: EditorState) = Edit(state, EditKind.Selection)

    /* Text input ------------------------------------------------------------------------------- */

    /**
     * Applies a text field's new value. Typed newlines split the block, a typed space after a markdown
     * prefix changes a paragraph's kind, and a multi-line insertion is pasted as blocks. [composing]
     * means an IME composition is open, so nothing structural happens.
     */
    fun changeText(state: EditorState, field: FieldRef, text: String, selStart: Int, selEnd: Int, composing: Boolean = false): Edit {
        val block = state.block(field.blockId) ?: return unchanged(state)
        val old = state.fieldText(field) ?: return unchanged(state)
        val selection = Selection.Caret(field, selStart.coerceIn(0, text.length), selEnd.coerceIn(0, text.length))
        if (old.text == text) {
            val keepMarks = state.caret?.let { it.field == field && it.min == selection.min && it.max == selection.max } == true
            return unchanged(state.copy(selection = selection, storedMarks = if (keepMarks) state.storedMarks else null))
        }
        val low = minOf(selection.start, selection.end)
        val high = maxOf(selection.start, selection.end)
        var prefix = 0
        val maxPrefix = minOf(old.length, text.length, low)
        while (prefix < maxPrefix && old.text[prefix] == text[prefix]) prefix++
        var suffix = 0
        val maxSuffix = minOf(old.length - prefix, text.length - maxOf(prefix, high))
        while (suffix < maxSuffix && old.text[old.length - 1 - suffix] == text[text.length - 1 - suffix]) suffix++
        val removedEnd = old.length - suffix
        val inserted = text.substring(prefix, text.length - suffix)

        if (block.isText && !field.isCell && inserted.contains('\n') && !composing) {
            val removed = old.replace(prefix, removedEnd, RichText.EMPTY)
            // Enter after an address links it, as typing a space does.
            val linked = if (inserted == "\n" && removedEnd == prefix) Autolink.linkWordBefore(removed, prefix) else removed
            val cleared = setFieldText(state, field, linked).copy(selection = Selection.Caret(field, prefix))
            if (inserted == "\n") return splitBlock(cleared)
            return Clipboard.paste(this, cleared, inserted, null)
        }
        if (block.body is Body.Code && inserted == "\n" && prefix == old.length && removedEnd == old.length &&
            old.text.endsWith("\n\n") && !composing
        ) {
            return exitCode(state, block)
        }
        val marks = if (block.body is Body.Code) 0 else state.storedMarks ?: inheritedMarks(old, prefix, removedEnd)
        val href = inheritedLink(old, prefix, removedEnd)
        val rich = old.replace(prefix, removedEnd, RichText.plain(inserted, marks, href))
        val next = setFieldText(state, field, rich).copy(selection = selection, storedMarks = state.storedMarks?.takeIf { inserted.isEmpty() })
        if (!composing && block.type == BlockTypes.PARAGRAPH && !field.isCell && removedEnd == prefix &&
            (inserted == " " || inserted == " ")
        ) {
            markdownShortcut(next, field, rich, prefix + 1)?.let { return it.copy(undoRule = next) }
        }
        val typedAt = prefix + inserted.length
        if (!composing && block.body !is Body.Code && removedEnd == prefix && inserted.isNotEmpty() && !inserted.contains('\n') &&
            selection.collapsed && selection.start == typedAt
        ) {
            val codeNearby = (prefix > 0 && old.bitsAt(prefix - 1) and Marks.CODE != 0) ||
                (prefix < old.length && old.bitsAt(prefix) and Marks.CODE != 0)
            InputRules.apply(rich, typedAt, codeNearby)?.let { applied ->
                val stored = inheritedMarks(applied.rich, applied.caret) and applied.mark.inv()
                val ruled = setFieldText(state, field, applied.rich)
                    .copy(selection = Selection.Caret(field, applied.caret), storedMarks = stored)
                return Edit(ruled, EditKind.Structure, field, undoRule = next)
            }
            if (inserted.last().isWhitespace()) {
                val linked = Autolink.linkWordBefore(rich, typedAt - 1)
                if (linked !== rich) return Edit(setFieldText(state, field, linked).copy(selection = selection, storedMarks = null), EditKind.Typing, field)
            }
        }
        return Edit(next, EditKind.Typing, field)
    }

    /** Marks a typed character takes: those of the character before it, else the one after. */
    fun inheritedMarks(text: RichText, start: Int, end: Int = start): Int = when {
        start > 0 && text.text[start - 1] != RichText.BREAK -> text.bitsAt(start - 1)
        end < text.length && text.text[end] != RichText.BREAK -> text.bitsAt(end)
        else -> 0
    }

    /** Links do not grow at their edges; text typed inside a link joins it. */
    private fun inheritedLink(text: RichText, start: Int, end: Int): String? {
        if (start == 0 || end >= text.length) return null
        val before = text.hrefAt(start - 1)
        return if (before != null && before == text.hrefAt(end)) before else null
    }

    fun setFieldText(state: EditorState, field: FieldRef, rich: RichText): EditorState {
        val block = state.block(field.blockId) ?: return state
        val updated = when (val body = block.body) {
            is Body.Text -> block.withText(rich)
            is Body.Code -> block.withBody(Body.Code(rich.text))
            is Body.Table -> {
                val column = body.columns.indexOfFirst { it.id == field.columnId }
                if (column < 0) return state
                block.withBody(
                    body.copy(
                        rows = body.rows.map { row ->
                            if (row.id != field.rowId) row else row.copy(cells = row.cells.mapIndexed { index, cell -> if (index == column) cell.copy(rich = rich) else cell })
                        },
                    ),
                )
            }
            Body.Opaque -> return state
        }
        return state.withBlock(updated)
    }

    /** Replaces the selection with [inserted], keeping its marks; used for paste and soft breaks. */
    fun insertRich(state: EditorState, inserted: RichText): Edit {
        val caret = state.caret ?: return unchanged(state)
        val old = state.fieldText(caret.field) ?: return unchanged(state)
        val block = state.block(caret.field.blockId) ?: return unchanged(state)
        val content = if (block.body is Body.Code) RichText.plain(inserted.text) else inserted
        val rich = old.replace(caret.min, caret.max, content)
        val next = setFieldText(state, caret.field, rich).copy(selection = Selection.Caret(caret.field, caret.min + content.length), storedMarks = null)
        return Edit(next, EditKind.Structure, caret.field)
    }

    /** Shift+Enter: a line break inside the block (`<br>` when saved). */
    fun insertLineBreak(state: EditorState): Edit {
        val caret = state.caret ?: return unchanged(state)
        val old = state.fieldText(caret.field) ?: return unchanged(state)
        val marks = state.storedMarks ?: inheritedMarks(old, caret.min, caret.max)
        return insertRich(state, RichText.plain("\n", marks))
    }

    private val shortcuts: List<Pair<Regex, (MatchResult) -> BlockKind>> = listOf(
        Regex("^(#{1,6})\\s$") to { m -> BlockKind.Heading(m.groupValues[1].length) },
        Regex("^[-*]\\s$") to { _ -> BlockKind.ListItem("bullet") },
        Regex("^\\d+\\.\\s$") to { _ -> BlockKind.ListItem("numbered") },
        Regex("^\\[([ xX]?)]\\s$") to { m -> BlockKind.ListItem("task", m.groupValues[1].lowercase() == "x") },
        Regex("^>\\s$") to { _ -> BlockKind.Quote },
        Regex("^```([\\w+#-]*)\\s$") to { m -> BlockKind.Code(m.groupValues[1]) },
    )

    private fun markdownShortcut(state: EditorState, field: FieldRef, rich: RichText, caret: Int): Edit? {
        val before = rich.text.substring(0, caret)
        for ((pattern, kind) in shortcuts) {
            val match = pattern.find(before) ?: continue
            val block = state.block(field.blockId) ?: return null
            val converted = block.withText(rich.slice(caret, rich.length)).convertTo(kind(match))
            return Edit(state.withBlock(converted).copy(selection = Selection.Caret(field, 0), storedMarks = null), EditKind.Structure, field)
        }
        return null
    }

    /* Enter and Backspace ---------------------------------------------------------------------- */

    /**
     * Enter. Ids stay with their text: Enter at the start inserts an empty block above, an empty list
     * item leaves the list, and the tail of a split moves to a new block.
     */
    fun splitBlock(state: EditorState): Edit {
        val caret = state.caret ?: return unchanged(state)
        val block = state.block(caret.field.blockId) ?: return unchanged(state)
        if (caret.field.isCell || block.body is Body.Code) return insertLineBreak(state)
        if (block.body !is Body.Text) return unchanged(state)
        val rich = block.rich
        val cleared = if (caret.collapsed) state else setFieldText(state, caret.field, rich.replace(caret.min, caret.max, RichText.EMPTY))
        val current = cleared.block(block.id) ?: return unchanged(state)
        val text = current.rich
        val at = caret.min
        val index = cleared.indexOf(block.id)
        val isList = current.type == BlockTypes.LIST_ITEM
        val newId = newId(cleared)
        if (at == 0 && text.length > 0) {
            val above = if (isList) listItem(newId, current.style, current.depth) else DocBlock.paragraph(newId)
            val blocks = cleared.blocks.toMutableList().apply { add(index, above) }
            return Edit(cleared.copy(blocks = blocks, selection = Selection.Caret(caret.field, 0), storedMarks = null), EditKind.Structure)
        }
        if (isList && text.length == 0) {
            val paragraph = current.convertTo(BlockKind.Paragraph)
            return Edit(cleared.withBlock(paragraph).copy(selection = Selection.Caret(caret.field, 0), storedMarks = null), EditKind.Structure)
        }
        val head = text.slice(0, at)
        val tail = text.slice(at, text.length)
        val next = when {
            isList -> listItem(newId, current.style, current.depth, tail)
            at == text.length -> DocBlock.paragraph(newId)
            else -> DocBlock.create(newId, current.type, sameKindFields(current), Body.Text(tail))
        }
        val blocks = cleared.blocks.toMutableList().apply {
            set(index, current.withText(head))
            add(index + 1, next)
        }
        return Edit(cleared.copy(blocks = blocks, selection = Selection.Caret(FieldRef(newId), 0), storedMarks = null), EditKind.Structure)
    }

    private fun sameKindFields(block: DocBlock) = when (block.type) {
        BlockTypes.HEADING -> listOf("level" to JsonPrimitive(block.level))
        BlockTypes.CALLOUT -> listOf("kind" to JsonPrimitive(block.kind))
        else -> emptyList()
    }

    fun listItem(id: String, style: String, depth: Int, text: RichText = RichText.EMPTY): DocBlock =
        DocBlock.create(
            id,
            BlockTypes.LIST_ITEM,
            listOf("style" to JsonPrimitive(style), "depth" to JsonPrimitive(depth), "checked" to JsonPrimitive(false)),
            Body.Text(text),
        )

    private fun exitCode(state: EditorState, block: DocBlock): Edit {
        val code = block.code.dropLast(2)
        val id = newId(state)
        val index = state.indexOf(block.id)
        val blocks = state.blocks.toMutableList().apply {
            set(index, block.withBody(Body.Code(code)))
            add(index + 1, DocBlock.paragraph(id))
        }
        return Edit(state.copy(blocks = blocks, selection = Selection.Caret(FieldRef(id), 0)), EditKind.Structure)
    }

    /**
     * Backspace with a collapsed caret at the start of a field. Returns null when the key should do its
     * normal deletion.
     */
    fun backspaceAtStart(state: EditorState): Edit? {
        val caret = state.caret ?: return null
        if (!caret.collapsed || caret.start != 0) return null
        val block = state.block(caret.field.blockId) ?: return null
        if (caret.field.isCell) return unchanged(state)
        val index = state.indexOf(block.id)
        val here = Selection.Caret(caret.field, 0)
        when (block.type) {
            BlockTypes.LIST_ITEM -> {
                val changed = if (block.depth > 0) block.withAttr("depth", JsonPrimitive(block.depth - 1)) else block.convertTo(BlockKind.Paragraph)
                return Edit(state.withBlock(changed).copy(selection = here), EditKind.Structure)
            }
            BlockTypes.HEADING, BlockTypes.QUOTE, BlockTypes.CALLOUT ->
                return Edit(state.withBlock(block.convertTo(BlockKind.Paragraph)).copy(selection = here), EditKind.Structure)
            BlockTypes.CODE -> {
                if (block.code.isNotEmpty() && index > 0) return unchanged(state)
                return Edit(state.withBlock(block.convertTo(BlockKind.Paragraph)).copy(selection = here), EditKind.Structure)
            }
        }
        if (block.body !is Body.Text) return null
        val previous = state.blocks.getOrNull(index - 1) ?: return unchanged(state)
        return joinBackward(state, block, previous)
    }

    private fun joinBackward(state: EditorState, block: DocBlock, previous: DocBlock): Edit {
        val blocks = state.blocks.toMutableList()
        val index = state.indexOf(block.id)
        when (val body = previous.body) {
            is Body.Text -> {
                blocks[index - 1] = previous.withText(body.rich + block.rich)
                blocks.removeAt(index)
                return Edit(state.copy(blocks = blocks, selection = Selection.Caret(FieldRef(previous.id), body.rich.length)), EditKind.Structure)
            }
            is Body.Code -> {
                blocks[index - 1] = previous.withBody(Body.Code(body.code + block.rich.text))
                blocks.removeAt(index)
                return Edit(state.copy(blocks = blocks, selection = Selection.Caret(FieldRef(previous.id), body.code.length)), EditKind.Structure)
            }
            is Body.Table -> {
                if (block.rich.length > 0) return Edit(state.copy(selection = Selection.Blocks(previous.id, previous.id)), EditKind.Selection)
                blocks.removeAt(index)
                val row = body.rows.last()
                val column = body.columns.last()
                val end = row.cells.last().rich.length
                return Edit(state.copy(blocks = blocks, selection = Selection.Caret(FieldRef(previous.id, row.id, column.id), end)), EditKind.Structure)
            }
            Body.Opaque -> {
                if (block.rich.length > 0) return Edit(state.copy(selection = Selection.Blocks(previous.id, previous.id)), EditKind.Selection)
                blocks.removeAt(index)
                return Edit(state.copy(blocks = blocks, selection = Selection.Blocks(previous.id, previous.id)), EditKind.Structure)
            }
        }
    }

    /** Delete with a collapsed caret at the end of a field: joins the next block in. Null for normal deletion. */
    fun deleteAtEnd(state: EditorState): Edit? {
        val caret = state.caret ?: return null
        val text = state.fieldText(caret.field) ?: return null
        if (!caret.collapsed || caret.start != text.length) return null
        if (caret.field.isCell) return unchanged(state)
        val block = state.block(caret.field.blockId) ?: return null
        val next = state.blocks.getOrNull(state.indexOf(block.id) + 1) ?: return unchanged(state)
        val blocks = state.blocks.toMutableList()
        val index = state.indexOf(block.id)
        val nextBody = next.body
        if (block.body is Body.Code) {
            if (nextBody !is Body.Text && nextBody !is Body.Code) return Edit(state.copy(selection = Selection.Blocks(next.id, next.id)), EditKind.Selection)
            val added = if (nextBody is Body.Code) nextBody.code else next.rich.text
            blocks[index] = block.withBody(Body.Code(block.code + added))
            blocks.removeAt(index + 1)
            return Edit(state.copy(blocks = blocks), EditKind.Structure)
        }
        return when (nextBody) {
            is Body.Text -> {
                blocks[index] = block.withText(block.rich + nextBody.rich)
                blocks.removeAt(index + 1)
                Edit(state.copy(blocks = blocks), EditKind.Structure)
            }
            else -> {
                if (text.length == 0) {
                    blocks.removeAt(index)
                    Edit(state.copy(blocks = blocks, selection = Selection.Blocks(next.id, next.id)), EditKind.Structure)
                } else {
                    Edit(state.copy(selection = Selection.Blocks(next.id, next.id)), EditKind.Selection)
                }
            }
        }
    }

    /* Kinds, depth, marks ---------------------------------------------------------------------- */

    /** Changes the kind of the caret's block or of every text block in a block selection, keeping ids. */
    fun convert(state: EditorState, kind: BlockKind): Edit {
        val targets = state.selectedBlockIds().toSet()
        if (targets.isEmpty()) return unchanged(state)
        var changed = false
        val blocks = state.blocks.map { block ->
            if (block.id in targets && (block.body is Body.Text || block.body is Body.Code) && !(state.caret?.field?.isCell ?: false)) {
                changed = true
                block.convertTo(kind)
            } else {
                block
            }
        }
        if (!changed) return unchanged(state)
        val selection = state.caret?.let { caret ->
            val length = blocks.first { it.id == caret.field.blockId }.let { if (it.body is Body.Code) it.code.length else it.rich.length }
            caret.copy(start = caret.start.coerceAtMost(length), end = caret.end.coerceAtMost(length))
        } ?: state.selection
        return Edit(state.copy(blocks = blocks, selection = selection), EditKind.Structure)
    }

    /** Tab and Shift+Tab on list items: depth stays within 0..5. */
    fun indent(state: EditorState, delta: Int): Edit {
        val targets = state.selectedBlockIds().toSet()
        var changed = false
        val blocks = state.blocks.map { block ->
            if (block.id in targets && block.type == BlockTypes.LIST_ITEM) {
                val depth = (block.depth + delta).coerceIn(0, MAX_LIST_DEPTH)
                if (depth != block.depth) {
                    changed = true
                    block.withAttr("depth", JsonPrimitive(depth))
                } else {
                    block
                }
            } else {
                block
            }
        }
        return if (changed) Edit(state.copy(blocks = blocks), EditKind.Structure) else unchanged(state)
    }

    fun setChecked(state: EditorState, blockId: String, checked: Boolean): Edit {
        val block = state.block(blockId) ?: return unchanged(state)
        if (block.type != BlockTypes.LIST_ITEM) return unchanged(state)
        return Edit(state.withBlock(block.withAttr("checked", JsonPrimitive(checked))), EditKind.Structure)
    }

    fun setAttr(state: EditorState, blockId: String, key: String, value: String): Edit {
        val block = state.block(blockId) ?: return unchanged(state)
        if (block.attrString(key) == value) return unchanged(state)
        return Edit(state.withBlock(block.withAttr(key, JsonPrimitive(value))), EditKind.Typing, FieldRef(blockId, "@$key"))
    }

    /**
     * The code block's language select: language and displayMath change together in one undo step, as the
     * web's updateAttributes({ language, displayMath: language === 'math' }) does; displayMath is only stored when true.
     */
    fun setCodeLanguage(state: EditorState, blockId: String, language: String): Edit {
        val block = state.block(blockId) ?: return unchanged(state)
        if (block.body !is Body.Code) return unchanged(state)
        val math = language == "math"
        if (block.attrString("language") == language && block.displayMath == math) return unchanged(state)
        val attrs = JsonObject(block.attrs - "displayMath" + ("language" to JsonPrimitive(language)) +
            (if (math) mapOf("displayMath" to JsonPrimitive(true)) else emptyMap()))
        return Edit(state.withBlock(block.copy(attrs = attrs, pristine = false)), EditKind.Structure)
    }

    /** Marks active at the caret or over the whole selection, for toolbar state. */
    fun activeMarks(state: EditorState): Int {
        val caret = state.caret ?: return 0
        val text = state.fieldText(caret.field) ?: return 0
        if (caret.collapsed) return state.storedMarks ?: inheritedMarks(text, caret.start)
        var marks = 0
        for (mark in listOf(Marks.BOLD, Marks.ITALIC, Marks.STRIKE, Marks.CODE)) {
            if (text.hasMark(caret.min, caret.max, mark)) marks = marks or mark
        }
        return marks
    }

    fun toggleMark(state: EditorState, mark: Int): Edit {
        val caret = state.caret ?: return unchanged(state)
        val block = state.block(caret.field.blockId) ?: return unchanged(state)
        if (block.body is Body.Code) return unchanged(state)
        val text = state.fieldText(caret.field) ?: return unchanged(state)
        if (caret.collapsed) {
            val current = state.storedMarks ?: inheritedMarks(text, caret.start)
            return unchanged(state.copy(storedMarks = current xor mark))
        }
        val on = !text.hasMark(caret.min, caret.max, mark)
        return Edit(setFieldText(state, caret.field, text.withMark(caret.min, caret.max, mark, on)), EditKind.Structure)
    }

    /** The link around the caret or selection start, with its extent. */
    fun linkAt(state: EditorState): Triple<Int, Int, String>? {
        val caret = state.caret ?: return null
        val text = state.fieldText(caret.field) ?: return null
        val probe = when {
            caret.min < text.length && text.hrefAt(caret.min) != null -> caret.min
            caret.min > 0 && text.hrefAt(caret.min - 1) != null -> caret.min - 1
            else -> return null
        }
        val href = text.hrefAt(probe) ?: return null
        var start = probe
        while (start > 0 && text.hrefAt(start - 1) == href) start--
        var end = probe + 1
        while (end < text.length && text.hrefAt(end) == href) end++
        return Triple(start, end, href)
    }

    /**
     * Sets or removes ([href] blank) a link on the selection, or on the whole link around a collapsed
     * caret. A collapsed caret outside a link inserts the address as linked text.
     */
    fun setLink(state: EditorState, href: String?): Edit {
        val caret = state.caret ?: return unchanged(state)
        val block = state.block(caret.field.blockId) ?: return unchanged(state)
        if (block.body is Body.Code) return unchanged(state)
        val text = state.fieldText(caret.field) ?: return unchanged(state)
        val value = href?.trim()?.takeIf { it.isNotEmpty() }
        val (start, end) = if (!caret.collapsed) caret.min to caret.max else linkAt(state)?.let { it.first to it.second } ?: (caret.start to caret.start)
        if (start == end) {
            if (value == null) return unchanged(state)
            return insertRich(state, RichText.plain(value, 0, value))
        }
        return Edit(setFieldText(state, caret.field, text.withLink(start, end, value)), EditKind.Structure)
    }

    /* Block insertion, moves and deletion ----------------------------------------------------- */

    /**
     * Puts a structured block in place of the caret's block when that is an empty paragraph, otherwise
     * after it, and makes sure a text block follows so typing can go on (commands.ts insertBlock).
     */
    fun insertBlock(state: EditorState, block: DocBlock): Edit {
        val blocks = state.blocks.toMutableList()
        val currentId = state.selectedBlockIds().lastOrNull()
        val current = currentId?.let { state.block(it) }
        val at = when {
            current == null -> blocks.size
            current.type == BlockTypes.PARAGRAPH && current.rich.length == 0 -> {
                blocks.removeAt(state.indexOf(current.id))
                state.indexOf(current.id)
            }
            else -> state.indexOf(current.id) + 1
        }
        blocks.add(at, block)
        var follower: String? = null
        if (blocks.getOrNull(at + 1)?.isText != true) {
            val id = ids.next(state.allIds() + block.id)
            blocks.add(at + 1, DocBlock.paragraph(id))
            follower = id
        }
        val selection = when (val body = block.body) {
            is Body.Text, is Body.Code -> Selection.Caret(FieldRef(block.id), 0)
            is Body.Table -> Selection.Caret(FieldRef(block.id, body.rows.first().id, body.columns.first().id), 0)
            Body.Opaque -> Selection.Caret(FieldRef(follower ?: blocks[at + 1].id), 0)
        }
        return Edit(state.copy(blocks = blocks, selection = selection, storedMarks = null), EditKind.Structure)
    }

    fun newTable(state: EditorState, columns: Int = 3, bodyRows: Int = 2): DocBlock {
        val taken = state.allIds().toMutableSet()
        fun fresh() = ids.next(taken).also { taken += it }
        val id = fresh()
        val cols = List(columns) { TableColumn(fresh()) }
        val rows = List(bodyRows + 1) { TableRow(fresh(), List(columns) { TableCell.EMPTY }) }
        return DocBlock.create(id, BlockTypes.TABLE, body = Body.Table(cols, rows))
    }

    fun newDivider(state: EditorState): DocBlock = DocBlock.create(newId(state), BlockTypes.DIVIDER, body = Body.Opaque)

    /** Moves the selected blocks (or the caret's block) one place up or down. */
    fun moveBlocks(state: EditorState, delta: Int): Edit {
        val selected = state.selectedBlockIds()
        if (selected.isEmpty()) return unchanged(state)
        val from = state.indexOf(selected.first())
        val to = state.indexOf(selected.last())
        val blocks = state.blocks.toMutableList()
        if (delta < 0 && from > 0) {
            val moved = blocks.removeAt(from - 1)
            blocks.add(to, moved)
        } else if (delta > 0 && to < blocks.size - 1) {
            val moved = blocks.removeAt(to + 1)
            blocks.add(from, moved)
        } else {
            return unchanged(state)
        }
        return Edit(state.copy(blocks = blocks), EditKind.Structure)
    }

    /** The block menu's 위로 이동 and 아래로 이동: swaps one block with its neighbour, the selection stays put. */
    fun moveBlock(state: EditorState, blockId: String, delta: Int): Edit {
        val from = state.indexOf(blockId)
        val to = from + delta
        if (from < 0 || to !in state.blocks.indices) return unchanged(state)
        val blocks = state.blocks.toMutableList().apply { add(to, removeAt(from)) }
        return Edit(state.copy(blocks = blocks), EditKind.Structure)
    }

    /** Dropping a dragged block: it lands before the block now at [index] (the block count means the end). */
    fun moveBlockTo(state: EditorState, blockId: String, index: Int): Edit {
        val from = state.indexOf(blockId)
        if (from < 0) return unchanged(state)
        val target = index.coerceIn(0, state.blocks.size)
        val to = if (target > from) target - 1 else target
        if (to == from) return unchanged(state)
        val blocks = state.blocks.toMutableList().apply { add(to, removeAt(from)) }
        return Edit(state.copy(blocks = blocks, selection = Selection.Blocks(blockId, blockId), storedMarks = null), EditKind.Structure)
    }

    /** The handle's + button: a paragraph after the block holding [text] ("/" opens the block menu), caret at its end. */
    fun insertParagraphAfter(state: EditorState, blockId: String, text: String = ""): Edit {
        val index = state.indexOf(blockId)
        if (index < 0) return unchanged(state)
        val paragraph = DocBlock.paragraph(newId(state), RichText.plain(text))
        val blocks = state.blocks.toMutableList().apply { add(index + 1, paragraph) }
        return Edit(state.copy(blocks = blocks, selection = Selection.Caret(FieldRef(paragraph.id), text.length), storedMarks = null), EditKind.Structure)
    }

    /** The block menu's 삭제. */
    fun deleteBlock(state: EditorState, blockId: String): Edit =
        if (state.block(blockId) == null) unchanged(state) else deleteBlocks(state.copy(selection = Selection.Blocks(blockId, blockId)))

    /**
     * Deletes the selected blocks. The caret goes to the start of the block that took their place, else
     * the end of the one before; with neither editable, an empty paragraph marks the spot so a paste
     * after a cut lands where the blocks were.
     */
    fun deleteBlocks(state: EditorState): Edit {
        val selected = state.selectedBlockIds().toSet()
        if (selected.isEmpty()) return unchanged(state)
        val first = state.blocks.indexOfFirst { it.id in selected }
        val blocks = state.blocks.filter { it.id !in selected }.toMutableList()
        val after = blocks.getOrNull(first)?.takeIf { it.body !is Body.Opaque }
        val before = blocks.getOrNull(first - 1)?.takeIf { it.body !is Body.Opaque }
        val selection = when {
            after != null -> caretAt(after, atEnd = false)
            before != null -> caretAt(before, atEnd = true)
            else -> {
                val paragraph = DocBlock.paragraph(newId(state))
                blocks.add(first, paragraph)
                Selection.Caret(FieldRef(paragraph.id), 0)
            }
        }
        return Edit(EditorState(blocks, selection), EditKind.Structure)
    }

    /** A caret at the start or end of a block, or the block itself when it has no text field. */
    fun caretAt(block: DocBlock, atEnd: Boolean): Selection = when (val body = block.body) {
        is Body.Text -> Selection.Caret(FieldRef(block.id), if (atEnd) body.rich.length else 0)
        is Body.Code -> Selection.Caret(FieldRef(block.id), if (atEnd) body.code.length else 0)
        is Body.Table -> {
            val row = if (atEnd) body.rows.last() else body.rows.first()
            val column = if (atEnd) body.columns.lastIndex else 0
            Selection.Caret(FieldRef(block.id, row.id, body.columns[column].id), if (atEnd) row.cells[column].rich.length else 0)
        }
        Body.Opaque -> Selection.Blocks(block.id, block.id)
    }

    /* Selection moves ------------------------------------------------------------------------ */

    /** Arrow past the first or last line: into the neighbouring block. */
    fun moveAcrossBlocks(state: EditorState, delta: Int): Edit {
        val current = state.selection ?: return unchanged(state)
        val id = when (current) {
            is Selection.Caret -> current.field.blockId
            is Selection.Blocks -> current.focus
            is Selection.Cells -> current.blockId
        }
        val target = state.blocks.getOrNull(state.indexOf(id) + delta) ?: return unchanged(state)
        return unchanged(state.copy(selection = caretAt(target, atEnd = delta < 0), storedMarks = null))
    }

    fun selectBlocks(state: EditorState, anchor: String, focus: String = anchor): Edit =
        unchanged(state.copy(selection = Selection.Blocks(anchor, focus), storedMarks = null))

    /** Shift+Arrow past the field edge or within a block selection: grows or shrinks it. */
    fun extendBlockSelection(state: EditorState, delta: Int): Edit {
        val (anchor, focus) = when (val current = state.selection) {
            is Selection.Blocks -> current.anchor to current.focus
            is Selection.Caret -> current.field.blockId to current.field.blockId
            is Selection.Cells -> current.blockId to current.blockId
            null -> return unchanged(state)
        }
        val next = state.blocks.getOrNull(state.indexOf(focus) + delta)?.id ?: focus
        return selectBlocks(state, anchor, next)
    }

    fun selectAllBlocks(state: EditorState): Edit =
        if (state.blocks.isEmpty()) unchanged(state) else selectBlocks(state, state.blocks.first().id, state.blocks.last().id)

    /* Tables ----------------------------------------------------------------------------------- */

    private class CellAt(val block: DocBlock, val table: Body.Table, val row: Int, val column: Int)

    /** The cell with the caret, or the focus cell of a cell selection: row and column edits act there. */
    private fun cellAt(state: EditorState): CellAt? {
        val field = when (val selection = state.selection) {
            is Selection.Caret -> selection.field.takeIf { it.isCell }
            is Selection.Cells -> FieldRef(selection.blockId, selection.focusRow, selection.focusColumn)
            else -> null
        } ?: return null
        val block = state.block(field.blockId) ?: return null
        val table = block.table ?: return null
        val row = table.rows.indexOfFirst { it.id == field.rowId }
        val column = table.columns.indexOfFirst { it.id == field.columnId }
        if (row < 0 || column < 0) return null
        return CellAt(block, table, row, column)
    }

    fun tableCell(state: EditorState): Pair<Int, Int>? = cellAt(state)?.let { it.row to it.column }

    /** The rectangle a cell selection covers, by index, or null when the table or a corner is gone. */
    class CellRange(val block: DocBlock, val table: Body.Table, val rows: IntRange, val columns: IntRange) {
        fun contains(row: Int, column: Int) = row in rows && column in columns
    }

    fun cellRange(state: EditorState, cells: Selection.Cells): CellRange? {
        val block = state.block(cells.blockId) ?: return null
        val table = block.table ?: return null
        fun row(id: String) = table.rows.indexOfFirst { it.id == id }.takeIf { it >= 0 }
        fun column(id: String) = table.columns.indexOfFirst { it.id == id }.takeIf { it >= 0 }
        val r1 = row(cells.anchorRow) ?: return null
        val r2 = row(cells.focusRow) ?: return null
        val c1 = column(cells.anchorColumn) ?: return null
        val c2 = column(cells.focusColumn) ?: return null
        return CellRange(block, table, minOf(r1, r2)..maxOf(r1, r2), minOf(c1, c2)..maxOf(c1, c2))
    }

    /** Drag across cells or Shift+click: a rectangle from the anchor cell to the focus cell (CellSelection). */
    fun selectCells(state: EditorState, anchor: FieldRef, focus: FieldRef): Edit {
        if (!anchor.isCell || !focus.isCell || anchor.blockId != focus.blockId) return unchanged(state)
        if (anchor == focus) {
            val length = state.fieldText(anchor)?.length ?: return unchanged(state)
            return unchanged(state.copy(selection = Selection.Caret(anchor, 0, length), storedMarks = null))
        }
        val cells = Selection.Cells(anchor.blockId, anchor.rowId!!, anchor.columnId!!, focus.rowId!!, focus.columnId!!)
        if (cellRange(state, cells) == null) return unchanged(state)
        return unchanged(state.copy(selection = cells, storedMarks = null))
    }

    /** Shift+Arrow past a cell edge, or within a cell selection: moves the focus cell by one. */
    fun extendCells(state: EditorState, rowDelta: Int, columnDelta: Int): Edit? {
        val at = cellAt(state) ?: return null
        val anchor = when (val selection = state.selection) {
            is Selection.Cells -> FieldRef(selection.blockId, selection.anchorRow, selection.anchorColumn)
            is Selection.Caret -> selection.field
            else -> return null
        }
        val row = at.table.rows.getOrNull(at.row + rowDelta) ?: return unchanged(state)
        val column = at.table.columns.getOrNull(at.column + columnDelta) ?: return unchanged(state)
        return selectCells(state, anchor, FieldRef(at.block.id, row.id, column.id))
    }

    /** Backspace or Delete on a cell selection empties those cells and keeps the table shape. */
    fun clearCells(state: EditorState): Edit {
        val cells = state.selection as? Selection.Cells ?: return unchanged(state)
        val range = cellRange(state, cells) ?: return unchanged(state)
        val rows = range.table.rows.mapIndexed { r, row ->
            row.copy(cells = row.cells.mapIndexed { c, cell -> if (range.contains(r, c)) TableCell.EMPTY else cell })
        }
        return Edit(state.withBlock(range.block.withBody(range.table.copy(rows = rows))), EditKind.Structure)
    }

    /** Row and column edits keep every row and column id (tableOps.ts); rows[0] stays the header. */
    fun tableOp(state: EditorState, op: TableOp): Edit {
        val at = cellAt(state) ?: return unchanged(state)
        val table = at.table
        val taken = state.allIds()
        var row = at.row
        var column = at.column
        val result: Body.Table = when (op) {
            TableOp.InsertRowAbove, TableOp.InsertRowBelow -> {
                row = maxOf(at.row + if (op == TableOp.InsertRowBelow) 1 else 0, 1)
                val rows = table.rows.toMutableList()
                rows.add(row.coerceAtMost(rows.size), TableRow(ids.next(taken), List(table.columns.size) { TableCell.EMPTY }))
                table.copy(rows = rows)
            }
            TableOp.DeleteRow -> {
                if (table.rows.size <= 1) return unchanged(state)
                row = maxOf(0, at.row - 1)
                table.copy(rows = table.rows.filterIndexed { index, _ -> index != at.row })
            }
            TableOp.MoveRowUp, TableOp.MoveRowDown -> {
                val target = at.row + if (op == TableOp.MoveRowDown) 1 else -1
                if (target !in table.rows.indices) return unchanged(state)
                row = target
                table.copy(rows = table.rows.toMutableList().apply { add(target, removeAt(at.row)) })
            }
            TableOp.InsertColumnLeft, TableOp.InsertColumnRight -> {
                column = at.column + if (op == TableOp.InsertColumnRight) 1 else 0
                val columns = table.columns.toMutableList().apply { add(column, TableColumn(ids.next(taken))) }
                table.copy(columns = columns, rows = table.rows.map { it.copy(cells = it.cells.toMutableList().apply { add(column, TableCell.EMPTY) }) })
            }
            TableOp.DeleteColumn -> {
                if (table.columns.size <= 1) return unchanged(state)
                column = maxOf(0, at.column - 1)
                table.copy(
                    columns = table.columns.filterIndexed { index, _ -> index != at.column },
                    rows = table.rows.map { it.copy(cells = it.cells.filterIndexed { index, _ -> index != at.column }) },
                )
            }
            TableOp.MoveColumnLeft, TableOp.MoveColumnRight -> {
                val target = at.column + if (op == TableOp.MoveColumnRight) 1 else -1
                if (target !in table.columns.indices) return unchanged(state)
                column = target
                table.copy(
                    columns = table.columns.toMutableList().apply { add(target, removeAt(at.column)) },
                    rows = table.rows.map { it.copy(cells = it.cells.toMutableList().apply { add(target, removeAt(at.column)) }) },
                )
            }
        }
        val updated = at.block.withBody(result)
        val field = FieldRef(updated.id, result.rows[row].id, result.columns[column].id)
        return Edit(state.withBlock(updated).copy(selection = Selection.Caret(field, 0)), EditKind.Structure)
    }

    /** Sets the alignment of the caret's column, or of every column a cell selection touches. */
    fun setColumnAlign(state: EditorState, align: String): Edit {
        val at = cellAt(state) ?: return unchanged(state)
        if (align !in COLUMN_ALIGNS) return unchanged(state)
        val targets = (state.selection as? Selection.Cells)?.let { cellRange(state, it)?.columns } ?: at.column..at.column
        val columns = at.table.columns.mapIndexed { index, column -> if (index in targets) column.copy(align = align) else column }
        return Edit(state.withBlock(at.block.withBody(at.table.copy(columns = columns))), EditKind.Structure)
    }

    /** Tab and Shift+Tab between cells; Tab in the last cell adds a row. */
    fun moveCell(state: EditorState, delta: Int): Edit {
        val at = cellAt(state) ?: return unchanged(state)
        val width = at.table.columns.size
        val position = at.row * width + at.column + delta
        if (position < 0) return unchanged(state)
        if (position >= at.table.rows.size * width) {
            val added = tableOp(state.copy(selection = Selection.Caret(FieldRef(at.block.id, at.table.rows.last().id, at.table.columns.last().id), 0)), TableOp.InsertRowBelow)
            val table = added.state.block(at.block.id)?.table ?: return added
            return added.copy(state = added.state.copy(selection = Selection.Caret(FieldRef(at.block.id, table.rows.last().id, table.columns.first().id), 0)))
        }
        val row = at.table.rows[position / width]
        val field = FieldRef(at.block.id, row.id, at.table.columns[position % width].id)
        return unchanged(state.copy(selection = Selection.Caret(field, 0, row.cells[position % width].rich.length)))
    }

    /** Arrow up or down out of a cell: the cell in the same column, or null past the table edge. */
    fun moveCellVertical(state: EditorState, delta: Int): Edit? {
        val at = cellAt(state) ?: return null
        val row = at.table.rows.getOrNull(at.row + delta) ?: return null
        val offset = if (delta < 0) row.cells[at.column].rich.length else 0
        return unchanged(state.copy(selection = Selection.Caret(FieldRef(at.block.id, row.id, at.table.columns[at.column].id), offset)))
    }

    /* External content ------------------------------------------------------------------------- */

    /** Takes content from outside (remote change, conflict choice, restore), keeping the selection where it still fits. */
    fun replaceContent(state: EditorState, blocks: List<DocBlock>): EditorState {
        val content = blocks.ifEmpty { listOf(DocBlock.paragraph(ids.next())) }
        val next = EditorState(content)
        val selection = when (val current = state.selection) {
            is Selection.Caret -> next.fieldText(current.field)?.let { text ->
                Selection.Caret(current.field, current.start.coerceAtMost(text.length), current.end.coerceAtMost(text.length))
            }
            is Selection.Blocks -> current.takeIf { next.block(it.anchor) != null && next.block(it.focus) != null }
            is Selection.Cells -> current.takeIf { cells -> cellRange(next, cells) != null }
            null -> null
        }
        return next.copy(selection = selection)
    }

    /** The editor always shows at least one block to type into. */
    fun initial(blocks: List<EditorBlock>): EditorState {
        val decoded = blocks.map(DocBlock::decode)
        return EditorState(decoded.ifEmpty { listOf(DocBlock.paragraph(ids.next())) })
    }
}
