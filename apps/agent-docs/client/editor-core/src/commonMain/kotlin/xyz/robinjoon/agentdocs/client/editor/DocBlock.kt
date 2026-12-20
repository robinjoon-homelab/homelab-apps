package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** Block types the editor can edit. Everything else is kept as an opaque card. */
object BlockTypes {
    const val PARAGRAPH = "paragraph"
    const val HEADING = "heading"
    const val LIST_ITEM = "listItem"
    const val QUOTE = "quote"
    const val CALLOUT = "callout"
    const val CODE = "code"
    const val TABLE = "table"
    const val IMAGE = "image"
    const val DRAWING = "drawing"
    const val DIVIDER = "divider"

    val TEXT = setOf(PARAGRAPH, HEADING, LIST_ITEM, QUOTE, CALLOUT)

    /** Fields the editor writes for some type; other fields of a block are carried along untouched. */
    internal val OWNED_FIELDS = setOf(
        "hash", "level", "text", "style", "depth", "checked", "kind", "language", "code", "displayMath",
        "columns", "rows",
    )
}

const val MAX_LIST_DEPTH = 5
val CALLOUT_KINDS = listOf("note", "tip", "important", "warning", "caution")
val COLUMN_ALIGNS = listOf("none", "left", "center", "right")

data class TableColumn(val id: String, val align: String = "none", val raw: JsonObject? = null)

data class TableCell(val rich: RichText, val markdown: String? = null) {
    companion object {
        val EMPTY = TableCell(RichText.EMPTY)
    }
}

data class TableRow(val id: String, val cells: List<TableCell>, val raw: JsonObject? = null)

sealed interface Body {
    /** [markdown] is the stored source, sent back unchanged while what the reader sees stays the same. */
    data class Text(val rich: RichText, val markdown: String? = null) : Body

    data class Code(val code: String) : Body

    /** rows[0] is the header row; every row has one cell per column. */
    data class Table(val columns: List<TableColumn>, val rows: List<TableRow>) : Body

    data object Opaque : Body
}

/**
 * The editor's view of one block. [attrs] is the block's JSON object, so fields the editor does not own
 * survive every edit; [body] holds the editable content in editing form.
 */
data class DocBlock(
    val id: String,
    val type: String,
    val attrs: JsonObject,
    val body: Body,
    private val source: EditorBlock? = null,
    private val pristine: Boolean = source != null,
) {
    val isText: Boolean get() = body is Body.Text
    val rich: RichText get() = (body as? Body.Text)?.rich ?: RichText.EMPTY
    val level: Int get() = attrInt("level")?.coerceIn(1, 6) ?: 1
    val style: String get() = attrString("style") ?: "bullet"
    val depth: Int get() = attrInt("depth")?.coerceIn(0, MAX_LIST_DEPTH) ?: 0
    val checked: Boolean get() = (attrs["checked"] as? JsonPrimitive)?.booleanOrNull ?: false
    val kind: String get() = attrString("kind") ?: "note"
    val language: String get() = attrString("language") ?: ""
    val displayMath: Boolean get() = (attrs["displayMath"] as? JsonPrimitive)?.booleanOrNull ?: false
    val code: String get() = (body as? Body.Code)?.code ?: ""
    val table: Body.Table? get() = body as? Body.Table

    fun attrString(key: String): String? = (attrs[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun attrInt(key: String): Int? = (attrs[key] as? JsonPrimitive)?.intOrNull

    /** Empty text blocks are dropped when saving, the same rule as the web editor. */
    val isEmptyText: Boolean get() = body is Body.Text && type != BlockTypes.LIST_ITEM && rich.text.isBlank()

    fun withAttr(key: String, value: JsonElement): DocBlock = copy(attrs = JsonObject(attrs + (key to value)), pristine = false)

    fun withAttrs(vararg values: Pair<String, JsonElement>): DocBlock =
        copy(attrs = JsonObject(attrs + values), pristine = false)

    fun withBody(body: Body): DocBlock = copy(body = body, pristine = false)

    fun withText(rich: RichText): DocBlock =
        copy(body = Body.Text(rich, (body as? Body.Text)?.markdown), pristine = false)

    /** What the host receives. Unchanged blocks return their original [EditorBlock] instance. */
    val editorBlock: EditorBlock by lazy { encode() }

    /** Same block with fresh content identity, for conversions that rebuild the block. */
    internal fun rebuilt(type: String, attrs: JsonObject, body: Body): DocBlock =
        DocBlock(id, type, attrs, body, source, pristine = false)

    /** The same content under another id, for pasted copies whose id is taken. */
    fun withId(newId: String): DocBlock =
        DocBlock(newId, type, JsonObject(attrs + ("id" to JsonPrimitive(newId))), body)

    private fun encode(): EditorBlock {
        if (pristine && source != null) return source
        val fields = LinkedHashMap<String, JsonElement>(attrs)
        fields["id"] = JsonPrimitive(id)
        fields["type"] = JsonPrimitive(type)
        when (val content = body) {
            is Body.Text -> fields["text"] = JsonPrimitive(InlineMarkdown.serializePreserving(content.rich, content.markdown))
            is Body.Code -> fields["code"] = JsonPrimitive(content.code)
            is Body.Table -> {
                fields["columns"] = JsonArray(content.columns.map { encodeColumn(it) })
                fields["rows"] = JsonArray(content.rows.map { encodeRow(it) })
            }
            Body.Opaque -> Unit
        }
        val built = JsonObject(fields)
        if (source != null && sourceObject(source) == built) return source
        return EditorBlock(id, type, JsonObject(fields - "hash").toString())
    }

    companion object {
        private val json = Json { isLenient = false }

        private fun sourceObject(block: EditorBlock): JsonObject? =
            runCatching { json.parseToJsonElement(block.text) as? JsonObject }.getOrNull()

        private fun encodeColumn(column: TableColumn): JsonObject {
            val fields = LinkedHashMap<String, JsonElement>(column.raw ?: emptyMap())
            fields["id"] = JsonPrimitive(column.id)
            fields["align"] = JsonPrimitive(column.align)
            return JsonObject(fields)
        }

        private fun encodeRow(row: TableRow): JsonObject {
            val fields = LinkedHashMap<String, JsonElement>(row.raw ?: emptyMap())
            fields["id"] = JsonPrimitive(row.id)
            fields["cells"] = JsonArray(row.cells.map { JsonPrimitive(InlineMarkdown.serializePreserving(it.rich, it.markdown)) })
            return JsonObject(fields)
        }

        fun decode(block: EditorBlock): DocBlock {
            val parsed = sourceObject(block)
            if (parsed == null) return fallback(block)
            val consistent = parsed["id"] == JsonPrimitive(block.id) && parsed["type"] == JsonPrimitive(block.type)
            val attrs = if (consistent) {
                parsed
            } else {
                JsonObject(parsed + mapOf("id" to JsonPrimitive(block.id), "type" to JsonPrimitive(block.type)))
            }
            return DocBlock(block.id, block.type, attrs, decodeBody(block.type, attrs), block, pristine = consistent)
        }

        private fun fallback(block: EditorBlock): DocBlock {
            val base = mapOf<String, JsonElement>("id" to JsonPrimitive(block.id), "type" to JsonPrimitive(block.type))
            return when {
                block.type in BlockTypes.TEXT ->
                    DocBlock(block.id, block.type, JsonObject(base), Body.Text(InlineMarkdown.parse(block.text), block.text))
                block.type == BlockTypes.CODE -> DocBlock(block.id, block.type, JsonObject(base), Body.Code(block.text))
                else -> DocBlock(block.id, block.type, JsonObject(base), Body.Opaque)
            }
        }

        private fun string(element: JsonElement?): String? =
            (element as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun decodeBody(type: String, attrs: JsonObject): Body {
            when (type) {
                in BlockTypes.TEXT -> {
                    val value = attrs["text"]
                    if (value == null || value == JsonNull) return Body.Text(RichText.EMPTY, null)
                    val markdown = string(value) ?: return Body.Opaque
                    return Body.Text(InlineMarkdown.parse(markdown), markdown)
                }
                BlockTypes.CODE -> {
                    val value = attrs["code"]
                    if (value == null || value == JsonNull) return Body.Code("")
                    return string(value)?.let { Body.Code(it) } ?: Body.Opaque
                }
                BlockTypes.TABLE -> return decodeTable(attrs) ?: Body.Opaque
            }
            return Body.Opaque
        }

        private fun decodeTable(attrs: JsonObject): Body.Table? {
            val columns = (attrs["columns"] as? JsonArray)?.map { element ->
                val column = element as? JsonObject ?: return null
                TableColumn(string(column["id"]) ?: return null, string(column["align"]) ?: "none", column)
            } ?: return null
            val rows = (attrs["rows"] as? JsonArray)?.map { element ->
                val row = element as? JsonObject ?: return null
                val cells = (row["cells"] as? JsonArray)?.map { cell ->
                    val markdown = string(cell) ?: return null
                    TableCell(InlineMarkdown.parse(markdown), markdown)
                } ?: return null
                // A ragged row cannot be edited safely; the block stays opaque so nothing is lost.
                if (cells.size != columns.size) return null
                TableRow(string(row["id"]) ?: return null, cells, row)
            } ?: return null
            if (columns.isEmpty() || rows.isEmpty()) return null
            return Body.Table(columns, rows)
        }

        /** A new block in the field order the server writes. */
        fun create(id: String, type: String, fields: List<Pair<String, JsonElement>> = emptyList(), body: Body): DocBlock {
            val attrs = JsonObject(linkedMapOf<String, JsonElement>("id" to JsonPrimitive(id), "type" to JsonPrimitive(type)) + fields)
            return DocBlock(id, type, attrs, body)
        }

        fun paragraph(id: String, rich: RichText = RichText.EMPTY): DocBlock = create(id, BlockTypes.PARAGRAPH, body = Body.Text(rich))
    }
}

/** The kinds a text block can be turned into, each with the fields the server expects for it. */
sealed interface BlockKind {
    val type: String

    data object Paragraph : BlockKind {
        override val type = BlockTypes.PARAGRAPH
    }

    data class Heading(val level: Int) : BlockKind {
        override val type = BlockTypes.HEADING
    }

    data class ListItem(val style: String, val checked: Boolean = false) : BlockKind {
        override val type = BlockTypes.LIST_ITEM
    }

    data object Quote : BlockKind {
        override val type = BlockTypes.QUOTE
    }

    data class Callout(val kind: String = "note") : BlockKind {
        override val type = BlockTypes.CALLOUT
    }

    data class Code(val language: String = "", val displayMath: Boolean = false) : BlockKind {
        override val type = BlockTypes.CODE
    }
}

fun DocBlock.kindOrNull(): BlockKind? = when (type) {
    BlockTypes.PARAGRAPH -> BlockKind.Paragraph
    BlockTypes.HEADING -> BlockKind.Heading(level)
    BlockTypes.LIST_ITEM -> BlockKind.ListItem(style, checked)
    BlockTypes.QUOTE -> BlockKind.Quote
    BlockTypes.CALLOUT -> BlockKind.Callout(kind)
    BlockTypes.CODE -> BlockKind.Code(language, displayMath)
    else -> null
}

/**
 * Changes a text or code block's kind, keeping its id, its list depth when it stays a list, and every
 * field the editor does not own.
 */
fun DocBlock.convertTo(kind: BlockKind): DocBlock {
    val kept = attrs.filterKeys { it !in BlockTypes.OWNED_FIELDS && it != "id" && it != "type" }
    val fields: List<Pair<String, JsonElement>> = when (kind) {
        BlockKind.Paragraph, BlockKind.Quote -> emptyList()
        is BlockKind.Heading -> listOf("level" to JsonPrimitive(kind.level.coerceIn(1, 6)))
        is BlockKind.ListItem -> listOf(
            "style" to JsonPrimitive(kind.style),
            "depth" to JsonPrimitive(if (type == BlockTypes.LIST_ITEM) depth else 0),
            "checked" to JsonPrimitive(kind.style == "task" && kind.checked),
        )
        is BlockKind.Callout -> listOf("kind" to JsonPrimitive(kind.kind))
        is BlockKind.Code -> listOf("language" to JsonPrimitive(kind.language)) +
            if (kind.displayMath) listOf("displayMath" to JsonPrimitive(true)) else emptyList()
    }
    val newBody: Body = when {
        kind is BlockKind.Code -> Body.Code((body as? Body.Code)?.code ?: rich.text)
        body is Body.Code -> Body.Text(RichText.plain(code))
        else -> Body.Text(rich, (body as? Body.Text)?.markdown)
    }
    val attrs = JsonObject(
        linkedMapOf<String, JsonElement>("id" to JsonPrimitive(id), "type" to JsonPrimitive(kind.type)) + fields + kept,
    )
    return rebuilt(kind.type, attrs, newBody)
}
