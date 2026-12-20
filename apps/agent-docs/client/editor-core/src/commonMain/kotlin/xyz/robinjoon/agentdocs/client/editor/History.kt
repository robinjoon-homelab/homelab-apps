package xyz.robinjoon.agentdocs.client.editor

/**
 * Undo and redo over whole-document snapshots. Typing into the same field within [mergeWindowMs] of the
 * previous keystroke extends the last step, so one undo removes a burst of typing, not one syllable.
 */
class History(private val limit: Int = 200, private val mergeWindowMs: Long = 1000) {
    private class Entry(val before: EditorState, var after: EditorState, val field: FieldRef?, var at: Long)

    private val undo = ArrayDeque<Entry>()
    private val redo = ArrayDeque<Entry>()

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    fun record(before: EditorState, edit: Edit, nowMs: Long) {
        if (edit.kind == EditKind.Selection || before.blocks == edit.state.blocks) return
        redo.clear()
        val last = undo.lastOrNull()
        if (edit.kind == EditKind.Typing && last != null && last.field != null && last.field == edit.field &&
            nowMs - last.at <= mergeWindowMs
        ) {
            last.after = edit.state
            last.at = nowMs
            return
        }
        undo.addLast(Entry(before, edit.state, if (edit.kind == EditKind.Typing) edit.field else null, nowMs))
        while (undo.size > limit) undo.removeFirst()
    }

    /** The state to show after undoing, or null when there is nothing to undo. */
    fun undo(): EditorState? {
        val entry = undo.removeLastOrNull() ?: return null
        redo.addLast(entry)
        return entry.before
    }

    fun redo(): EditorState? {
        val entry = redo.removeLastOrNull() ?: return null
        undo.addLast(entry)
        return entry.after
    }

    /** Stops the current typing step from absorbing the next keystroke, e.g. after the caret moved away. */
    fun seal() {
        undo.lastOrNull()?.at = Long.MIN_VALUE / 2
    }

    fun clear() {
        undo.clear()
        redo.clear()
    }
}
