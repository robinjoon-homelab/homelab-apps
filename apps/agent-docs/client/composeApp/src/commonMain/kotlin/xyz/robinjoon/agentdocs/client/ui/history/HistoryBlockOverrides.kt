package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/**
 * What is left of all the changes a state or an instance makes to one field. The editor joins a change only with the
 * one right before it, so a list can hold several for one field, and just the settled value says what a reader sees.
 */
internal class SettledEdit(
    /** Field names. `#id` steps into the entry of a list, and `@` is the position of the layer or entry before it. */
    val path: List<String>,
    /** Null when the last change cleared the field or removed the entry. */
    val value: JsonElement?,
    /** The changes brought this in themselves, so nothing stands behind it. */
    val added: Boolean,
) {
    val removed get() = value == null && path.last().isEntry()
}
internal class SettledTarget(val target: JsonObject) {
    val edits = linkedMapOf<List<String>, SettledEdit>()
}

private enum class Arrival { ADDED, REMOVED }
private class Write(val path: List<String>, val value: JsonElement?, val arrival: Arrival? = null)

internal const val POSITION = "@"
private val detailFields = mapOf(
    "fills" to listOf("style", "fills"), "strokes" to listOf("style", "strokes"), "effects" to listOf("style", "effects"),
    "textFills" to listOf("style", "text", "fills"), "runs" to listOf("text", "runs"), "paragraphs" to listOf("text", "paragraphs"),
    "vertices" to listOf("network", "vertices"), "segments" to listOf("network", "segments"), "regions" to listOf("network", "regions"),
)
private val unnamed = HistoryNames(emptyList())

internal fun String.isEntry() = startsWith("#")
private fun entry(id: String) = "#$id"
private fun entryOf(row: JsonObject) = entry(row.str("id", row.str("itemKey")))

/** The fields a merge writes. Values that only make sense as a whole, such as a size, stay together. */
private fun leaves(fields: JsonObject, prefix: List<String>): List<Write> = fields.flatMap { (key, value) ->
    val path = prefix + key
    if (value is JsonObject && unnamed.single(value, path) == null) leaves(value, path) else listOf(Write(path, value))
}

private fun detailField(collection: String, first: Boolean) = when {
    first -> detailFields[collection] ?: listOf(collection)
    collection == "textFills" -> listOf("style", "fills")
    else -> listOf(collection)
}
private fun detailPath(parts: List<JsonObject>) =
    parts.flatMapIndexed { index, part -> detailField(part.str("collection"), index == 0) + entry(part.flowId) }
private fun itemsPath(change: JsonObject) =
    listOf("inputs", change.str("prop")) + change.rows("within").flatMap { listOf(entry(it.str("itemKey")), "fields", it.str("field")) }

/** The layers put into a slot are compared as layers, so the slot itself only tells which ones it holds. */
private fun assignment(value: JsonElement?): JsonElement? = when {
    value !is JsonObject -> value
    value.str("fallback") == "true" -> JsonPrimitive("기본 내용")
    value["children"] is JsonArray -> JsonArray(value.rows("children").map { JsonPrimitive(layerName(it)) })
    else -> value
}

private fun added(path: List<String>, item: JsonElement?, at: JsonElement?) =
    listOf(Write(path, item, Arrival.ADDED)) + listOfNotNull(at?.let { Write(path + POSITION, it, Arrival.ADDED) })

private fun writes(change: JsonObject, index: Int): List<Write> {
    val value = change["value"]
    val at = change["at"]
    val parts = detailPath(change.rows("parts"))
    val item = itemsPath(change) + entry(change.str("itemKey"))
    return when (val op = change.str("op")) {
        "set" -> leaves(change.obj("fields"), emptyList())
        "leaf" -> listOf(Write(change.str("path").split('.'), value))
        "mask" -> listOf(Write(change.str("path").split('.'), null))
        "hide" -> listOf(Write(listOf("visible"), JsonPrimitive(false)))
        "input" -> listOf(Write(itemsPath(change), value))
        "slot" -> listOf(Write(listOf("slots", change.str("prop")), assignment(change["assignment"])))
        "run" -> leaves(change.obj("fields"), listOf("text", "runs", entry(change.str("run"))))
        "move" -> listOf(Write(listOf(POSITION), at))
        "insert" -> listOf(Write(listOf(POSITION), at, Arrival.ADDED))
        "detailSet" -> listOf(Write(parts + change.str("field").split('.'), value))
        "detailMask" -> listOf(Write(parts + change.str("field").split('.'), null))
        "detailInsert" -> change.rows("parents").let { parents ->
            added(detailPath(parents) + detailField(change.str("collection"), parents.isEmpty()) + entry(change.obj("item").flowId), change["item"], at)
        }
        "detailRemove" -> listOf(Write(parts, null, Arrival.REMOVED))
        "detailMove" -> listOf(Write(parts + POSITION, at))
        "itemSet" -> listOf(Write(item + "fields" + change.str("field"), value))
        "itemInsert" -> added(itemsPath(change) + entry(change.obj("item").str("itemKey")), change["item"], at)
        "itemRemove" -> listOf(Write(item, null, Arrival.REMOVED))
        "itemMove" -> listOf(Write(item + POSITION, at))
        // 모르는 편집은 뜻을 짐작하지 않고 저장된 대로 보여 준다.
        else -> listOf(Write(listOf(op, entry("${index + 1}")), JsonObject(change - setOf("op", "target"))))
    }
}

/** An earlier edit that already holds the field, so the new one lands inside its value. */
private fun holder(edits: Map<List<String>, SettledEdit>, path: List<String>): SettledEdit? {
    for (depth in 1 until path.size) {
        val edit = edits[path.subList(0, depth)] ?: continue
        val step = path[depth]
        if (edit.removed) return edit
        if (step == POSITION) continue
        val list = edit.value is JsonArray
        val single = (edit.value as? JsonObject)?.let(::entryOf) == step
        if (if (step.isEntry()) list || single else !list) return edit
    }
    return null
}

/** [value] with [next] written at [path], as drawing the change does. Null clears a field or takes an entry out. */
internal fun editInside(value: JsonElement?, path: List<String>, next: JsonElement?): JsonElement? {
    val step = path.firstOrNull() ?: return next
    val rest = path.drop(1)
    if (!step.isEntry()) return (value as? JsonObject ?: JsonObject(emptyMap())).let { it.field(step, editInside(it[step], rest, next)) }
    if (value == null && rest.isEmpty()) return next?.let { JsonArray(listOf(it)) }
    // 선은 채움을 목록이 아니라 값 하나로 바로 갖는다.
    if (value !is JsonArray) return if (value is JsonObject && entryOf(value) == step) editInside(value, rest, next) else value
    val rows = value.filterIsInstance<JsonObject>()
    val row = rows.firstOrNull { entryOf(it) == step }
    val others = rows.filter { it !== row }
    return when {
        rest.isEmpty() -> JsonArray(others + listOfNotNull(next))
        row == null -> value
        rest.first() == POSITION -> JsonArray(placed(others, row, next as? JsonObject ?: return value) ?: rows)
        else -> JsonArray(rows.map { if (it === row) editInside(it, rest, next) ?: it else it })
    }
}

/** [row] at its new place, or null when the entry it should be next to is not there. */
private fun placed(others: List<JsonObject>, row: JsonObject, at: JsonObject): List<JsonObject>? {
    val beside = at["before"] ?: at["after"]
    val index = others.indexOfFirst { entryOf(it) == entry((beside as? JsonPrimitive)?.content.orEmpty()) }
    val place = when {
        beside == null -> if (at.str("edge") == "first") 0 else others.size
        index < 0 -> return null
        else -> if ("before" in at) index else index + 1
    }
    return others.take(place) + row + others.drop(place)
}

private fun SettledTarget.settle(write: Write) {
    val path = write.path
    val outer = holder(edits, path)
    if (outer != null) {
        if (!outer.removed) edits[outer.path] = SettledEdit(outer.path, editInside(outer.value, path.drop(outer.path.size), write.value), outer.added)
        return
    }
    val earlier = edits[path]
    // 같은 항목을 다시 고치면 순서도 마지막 편집의 자리를 따른다.
    edits.keys.removeAll { it.size >= path.size && it.subList(0, path.size) == path }
    if (write.arrival == Arrival.REMOVED && earlier?.added == true) return
    edits[path] = SettledEdit(path, write.value, write.arrival == Arrival.ADDED || earlier?.added == true)
}

/** One address in one form, so that the same layer is found whatever else its address stores. */
internal fun targetKey(value: JsonElement?): JsonElement = (value as? JsonObject)?.takeIf { it["owner"].isText() && it["node"].isText() }
    ?.let { flowTarget(it.str("owner"), it.str("node"), it.rows("via")) } ?: value ?: JsonNull

/** What a list of changes comes down to, by the layer it edits. [owner] is the block that holds the list. */
internal fun settledChanges(changes: List<JsonObject>, owner: String): Map<JsonElement, SettledTarget> {
    val targets = linkedMapOf<JsonElement, SettledTarget>()
    changes.forEachIndexed { index, change ->
        val target = if (change.str("op") == "insert") flowTarget(owner, change.obj("node").flowId) else change.obj("target")
        val settled = targets.getOrPut(targetKey(target)) { SettledTarget(target) }
        writes(change, index).forEach(settled::settle)
    }
    return targets
}

private fun valueAt(node: JsonObject, path: List<String>) = path.fold(node as JsonElement?) { value, step ->
    when {
        !step.isEntry() -> (value as? JsonObject)?.get(step)
        value is JsonArray -> value.firstOrNull { it is JsonObject && entryOf(it) == step }
        else -> (value as? JsonObject)?.takeIf { entryOf(it) == step }
    }
}

/**
 * These edits at the depth of the [other] side, which can set as a whole what is edited here in part: a width in pixels
 * and the whole size, or one fill and all of them. The parts are told as the whole they make of what the [original]
 * layer has there; apart they would read as two unrelated changes.
 */
internal fun Map<List<String>, SettledEdit>.levelledWith(other: Map<List<String>, SettledEdit>, original: () -> JsonObject): Map<List<String>, SettledEdit> {
    val levelled = linkedMapOf<List<String>, SettledEdit>()
    for (edit in values) {
        val outer = (1 until edit.path.size).map { edit.path.subList(0, it) }.firstOrNull { it in other && it !in this }
        val rest = edit.path.drop(outer?.size ?: 0)
        // 항목의 자리는 항목 값에 들지 않는다. 다른 쪽에도 자리가 있을 때만 따로 비교한다.
        if (outer == null || rest == listOf(POSITION) && edit.path in other) {
            levelled[edit.path] = edit
            continue
        }
        val held = if (outer in levelled) levelled.getValue(outer).value
            else valueAt(original(), outer) ?: if (rest.first().isEntry()) JsonArray(emptyList()) else null
        levelled[outer] = SettledEdit(outer, if (rest == listOf(POSITION)) held else editInside(held, rest, edit.value), false)
    }
    return levelled
}

/**
 * Where placed entries end up around the ones that were there before. Two orders of the same changes can come to the
 * same arrangement, so this and not the order of the changes tells whether anything moved.
 */
internal fun <K : Any> arrangement(positions: List<Pair<K, JsonObject>>, sibling: (JsonElement) -> K): List<K> {
    val first = mutableListOf<K>()
    val last = mutableListOf<K>()
    val around = linkedMapOf<K, MutableList<K>>()
    for ((key, at) in positions) {
        (around.values + listOf(first, last)).forEach { it.remove(key) }
        val beside = (at["before"] ?: at["after"])?.let(sibling)
        if (beside == null) {
            if (at.str("edge") == "first") first.add(0, key) else last.add(key)
            continue
        }
        val group = (listOf(first) + around.values + listOf(last)).firstOrNull { beside in it } ?: mutableListOf(beside).also { around[beside] = it }
        group.add(group.indexOf(beside) + if ("before" in at) 0 else 1, key)
    }
    val placed = positions.mapTo(mutableSetOf()) { it.first }
    return (first + around.entries.sortedBy { it.key.toString() }.flatMap { it.value } + last).filter { it in placed }
}
