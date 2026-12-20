package xyz.robinjoon.agentdocs.client.editor

/**
 * Numbers for numbered list items (listOrdinals.ts): a non-list block restarts every level, a shallower
 * item restarts deeper levels, and a bullet or task item at the same depth restarts that level.
 */
fun listOrdinals(blocks: List<DocBlock>): Map<String, Int> {
    val ordinals = HashMap<String, Int>()
    var counters = mutableListOf<Int>()
    for (block in blocks) {
        if (block.type != BlockTypes.LIST_ITEM) {
            counters = mutableListOf()
            continue
        }
        val depth = block.depth
        counters = counters.take(depth + 1).toMutableList()
        while (counters.size <= depth) counters += 0
        if (block.style != "numbered") {
            counters[depth] = 0
            continue
        }
        counters[depth] += 1
        ordinals[block.id] = counters[depth]
    }
    return ordinals
}

/** One entry of the "/" menu and of the block kind menu. */
data class SlashItem(val key: String, val label: String, val aliases: List<String>, val hint: String? = null, val action: SlashAction)

sealed interface SlashAction {
    data class Convert(val kind: BlockKind) : SlashAction

    data object Table : SlashAction

    data object Divider : SlashAction

    /** Picks a file or opens the drawing editor; the host's media integration does the rest ([kind]: image, mockup, file, drawing). */
    data class Media(val kind: String) : SlashAction
}

/** The typed `/query` before the caret: [start] is the slash's offset. */
data class SlashQuery(val field: FieldRef, val start: Int, val query: String)

object SlashMenu {
    /** The web "/" menu (slashItems.ts), in the same order. */
    val items: List<SlashItem> = (1..6).map { level ->
        SlashItem("h$level", "제목 $level", listOf("h$level", "heading", "제목"), "#".repeat(level), SlashAction.Convert(BlockKind.Heading(level)))
    } + listOf(
        SlashItem("bullet", "목록", listOf("list", "bullet", "ul"), "-", SlashAction.Convert(BlockKind.ListItem("bullet"))),
        SlashItem("numbered", "번호 목록", listOf("numbered", "ol", "number"), "1.", SlashAction.Convert(BlockKind.ListItem("numbered"))),
        SlashItem("task", "체크리스트", listOf("todo", "task", "check"), "[ ]", SlashAction.Convert(BlockKind.ListItem("task"))),
        SlashItem("quote", "인용", listOf("quote", "blockquote"), ">", SlashAction.Convert(BlockKind.Quote)),
        SlashItem("callout", "콜아웃", listOf("callout", "note", "tip", "warning"), null, SlashAction.Convert(BlockKind.Callout("note"))),
        SlashItem("code", "코드", listOf("code", "pre"), "```", SlashAction.Convert(BlockKind.Code(""))),
        SlashItem("mermaid", "다이어그램", listOf("mermaid", "diagram", "chart"), null, SlashAction.Convert(BlockKind.Code("mermaid"))),
        SlashItem("table", "표", listOf("table", "grid"), null, SlashAction.Table),
        SlashItem("mockup", "시안", listOf("mockup", "html"), null, SlashAction.Media("mockup")),
        SlashItem("drawing", "손그림", listOf("drawing", "excalidraw", "sketch", "그림"), null, SlashAction.Media("drawing")),
        SlashItem("attachment", "파일 첨부", listOf("file", "attachment", "pdf"), null, SlashAction.Media("file")),
        SlashItem("math", "수식", listOf("math", "latex"), null, SlashAction.Convert(BlockKind.Code("math", displayMath = true))),
        SlashItem("image", "이미지", listOf("image", "img", "picture", "사진"), null, SlashAction.Media("image")),
        SlashItem("divider", "구분선", listOf("divider", "hr", "line", "---"), "---", SlashAction.Divider),
    )

    fun filter(query: String): List<SlashItem> {
        val needle = query.trim().lowercase()
        return items.filter { item -> needle.isEmpty() || item.label.contains(needle) || item.aliases.any { it.startsWith(needle) } }
    }

    /** A slash at the start of a top-level paragraph line, followed by a query without spaces, right before the caret. */
    fun query(state: EditorState): SlashQuery? {
        val match = Suggestions.match(state, SuggestionKind.Slash) ?: return null
        return SlashQuery(match.field, match.start, match.query)
    }

    /** Removes the typed `/query` and runs the item. A media item only removes the query; the host then picks a file. */
    fun apply(engine: EditorEngine, state: EditorState, query: SlashQuery, item: SlashItem): Edit {
        val text = state.fieldText(query.field) ?: return Edit(state, EditKind.Selection)
        val end = (query.start + 1 + query.query.length).coerceAtMost(text.length)
        val cleared = engine.setFieldText(state, query.field, text.replace(query.start, end, RichText.EMPTY))
            .copy(selection = Selection.Caret(query.field, query.start), storedMarks = null)
        val edit = when (val action = item.action) {
            is SlashAction.Convert -> engine.convert(cleared, action.kind)
            SlashAction.Table -> engine.insertBlock(cleared, engine.newTable(cleared))
            SlashAction.Divider -> engine.insertBlock(cleared, engine.newDivider(cleared))
            is SlashAction.Media -> Edit(cleared, EditKind.Structure)
        }
        return if (edit.state === cleared) Edit(cleared, EditKind.Structure) else edit.copy(kind = EditKind.Structure)
    }
}

/** The three inline suggestion menus of the web editor (suggestions.tsx), with the popup title each shows. */
enum class SuggestionKind(val trigger: String, val title: String) {
    Slash("/", "블록"),
    DocLink("[[", "문서 링크"),
    Mention("@", "멘션"),
}

/** An open suggestion: the trigger at [start] and the [query] typed after it up to the caret. */
data class SuggestionQuery(val kind: SuggestionKind, val field: FieldRef, val start: Int, val query: String) {
    val end: Int get() = start + kind.trigger.length + query.length
}

/** A document found for a `[[` link: the label is the title, the hint is the space name. */
data class DocLinkSuggestion(val documentId: String, val title: String, val spaceName: String)

object Suggestions {
    /** The open suggestion at the caret, if any; `[[` wins over `@`, which wins over `/`. */
    fun query(state: EditorState): SuggestionQuery? =
        match(state, SuggestionKind.DocLink) ?: match(state, SuggestionKind.Mention) ?: match(state, SuggestionKind.Slash)

    /**
     * Tiptap's findSuggestionMatch on the text line before a collapsed caret: the trigger must start the
     * line or follow a space. `/` must start a line of a top-level paragraph; `[[` allows spaces in its query.
     */
    fun match(state: EditorState, kind: SuggestionKind): SuggestionQuery? {
        val caret = state.caret ?: return null
        if (!caret.collapsed) return null
        val block = state.block(caret.field.blockId) ?: return null
        val text = state.fieldText(caret.field) ?: return null
        if (block.body is Body.Code || block.body is Body.Opaque) return null
        if (kind == SuggestionKind.Slash && (caret.field.isCell || block.type != BlockTypes.PARAGRAPH)) return null
        val end = caret.start.coerceAtMost(text.length)
        val lineStart = text.text.lastIndexOf(RichText.BREAK, end - 1) + 1
        val line = text.text.substring(lineStart, end)
        val trigger = kind.trigger
        val index = when (kind) {
            SuggestionKind.Slash -> if (line.startsWith(trigger)) 0 else -1
            SuggestionKind.DocLink -> {
                // allowSpaces: the query runs to the caret unless a later " [[" starts a new one.
                val later = line.lastIndexOf(" $trigger")
                if (later >= 0) later + 1 else if (line.startsWith(trigger)) 0 else -1
            }
            SuggestionKind.Mention -> line.lastIndexOf(trigger)
        }
        if (index < 0) return null
        if (index > 0 && line[index - 1] != ' ') return null
        val query = line.substring(index + trigger.length)
        if (kind != SuggestionKind.DocLink && query.any { it.isWhitespace() || it == trigger[0] }) return null
        return SuggestionQuery(kind, caret.field, lineStart + index, query)
    }

    /** Replaces the typed `[[query` with the document title linked to `doc:ID`, then a space. */
    fun insertDocLink(engine: EditorEngine, state: EditorState, query: SuggestionQuery, documentId: String, title: String): Edit =
        replace(engine, state, query, RichText.plain(title, 0, "doc:$documentId") + RichText.plain(" "))

    /** Replaces the typed `@query` with `@login `. */
    fun insertMention(engine: EditorEngine, state: EditorState, query: SuggestionQuery, login: String): Edit =
        replace(engine, state, query, RichText.plain("@$login "))

    private fun replace(engine: EditorEngine, state: EditorState, query: SuggestionQuery, content: RichText): Edit {
        val text = state.fieldText(query.field) ?: return Edit(state, EditKind.Selection)
        val end = query.end.coerceAtMost(text.length)
        val next = engine.setFieldText(state, query.field, text.replace(query.start, end, content))
            .copy(selection = Selection.Caret(query.field, query.start + content.length), storedMarks = null)
        return Edit(next, EditKind.Structure, query.field)
    }

    /** mentions.ts filterMentionLogins: case-insensitive prefix, at most 8. */
    fun filterMentionLogins(logins: List<String>, query: String): List<String> =
        logins.filter { it.lowercase().startsWith(query.lowercase()) }.take(8)
}
