package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

private const val SOURCE = "원문"

internal data class BlockTitle(val kind: String, val code: String, val name: String)

/** What the history shows for one block: its title, then what a reader needs to judge the change. */
internal data class BlockText(val title: BlockTitle, val fields: List<BlockField>)

private fun JsonObject.legacy() = str("type") != "flowDesign"
private val JsonObject.form get() = if (legacy()) str("type") else design.kind
private val JsonObject.stored get() = if (legacy()) JsonObject(this - setOf("id", "type")) else design

/** Whether a block has what its kind cannot be told without. Otherwise only its source tells what it holds. */
private fun readable(block: JsonObject) = when (block.form) {
    "screen" -> block.design["root"] is JsonObject || block.design.str("frame") == "note"
    "component" -> block.design["root"] is JsonObject
    "state" -> block.design["changes"] is JsonArray
    "tokens" -> block.design["entries"] is JsonArray
    else -> block.form in blockKinds
}

private fun title(block: JsonObject, names: HistoryNames) = BlockTitle(
    blockKinds[block.form] ?: "알 수 없는 종류 ${block.form}".trim(), names.screenCode(block),
    block.stored.str(if (block.form == "flowElement") "label" else "name"),
)

private fun counted(form: String, fields: JsonObject): List<Pair<String, Int>> {
    val layers = blockLayers(fields).size
    return when (form) {
        "screen" -> listOf("레이어" to layers)
        "state" -> listOf("화면에서 바꾸는 항목" to fields.rows("changes").size, "넣은 레이어" to layers)
        "component" -> listOf("레이어" to layers, "속성" to fields.rows("props").size, "변형" to fields.rows("variants").size)
        "tokens" -> listOf("토큰" to fields.rows("entries").size, "공유 스타일" to fields.rows("styles").size)
        else -> emptyList()
    }
}

/** The values people read in a block that was added or removed. */
private fun facts(block: JsonObject, names: HistoryNames): List<BlockField> {
    val fields = block.stored
    return summaryFields[block.form].orEmpty().mapNotNull { key ->
        val value = fields[key]
        val blank = value == null || value == JsonNull || value == JsonArray(emptyList()) || value.isText() && fields.str(key).isBlank()
        val path = listOf(block.form, key)
        if (blank) null else BlockField("", fieldLabel(path), null, names.text(value, path))
    } + counted(block.form, fields).filter { it.second > 0 }.map { (label, count) -> BlockField("", label, null, "${count}개") }
}

/** A block that moved to another format keeps its id, so only what both formats can say is compared. */
private fun formatChanges(before: JsonObject, after: JsonObject, was: HistoryNames, now: HistoryNames): List<BlockField> {
    fun words(block: JsonObject, names: HistoryNames) = title(block, names).let { mapOf("종류" to it.kind, "이름" to it.name) } +
        facts(block, names).associate { it.label to it.after }
    val old = words(before, was)
    val current = words(after, now)
    return (current.keys + old.keys).map { BlockField("", it, old[it] ?: MISSING, current[it] ?: MISSING) }.filter { it.before != it.after }
}

/** Describes a row of the comparison. [was] and [now] name the ids of the earlier and the later revision. */
internal fun describeBlock(change: String?, block: JsonObject, before: JsonObject?, was: HistoryNames, now: HistoryNames): BlockText {
    val names = if (change == "removed") was else now
    return BlockText(title(block, names), when {
        change == "modified" && before != null -> {
            val sources = BlockField("", SOURCE, before.toString(), block.toString())
            when {
                !readable(before) || !readable(block) -> listOf(sources)
                before.form != block.form -> formatChanges(before, block, was, now) + sources
                else -> blockChanges(block.form, before.stored, block.stored, was, now).ifEmpty { listOf(sources) }
            }
        }
        !readable(block) -> listOf(BlockField("", SOURCE, null, block.toString()))
        change == "added" || change == "removed" || change == "modified" -> facts(block, names)
        else -> emptyList()
    })
}
