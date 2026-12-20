package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue

/** Text access the key handlers need, so they stay independent of the platform clipboard API. */
@androidx.compose.runtime.Stable
internal interface EditorClipboard {
    fun setText(text: String)
    fun getText(): String?
}

private val KeyEvent.isMod: Boolean get() = isMetaPressed || isCtrlPressed

private val HEADING_KEYS = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six)

/** Shortcuts shared by text fields and block selection. Returns true when handled. */
private fun EditorController.commonShortcut(event: KeyEvent, clipboard: EditorClipboard): Boolean {
    if (!event.isMod) return false
    when (event.key) {
        Key.Z -> {
            if (event.isShiftPressed) redo() else undo()
            return true
        }
        Key.Y -> {
            redo()
            return true
        }
        Key.C -> if (!event.isAltPressed && !event.isShiftPressed) {
            copy()?.let { clipboard.setText(it) } ?: return false
            return true
        }
        Key.X -> if (!event.isShiftPressed) {
            cut()?.let { clipboard.setText(it) } ?: return false
            return true
        }
        Key.V -> {
            clipboard.getText()?.let { paste(it) }
            return true
        }
        Key.DirectionUp, Key.DirectionDown -> if (event.isShiftPressed) {
            run { engine, state -> engine.moveBlocks(state, if (event.key == Key.DirectionUp) -1 else 1) }
            return true
        }
    }
    if (event.isAltPressed) {
        val level = HEADING_KEYS.indexOf(event.key)
        if (level >= 0) {
            run { engine, state -> engine.convert(state, BlockKind.Heading(level + 1)) }
            return true
        }
        if (event.key == Key.Zero) {
            run { engine, state -> engine.convert(state, BlockKind.Paragraph) }
            return true
        }
        if (event.key == Key.C) {
            run { engine, state -> engine.convert(state, BlockKind.Code()) }
            return true
        }
    }
    if (event.isShiftPressed) {
        val kind = when (event.key) {
            Key.Seven -> BlockKind.ListItem("numbered")
            Key.Eight -> BlockKind.ListItem("bullet")
            Key.Nine -> BlockKind.ListItem("task")
            Key.B -> BlockKind.Quote
            else -> null
        }
        if (kind != null) {
            run { engine, state -> engine.convert(state, kind) }
            return true
        }
    }
    return false
}

/**
 * Keys inside one text field. Enter and typed text arrive through the field's value instead, so soft
 * keyboards and IME composition behave the same as hardware keys.
 */
internal fun EditorController.handleFieldKey(
    field: FieldRef,
    event: KeyEvent,
    value: TextFieldValue,
    layout: TextLayoutResult?,
    clipboard: EditorClipboard,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val composing = value.composition != null
    if (composing) return false
    val open = suggestion()
    if (open != null && open.field == field) {
        val items = suggestionEntries(open)
        when (event.key) {
            Key.DirectionDown -> if (items.isNotEmpty()) {
                suggestionIndex = (suggestionIndex + 1) % items.size
                return true
            }
            Key.DirectionUp -> if (items.isNotEmpty()) {
                suggestionIndex = (suggestionIndex - 1 + items.size) % items.size
                return true
            }
            Key.Enter, Key.NumPadEnter, Key.Tab -> items.getOrNull(suggestionIndex.coerceAtMost(items.lastIndex))?.let {
                it.pick()
                return true
            }
            Key.Escape -> {
                dismissSuggestion(open)
                return true
            }
        }
    }
    // ⌘⌥M comments on the selection while reading and while editing (web handleKeyDown).
    if (event.isMod && event.isAltPressed && event.key == Key.M) {
        comment()
        return true
    }
    if (readOnly) return event.isMod && event.key == Key.C && copy()?.let { clipboard.setText(it) } != null
    if (commonShortcut(event, clipboard)) return true
    val selection = value.selection
    val collapsed = selection.collapsed
    val block = state.block(field.blockId)
    if (event.isMod) {
        when (event.key) {
            // Tiptap's mark shortcuts; there is no link shortcut because ⌘K opens the app's command palette.
            Key.B -> run { engine, state -> engine.toggleMark(state, Marks.BOLD) }
            Key.I -> run { engine, state -> engine.toggleMark(state, Marks.ITALIC) }
            Key.E -> run { engine, state -> engine.toggleMark(state, Marks.CODE) }
            Key.S -> if (event.isShiftPressed) run { engine, state -> engine.toggleMark(state, Marks.STRIKE) } else return false
            Key.Enter, Key.NumPadEnter -> run { engine, state -> engine.insertLineBreak(state) }
            Key.A -> {
                if (selection.min == 0 && selection.max == value.text.length) {
                    run { engine, state -> engine.selectAllBlocks(state) }
                    return true
                }
                return false
            }
            else -> return false
        }
        return true
    }
    when (event.key) {
        Key.Enter, Key.NumPadEnter -> if (event.isShiftPressed) {
            run { engine, state -> engine.insertLineBreak(state) }
            return true
        }
        Key.Backspace -> {
            if (collapsed && undoInputRule()) return true
            if (collapsed && selection.start == 0) {
                val edit = backspaceAtStart() ?: return false
                apply(edit)
                return true
            }
        }
        Key.Delete -> if (collapsed && selection.start == value.text.length) {
            val edit = deleteAtEnd() ?: return false
            apply(edit)
            return true
        }
        Key.Tab -> {
            when {
                field.isCell -> run { engine, state -> engine.moveCell(state, if (event.isShiftPressed) -1 else 1) }
                block?.type == BlockTypes.LIST_ITEM -> run { engine, state -> engine.indent(state, if (event.isShiftPressed) -1 else 1) }
                block?.type == BlockTypes.CODE && !event.isShiftPressed -> run { engine, state -> engine.insertRich(state, RichText.plain("  ")) }
            }
            return true
        }
        Key.Escape -> {
            run { engine, state -> engine.selectBlocks(state, field.blockId) }
            return true
        }
        Key.DirectionUp, Key.DirectionDown -> {
            val up = event.key == Key.DirectionUp
            val line = layout?.getLineForOffset(selection.end.coerceIn(0, value.text.length))
            val atEdge = if (layout == null) {
                if (up) selection.end == 0 else selection.end == value.text.length
            } else {
                if (up) line == 0 else line == layout.lineCount - 1
            }
            if (!atEdge) return false
            val delta = if (up) -1 else 1
            if (event.isShiftPressed) {
                if (field.isCell) {
                    select { engine, state -> engine.extendCells(state, delta, 0) ?: Edit(state, EditKind.Selection) }
                    return true
                }
                run { engine, state -> engine.extendBlockSelection(state, delta) }
                return true
            }
            if (field.isCell) {
                run { engine, state -> engine.moveCellVertical(state, delta) ?: engine.moveAcrossBlocks(state, delta) }
                return true
            }
            run { engine, state -> engine.moveAcrossBlocks(state, delta) }
            return true
        }
        Key.DirectionLeft -> if (event.isShiftPressed && field.isCell && selection.min == 0 && selection.max == value.text.length) {
            select { engine, state -> engine.extendCells(state, 0, -1) ?: Edit(state, EditKind.Selection) }
            return true
        } else if (!event.isShiftPressed && collapsed && selection.start == 0 && !field.isCell) {
            run { engine, state -> engine.moveAcrossBlocks(state, -1) }
            return true
        }
        Key.DirectionRight -> if (event.isShiftPressed && field.isCell && selection.max == value.text.length && (selection.min == 0 || value.text.isEmpty())) {
            select { engine, state -> engine.extendCells(state, 0, 1) ?: Edit(state, EditKind.Selection) }
            return true
        } else if (!event.isShiftPressed && collapsed && selection.start == value.text.length && !field.isCell) {
            run { engine, state ->
                val moved = engine.moveAcrossBlocks(state, 1)
                val caret = moved.state.caret
                // Arrow right lands at the start of the next block, not its end.
                if (caret != null && caret.field != field) moved.copy(state = moved.state.copy(selection = Selection.Caret(caret.field, 0))) else moved
            }
            return true
        }
    }
    return false
}

/** Keys while whole blocks are selected; the editor root has focus then. */
internal fun EditorController.handleBlockKey(event: KeyEvent, clipboard: EditorClipboard): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.isMod && event.isAltPressed && event.key == Key.M) {
        comment()
        return true
    }
    (state.selection as? Selection.Cells)?.let { return handleCellKey(event, it, clipboard) }
    val selection = state.selection as? Selection.Blocks ?: return false
    if (readOnly) return event.isMod && event.key == Key.C && copy()?.let { clipboard.setText(it) } != null
    if (commonShortcut(event, clipboard)) return true
    if (event.isMod && event.key == Key.A) {
        run { engine, state -> engine.selectAllBlocks(state) }
        return true
    }
    when (event.key) {
        Key.DirectionUp, Key.DirectionDown -> {
            val delta = if (event.key == Key.DirectionUp) -1 else 1
            run { engine, state ->
                if (event.isShiftPressed) {
                    engine.extendBlockSelection(state, delta)
                } else {
                    val target = state.blocks.getOrNull(state.indexOf(selection.focus) + delta)
                    if (target == null) Edit(state, EditKind.Selection) else engine.selectBlocks(state, target.id)
                }
            }
            return true
        }
        Key.Backspace, Key.Delete -> {
            run { engine, state -> engine.deleteBlocks(state) }
            return true
        }
        Key.Enter, Key.NumPadEnter -> {
            run { engine, state ->
                val block = state.block(selection.focus)
                if (block == null) Edit(state, EditKind.Selection) else Edit(state.copy(selection = engine.caretAt(block, atEnd = true)), EditKind.Selection)
            }
            return true
        }
        Key.Tab -> {
            run { engine, state -> engine.indent(state, if (event.isShiftPressed) -1 else 1) }
            return true
        }
        Key.Escape -> {
            run { engine, state ->
                val block = state.block(selection.focus)
                if (block == null) Edit(state, EditKind.Selection) else Edit(state.copy(selection = engine.caretAt(block, atEnd = true)), EditKind.Selection)
            }
            return true
        }
    }
    return false
}

/** Keys while a rectangle of table cells is selected; the editor root has focus then. */
private fun EditorController.handleCellKey(event: KeyEvent, cells: Selection.Cells, clipboard: EditorClipboard): Boolean {
    if (event.isMod && event.key == Key.C) return copy()?.also { clipboard.setText(it) } != null
    if (readOnly && event.key != Key.Escape && !event.isShiftPressed) return false
    if (commonShortcut(event, clipboard)) return true
    val focus = FieldRef(cells.blockId, cells.focusRow, cells.focusColumn)
    when (event.key) {
        Key.Backspace, Key.Delete -> {
            run { engine, state -> engine.clearCells(state) }
            return true
        }
        Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> {
            val (rows, columns) = when (event.key) {
                Key.DirectionUp -> -1 to 0
                Key.DirectionDown -> 1 to 0
                Key.DirectionLeft -> 0 to -1
                else -> 0 to 1
            }
            if (event.isShiftPressed) {
                select { engine, state -> engine.extendCells(state, rows, columns) ?: Edit(state, EditKind.Selection) }
            } else {
                apply(Edit(state.copy(selection = Selection.Caret(focus, 0)), EditKind.Selection))
            }
            return true
        }
        Key.Escape, Key.Enter, Key.NumPadEnter -> {
            apply(Edit(state.copy(selection = Selection.Caret(focus, 0)), EditKind.Selection))
            return true
        }
    }
    return false
}
