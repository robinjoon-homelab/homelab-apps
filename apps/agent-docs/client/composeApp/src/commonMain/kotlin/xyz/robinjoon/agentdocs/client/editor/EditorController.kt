package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.time.TimeSource

/** Link dialog contents: the field and range it applies to and the address being typed. */
internal data class LinkDraft(val selection: Selection.Caret, val href: String)

/** One row of the suggestion popup. */
internal class SuggestionEntry(val key: String, val label: String, val hint: String?, val pick: () -> Unit)

/**
 * Where fields and blocks are on screen, for the floating toolbars, the block handle and drag and drop.
 * Positions are kept outside snapshot state; [version] changes only when something really moves, and only
 * placement lambdas read it, so layout never feeds back into composition.
 */
@Stable
internal class EditorGeometry {
    private class Field(var coordinates: LayoutCoordinates? = null, var layout: TextLayoutResult? = null, var seen: Rect? = null)

    private val fields = HashMap<FieldRef, Field>()
    private val blocks = HashMap<String, Rect>()

    /** The block column every overlay is positioned in. */
    var area: LayoutCoordinates? = null

    var version by mutableIntStateOf(0)
        private set

    /**
     * Callers run inside layout (onTextLayout runs during measure); reading [version] there would make that
     * measure depend on its own write and lay out forever, so the increment does not record a read.
     */
    private fun moved() {
        Snapshot.withoutReadObservation { version++ }
    }

    fun setCoordinates(field: FieldRef, coordinates: LayoutCoordinates) {
        val entry = fields.getOrPut(field) { Field() }
        entry.coordinates = coordinates
        val bounds = area?.takeIf { it.isAttached && coordinates.isAttached }?.localBoundingBoxOf(coordinates, clipBounds = false)
        if (bounds != entry.seen) {
            entry.seen = bounds
            moved()
        }
    }

    fun setLayout(field: FieldRef, layout: TextLayoutResult) {
        val entry = fields.getOrPut(field) { Field() }
        if (entry.layout === layout) return
        entry.layout = layout
        moved()
    }

    fun remove(field: FieldRef) {
        fields.remove(field)
    }

    fun setBlock(id: String, bounds: Rect) {
        if (blocks[id] != bounds) {
            blocks[id] = bounds
            moved()
        }
    }

    fun removeBlock(id: String) {
        blocks.remove(id)
    }

    fun block(id: String): Rect? = blocks[id]

    /** The caret rectangle at [offset] of [field], in [area] coordinates. */
    fun caretRect(field: FieldRef, offset: Int): Rect? {
        val entry = fields[field] ?: return null
        val coordinates = entry.coordinates?.takeIf { it.isAttached } ?: return null
        val root = area?.takeIf { it.isAttached } ?: return null
        val layout = entry.layout ?: return null
        val rect = layout.getCursorRect(offset.coerceIn(0, layout.layoutInput.text.length))
        return Rect(root.localPositionOf(coordinates, rect.topLeft), Size(rect.width, rect.height))
    }

    /** The field's own box in [area] coordinates. */
    fun fieldRect(field: FieldRef): Rect? {
        val coordinates = fields[field]?.coordinates?.takeIf { it.isAttached } ?: return null
        val root = area?.takeIf { it.isAttached } ?: return null
        return root.localBoundingBoxOf(coordinates, clipBounds = false)
    }

    /** The block under a pointer at [y]: the one whose box, with the gap above it, holds y; past the end, the last. */
    fun blockAt(ids: List<String>, y: Float): String? {
        var previousBottom = Float.NEGATIVE_INFINITY
        var last: String? = null
        for (id in ids) {
            val rect = blocks[id] ?: continue
            if (y >= minOf(rect.top, previousBottom) && y < rect.bottom) return id
            if (last == null && y < rect.top) return id
            previousBottom = rect.bottom
            last = id
        }
        return last
    }

    /** Where a block dragged to [y] lands: before the first block whose middle is below y, else the end. */
    fun dropIndex(ids: List<String>, y: Float): Int {
        ids.forEachIndexed { index, id ->
            val rect = blocks[id] ?: return@forEachIndexed
            if (y < rect.center.y) return index
        }
        return ids.size
    }

    /** The y of the drop line for [index]: the top of that block, or the bottom of the last. */
    fun dropLine(ids: List<String>, index: Int): Float? =
        ids.getOrNull(index)?.let { blocks[it]?.top } ?: ids.lastOrNull()?.let { blocks[it]?.bottom }
}

/**
 * Holds one document's editing session: the engine state, undo history, the editor's own clipboard
 * payload, focus requests and the state of the floating controls. Every content change is emitted to
 * the host at once.
 */
@Stable
internal class EditorController(initial: List<EditorBlock>, private val engine: EditorEngine = EditorEngine()) {
    var state by mutableStateOf(engine.initial(initial))
        private set
    var onChange: (List<EditorBlock>) -> Unit = {}
    var readOnly by mutableStateOf(false)
    var host by mutableStateOf(EditorHost())

    /** Platform actions the composition provides: external links, attachment download and media insertion. */
    var openUri: (String) -> Unit = {}
    var downloadAsset: (String, String) -> Unit = { _, _ -> }
    var insertMedia: ((String) -> Unit)? = null

    val geometry = EditorGeometry()

    private val history = History()
    private val recent = ArrayDeque<List<EditorBlock>>().apply { addLast(initial) }
    private val clock = TimeSource.Monotonic.markNow()

    /** The state a markdown rule produced and the plain typed state Backspace goes back to. */
    private var ruleUndo: Pair<EditorState, EditorState>? = null

    /** Bumped on every history change so undo and redo state recomposes. */
    var historyVersion by mutableIntStateOf(0)
        private set
    val canUndo: Boolean get() = historyVersion >= 0 && history.canUndo
    val canRedo: Boolean get() = historyVersion >= 0 && history.canRedo

    /** The editor's last copy; pasting the same text brings back blocks and marks exactly. */
    var clip: Clip? = null

    /** The field that has keyboard focus, as reported by the fields themselves. */
    var focusedField by mutableStateOf<FieldRef?>(null)
    var focusTarget by mutableStateOf<FieldRef?>(null)
    var rootFocusRequests by mutableIntStateOf(0)
        private set

    var suggestionIndex by mutableIntStateOf(0)
    var suggestionDismissed by mutableStateOf<Pair<FieldRef, Int>?>(null)

    /** The last `[[` search: its query, results, and whether it is still running. */
    var docResults by mutableStateOf<Pair<String, List<DocLinkSuggestion>>?>(null)
    var linkDraft by mutableStateOf<LinkDraft?>(null)

    /** The block under the pointer, the block whose menu is open and the block being dragged with its drop index. */
    var hoveredBlock by mutableStateOf<String?>(null)
    var menuBlock by mutableStateOf<String?>(null)
    var dragging by mutableStateOf<String?>(null)
    var dropIndex by mutableStateOf<Int?>(null)

    private fun now(): Long = clock.elapsedNow().inWholeMilliseconds

    fun apply(edit: Edit) {
        val before = state
        if (edit.state == before) return
        state = edit.state
        ruleUndo = edit.undoRule?.let { edit.state to it }
        if (edit.kind == EditKind.Selection || before.blocks == edit.state.blocks) {
            history.seal()
        } else {
            history.record(before, edit, now())
            emit()
        }
        followSelection()
    }

    fun run(command: (EditorEngine, EditorState) -> Edit) {
        if (readOnly) return
        apply(command(engine, state))
    }

    /** Selection moves that also work while reading, such as selecting cells to copy or comment on. */
    fun select(command: (EditorEngine, EditorState) -> Edit) {
        val edit = command(engine, state)
        if (edit.kind == EditKind.Selection) apply(edit)
    }

    private fun emit() {
        val blocks = state.blocks.map { it.editorBlock }
        recent.addLast(blocks)
        while (recent.size > 32) recent.removeFirst()
        historyVersion++
        onChange(blocks)
    }

    /** Lists the editor emitted are its own echo; anything else replaces the content. */
    fun syncExternal(blocks: List<EditorBlock>) {
        if (recent.any { it === blocks } || recent.any { it == blocks }) return
        state = engine.replaceContent(state, blocks.map(DocBlock::decode))
        ruleUndo = null
        history.clear()
        recent.clear()
        recent.addLast(blocks)
        historyVersion++
    }

    fun undo() {
        if (readOnly) return
        history.undo()?.let { restore(it) }
    }

    fun redo() {
        if (readOnly) return
        history.redo()?.let { restore(it) }
    }

    private fun restore(target: EditorState) {
        state = target
        ruleUndo = null
        emit()
        followSelection()
    }

    /** Backspace right after a markdown rule brings back the typed text (Tiptap undoInputRule). */
    fun undoInputRule(): Boolean {
        val (after, before) = ruleUndo ?: return false
        if (state !== after || readOnly) return false
        apply(Edit(before, EditKind.Structure))
        return true
    }

    /** Moves keyboard focus to wherever the selection now is. */
    private fun followSelection() {
        when (val selection = state.selection) {
            is Selection.Caret -> if (selection.field != focusedField) focusTarget = selection.field
            is Selection.Blocks, is Selection.Cells -> if (focusedField != null || rootFocusRequests == 0) rootFocusRequests++
            null -> Unit
        }
    }

    fun requestRootFocus() {
        rootFocusRequests++
    }

    /* Text fields ----------------------------------------------------------------------------- */

    fun onFieldFocused(field: FieldRef, value: TextFieldValue) {
        focusedField = field
        if (state.caret?.field == field) return
        apply(Edit(state.copy(selection = Selection.Caret(field, value.selection.start, value.selection.end), storedMarks = null), EditKind.Selection))
    }

    fun onFieldBlurred(field: FieldRef) {
        if (focusedField == field) focusedField = null
    }

    fun onFieldDisposed(field: FieldRef) {
        if (focusedField == field) focusedField = null
        if (state.caret?.field == field && focusedField == null) focusTarget = field
    }

    fun onFieldChange(field: FieldRef, value: TextFieldValue) {
        if (readOnly) {
            // Reading: only the selection moves, so text can be selected for a comment or a copy.
            if (state.fieldText(field)?.text == value.text) {
                apply(Edit(state.copy(selection = Selection.Caret(field, value.selection.start, value.selection.end), storedMarks = null), EditKind.Selection))
            }
            return
        }
        val composing = value.composition != null
        val open = suggestion()
        val current = state.fieldText(field)
        if (open != null && !composing && current != null && open.field == field &&
            value.selection.start in 1..current.length + 1 &&
            value.text == current.text.substring(0, value.selection.start - 1) + "\n" + current.text.substring(value.selection.start - 1)
        ) {
            // The soft keyboard's Enter picks the highlighted suggestion instead of splitting the block.
            suggestionEntries(open).getOrNull(suggestionIndex)?.let { it.pick(); return }
        }
        apply(engine.changeText(state, field, value.text, value.selection.start, value.selection.end, composing))
    }

    /* Suggestions: "/" blocks, "[[" document links, "@" mentions ----------------------------- */

    fun suggestion(): SuggestionQuery? {
        if (readOnly) return null
        val query = Suggestions.query(state) ?: return null
        if (query.kind == SuggestionKind.DocLink && host.searchDocuments == null) return null
        if (suggestionDismissed == query.field to query.start) return null
        return query
    }

    fun slashQuery(): SlashQuery? = suggestion()?.takeIf { it.kind == SuggestionKind.Slash }?.let { SlashQuery(it.field, it.start, it.query) }

    fun suggestionEntries(query: SuggestionQuery): List<SuggestionEntry> = when (query.kind) {
        SuggestionKind.Slash -> SlashMenu.filter(query.query).map { item -> SuggestionEntry(item.key, item.label, item.hint) { pickSlash(item) } }
        SuggestionKind.Mention -> Suggestions.filterMentionLogins(host.mentionLogins, query.query).map { login ->
            SuggestionEntry(login, "@$login", null) { pickSuggestion(query) { e, s -> Suggestions.insertMention(e, s, query, login) } }
        }
        SuggestionKind.DocLink -> docResults?.takeIf { it.first == query.query }?.second.orEmpty().take(8).map { hit ->
            SuggestionEntry(hit.documentId, hit.title, hit.spaceName) {
                pickSuggestion(query) { e, s -> Suggestions.insertDocLink(e, s, query, hit.documentId, hit.title) }
            }
        }
    }

    private fun pickSuggestion(query: SuggestionQuery, command: (EditorEngine, EditorState) -> Edit) {
        if (suggestion() != query) return
        suggestionIndex = 0
        run(command)
    }

    /** Runs a "/" item; a media item (image, mockup, file, drawing) hands over to the media integration. */
    fun pickSlash(item: SlashItem) {
        val query = slashQuery() ?: return
        suggestionIndex = 0
        apply(SlashMenu.apply(engine, state, query, item))
        (item.action as? SlashAction.Media)?.let { insertMedia?.invoke(it.kind) }
    }

    fun dismissSuggestion(query: SuggestionQuery) {
        suggestionDismissed = query.field to query.start
    }

    /* Clipboard ------------------------------------------------------------------------------- */

    fun copy(): String? {
        val copied = Clipboard.copy(state) ?: return null
        clip = copied
        return copied.text
    }

    fun cut(): String? {
        if (readOnly) return copy()
        val (copied, edit) = Clipboard.cut(engine, state) ?: return null
        clip = copied
        apply(edit)
        return copied.text
    }

    fun paste(text: String) {
        if (readOnly || text.isEmpty()) return
        apply(Clipboard.paste(engine, state, text, clip))
    }

    /* Block handle ----------------------------------------------------------------------------- */

    /** Shift-click extends a block selection; a plain click selects the one block (ProseMirror node selection). */
    fun selectBlock(blockId: String, extend: Boolean) {
        val current = state.selection
        if (extend && current != null) {
            val anchor = when (current) {
                is Selection.Blocks -> current.anchor
                is Selection.Caret -> current.field.blockId
                is Selection.Cells -> current.blockId
            }
            apply(engine.selectBlocks(state, anchor, blockId))
            return
        }
        apply(engine.selectBlocks(state, blockId))
    }

    fun insertBelow(blockId: String) = run { e, s -> e.insertParagraphAfter(s, blockId, "/") }

    fun moveBlock(blockId: String, delta: Int) = run { e, s -> e.moveBlock(s, blockId, delta) }

    fun deleteBlock(blockId: String) = run { e, s -> e.deleteBlock(s, blockId) }

    fun drop(blockId: String, index: Int) = run { e, s -> e.moveBlockTo(s, blockId, index) }

    /** Clicking below the last block puts the caret at the end, adding a paragraph after a structured block. */
    fun focusEnd() {
        val last = state.blocks.lastOrNull() ?: return
        if (last.isText || readOnly) {
            apply(Edit(state.copy(selection = engine.caretAt(last, atEnd = true)), EditKind.Selection))
            return
        }
        val paragraph = DocBlock.paragraph(engine.newId(state))
        apply(Edit(state.copy(blocks = state.blocks + paragraph, selection = Selection.Caret(FieldRef(paragraph.id), 0)), EditKind.Structure))
    }

    /* Tables ------------------------------------------------------------------------------------ */

    /** Dragging from one cell into another, or Shift+click: a rectangle of cells. */
    fun selectCells(anchor: FieldRef, focus: FieldRef) = select { e, s -> e.selectCells(s, anchor, focus) }

    fun tableOp(op: TableOp) = run { e, s -> e.tableOp(s, op) }

    fun setColumnAlign(align: String) = run { e, s -> e.setColumnAlign(s, align) }

    /* Comments and links ------------------------------------------------------------------------ */

    /** 댓글 or ⌘⌥M: comments on the selection, or re-anchors the thread being moved. */
    fun comment() {
        if (host.onComment == null && !host.reanchoring) return
        val anchor = Anchors.forSelection(state)
        if (anchor == null) {
            host.onMessage("댓글을 달 텍스트를 선택하세요.")
            return
        }
        if (host.reanchoring) host.onReanchor(anchor) else host.onComment?.invoke(anchor)
    }

    fun commentOnBlock(blockId: String) {
        host.onComment?.invoke(CommentAnchor.Block(blockId))
    }

    fun commentOnCell(field: FieldRef) {
        Anchors.forSelection(state.copy(selection = Selection.Caret(field, 0)))?.let { host.onComment?.invoke(it) }
    }

    /** `doc:` opens the document, `asset:` saves the attachment, anything else opens outside the app. */
    fun followLink(href: String, label: String) {
        when {
            href.startsWith("doc:") -> host.onOpenDocument(href.removePrefix("doc:"))
            href.startsWith("asset:") -> downloadAsset(href, label)
            else -> openUri(href)
        }
    }

    /** The selection toolbar's link button: removes an active link, otherwise asks for an address. */
    fun toggleLink() {
        val caret = state.caret ?: return
        if (engine.linkAt(state) != null) {
            run { e, s -> e.setLink(s, null) }
            return
        }
        linkDraft = LinkDraft(caret, "https://")
    }

    fun applyLink(href: String?) {
        val draft = linkDraft ?: return
        linkDraft = null
        val value = href?.trim()
        if (value.isNullOrEmpty() || value == "https://") return
        apply(engine.setLink(state.copy(selection = draft.selection), value))
    }

    fun backspaceAtStart(): Edit? = engine.backspaceAtStart(state)

    fun deleteAtEnd(): Edit? = engine.deleteAtEnd(state)

    val activeMarks: Int get() = engine.activeMarks(state)

    fun linkActive(): Boolean = engine.linkAt(state) != null

    val tableCell: Pair<Int, Int>? get() = engine.tableCell(state)

    fun ordinals(): Map<String, Int> = listOrdinals(state.blocks)
}
