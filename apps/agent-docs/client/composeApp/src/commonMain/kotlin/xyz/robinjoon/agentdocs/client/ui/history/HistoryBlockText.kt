package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

private const val SOURCE = "원문"
private const val NO_CHANGES = "항목별로 보여 줄 차이가 없습니다. 저장된 원문을 비교하세요."
private const val NEW_FORMAT = "형식이 바뀐 블록이라 겹침 순서나 모양처럼 여기에 나오지 않은 차이가 있을 수 있습니다. 나머지는 원문에서 확인하세요."

internal data class BlockTitle(val kind: String, val code: String, val name: String)

/** What the history shows for one block: its title, then what a reader needs to judge the change. [note] says what [fields] leave out. */
internal data class BlockText(val title: BlockTitle, val fields: List<BlockField>, val note: String = "")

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
        // 두 번 고친 항목도 화면과 다른 항목 하나다.
        "state" -> listOf("화면에서 바꾸는 항목" to settledChanges(stateParts(fields).second, fields.flowId).values
            .sumOf { target -> target.edits.values.count { !it.added } }, "넣은 레이어" to layers)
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

/** A converted block keeps its id. It is compared by meaning, and its new format is named once. */
private fun formatChanges(before: JsonObject, after: JsonObject, was: HistoryNames, now: HistoryNames): List<BlockField> {
    val format = BlockField("", "블록 종류", title(before, was).kind, title(after, now).kind)
    val (form, old, new) = sharedFields(FormatSide(before.form, before, before.stored, was), FormatSide(after.form, after, after.stored, now))
        ?: return listOf(format)
    return listOf(format) + blockChanges(form, old, new, was, now)
}

/** Describes a row of the comparison. [was] and [now] name the ids of the earlier and the later revision. */
internal fun describeBlock(change: String?, block: JsonObject, before: JsonObject?, was: HistoryNames, now: HistoryNames): BlockText {
    val names = if (change == "removed") was else now
    val title = title(block, names)
    if (change == "modified" && before != null) {
        val source = BlockField("", SOURCE, before.toString(), block.toString())
        if (!readable(before) || !readable(block)) return BlockText(title, listOf(source), NO_CHANGES)
        if (before.form != block.form) return BlockText(title, formatChanges(before, block, was, now) + source, NEW_FORMAT)
        val changes = blockChanges(block.form, before.stored, block.stored, was, now)
        return if (changes.isEmpty()) BlockText(title, listOf(source), NO_CHANGES) else BlockText(title, changes)
    }
    return BlockText(title, when {
        !readable(block) -> listOf(BlockField("", SOURCE, null, block.toString()))
        change in setOf("added", "removed", "modified") -> facts(block, names)
        else -> emptyList()
    })
}
