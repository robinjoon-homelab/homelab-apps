package xyz.robinjoon.agentdocs.client.ui.document

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

/*
 * Reading EditorBlock.text, which holds the server's block JSON object. The editor and the server may write
 * the same block with keys in a different order, so equality compares parsed objects, never raw strings.
 */

private val lenient = Json { isLenient = true }

private fun parse(block: EditorBlock): JsonObject? =
    runCatching { lenient.parseToJsonElement(block.text) as? JsonObject }.getOrNull()

/** Same block content, ignoring the server hash and key order. */
fun sameContent(a: EditorBlock?, b: EditorBlock?): Boolean {
    if (a == null || b == null) return a == null && b == null
    if (a.text == b.text) return a.type == b.type
    val left = parse(a)
    val right = parse(b)
    if (left == null || right == null) return a.type == b.type && a.text == b.text
    return JsonObject(left - "hash") == JsonObject(right - "hash")
}

/** Human readable text of a block for lists, diffs and conflict choices. */
fun plainText(block: EditorBlock): String {
    val obj = parse(block) ?: return block.text
    return when (block.type) {
        "code" -> obj.string("code")
        "table" -> elements(obj["rows"]).joinToString("\n") { row ->
            elements((row as? JsonObject)?.get("cells"))
                .joinToString(" | ") { (it as? JsonPrimitive)?.content.orEmpty() }
        }
        "image" -> listOf(obj.string("alt"), obj.string("caption")).filter { it.isNotBlank() }.joinToString(" · ")
        "drawing" -> obj.string("alt")
        "divider" -> "———"
        else -> obj.string("text").ifEmpty { obj.string("name").ifEmpty { obj.string("label") } }
    }
}

/** Short Korean label of a block kind, shown next to diff and conflict entries. */
fun blockKindLabel(block: EditorBlock): String {
    val obj = parse(block)
    return when (block.type) {
        "heading" -> "제목 ${obj?.string("level")?.ifEmpty { null } ?: ""}".trim()
        "paragraph" -> "문단"
        "listItem" -> when (obj?.string("style")) {
            "numbered" -> "번호 목록"
            "task" -> "할 일"
            else -> "목록"
        }
        "quote" -> "인용"
        "callout" -> "콜아웃"
        "code" -> "코드"
        "table" -> "표"
        "image" -> "이미지"
        "drawing" -> "손그림"
        "divider" -> "구분선"
        else -> block.type
    }
}

private fun JsonObject.string(key: String): String = (this[key] as? JsonPrimitive)?.content.orEmpty()

private fun elements(value: JsonElement?): List<JsonElement> = (value as? JsonArray)?.toList() ?: emptyList()
