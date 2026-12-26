package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/** One item of a block, in the layer it belongs to if any. [before] is null when nothing is compared. */
internal data class BlockField(val layer: String, val label: String, val before: String?, val after: String)

private val leadingFields = listOf("kind", "code", "name", "entry", "description", "text")
private val operations = mapOf(
    "detailSet" to "세부 값", "detailMask" to "세부 값 지움", "detailInsert" to "세부 항목 추가", "detailRemove" to "세부 항목 삭제",
    "detailMove" to "세부 항목 순서", "itemSet" to "목록 항목 값", "itemInsert" to "목록 항목 추가", "itemRemove" to "목록 항목 삭제",
    "itemMove" to "목록 항목 순서",
)

/** The fields of a change that say what it edits. The rest is the edit itself. */
private val changeIdentity = listOf("op", "target", "path", "prop", "run", "field", "itemKey", "parts", "within", "parents")

private val nothing = JsonObject(emptyMap())

/** [path] holds the stored field names and decides how a value reads; [labels] is what the reader sees. */
private data class Place(
    val layer: String, val path: List<String> = emptyList(), val labels: List<String> = emptyList(),
    /** What leaving the value out means here, such as a state that keeps what its screen shows. */
    val missing: String? = null,
) {
    fun row(name: String) = copy(labels = labels.dropLast(1) + (labels.lastOrNull().orEmpty() + " " + name).trim())
}

private fun JsonElement.asRows() = (this as? JsonArray)?.takeIf { rows -> rows.all { it is JsonObject } }?.map { it as JsonObject }

/** Keys that follow a row when the order changes, or null when rows can only be told apart by position. */
private fun rowKeys(rows: List<JsonObject>) = rows.mapNotNull { row -> listOf("id", "itemKey").firstOrNull { row[it].isText() }?.let(row::str) }
    .takeIf { it.toSet().size == rows.size }

private fun changeKey(change: JsonObject) = buildJsonArray {
    changeIdentity.forEach { add(change[it] ?: JsonNull) }
    add(if (change.str("op") == "insert") change.obj("node")["id"] ?: JsonNull else JsonNull)
}.toString()

/** Gives every change its own key, numbering the ones that would collide. */
private fun keyed(changes: List<JsonObject>): Map<String, JsonObject> {
    val copies = mutableMapOf<String, Int>()
    return changes.associateBy { change ->
        val key = changeKey(change)
        val copy = copies.getOrElse(key) { 0 } + 1
        copies[key] = copy
        if (copy == 1) key else "$key#$copy"
    }
}

/**
 * Every stored difference between two versions of one block, in the words of the editor. The web history compares by
 * the same rules in `domain/flow/historyChanges.ts`, so a change here belongs there too.
 */
internal fun blockChanges(form: String, before: JsonObject, after: JsonObject, was: HistoryNames, now: HistoryNames): List<BlockField> {
    val list = ChangeList(was, now)
    val apart = setOf("root") + if (form == "state") setOf("changes") else emptySet()
    list.fields(Place("", listOf(form)), JsonObject(before - apart), JsonObject(after - apart))
    list.layers(blockLayers(before), blockLayers(after))
    if (form == "state") list.overrides("", "상태 변경", "화면과 같음", before.rows("changes"), after.rows("changes"))
    return list.items
}

private class ChangeList(private val was: HistoryNames, private val now: HistoryNames) {
    val items = mutableListOf<BlockField>()

    private fun put(place: Place, before: String, after: String) {
        items += BlockField(place.layer, place.labels.joinToString(" · "), before, after)
    }

    fun fields(place: Place, before: JsonObject, after: JsonObject) {
        val stored = after.keys + before.keys
        for (key in leadingFields.filter { it in stored }.toSet() + stored) {
            val path = place.path + key
            value(place.copy(path = path, labels = place.labels + fieldLabel(path)), before[key], after[key])
        }
    }

    private fun value(place: Place, before: JsonElement?, after: JsonElement?) {
        if (before == after) return
        if (before is JsonObject && after is JsonObject && was.single(before, place.path) == null && now.single(after, place.path) == null) {
            return fields(place, before, after)
        }
        val old = before?.asRows()
        val new = after?.asRows()
        if (old != null && new != null) return rows(place, old, new)
        val missing = place.missing ?: inheritedLabel(place.path)
        val left = if (before == null && missing != null) missing else was.text(before, place.path)
        val right = if (after == null && missing != null) missing else now.text(after, place.path)
        // 이름이 같은 두 레이어처럼 다른 값이 같은 말로 읽힐 수 있다. 그때는 저장된 값으로 구별한다.
        if (left == right) put(place, before?.toString() ?: left, after?.toString() ?: right) else put(place, left, right)
    }

    private fun rows(place: Place, before: List<JsonObject>, after: List<JsonObject>) {
        val oldKeys = rowKeys(before)
        val newKeys = rowKeys(after)
        if (oldKeys == null || newKeys == null) return rowsByPosition(place, before, after)
        fun name(row: JsonObject, index: Int) = if (row["name"].isText()) row.str("name") else "${index + 1}"
        val old = oldKeys.zip(before).toMap()
        val current = newKeys.zip(after.mapIndexed { index, row -> name(row, index) }).toMap()
        after.forEachIndexed { index, row -> value(place.row(name(row, index)), old[newKeys[index]], row) }
        before.forEachIndexed { index, row -> if (oldKeys[index] !in current) value(place.row(name(row, index)), row, null) }
        order(place, oldKeys, newKeys) { current.getValue(it) }
    }

    private fun rowsByPosition(place: Place, before: List<JsonObject>, after: List<JsonObject>) {
        val shared = minOf(before.size, after.size)
        var head = 0
        while (head < shared && before[head] == after[head]) head++
        var tail = 0
        while (tail < shared - head && before[before.lastIndex - tail] == after[after.lastIndex - tail]) tail++
        val old = before.dropLast(tail)
        val new = after.dropLast(tail)
        for (index in head until maxOf(old.size, new.size)) value(place.row("${index + 1}"), old.getOrNull(index), new.getOrNull(index))
    }

    /** Reports a changed order of the entries both sides hold, leaving out the ends that did not move. */
    private fun order(place: Place, before: List<String>, after: List<String>, name: (String) -> String) {
        val common = before.toSet() intersect after.toSet()
        val left = before.filter { it in common }
        val right = after.filter { it in common }
        val first = left.indices.firstOrNull { left[it] != right[it] } ?: return
        val end = left.indices.last { left[it] != right[it] } + 1
        fun moved(keys: List<String>, word: (String) -> String) = keys.subList(first, end).joinToString(transform = word)
        val word = if (moved(left, name) == moved(right, name)) { key: String -> key } else name
        put(place.row("순서"), moved(left, word), moved(right, word))
    }

    /** Changes a state makes to its screen, or an instance makes to its component. */
    fun overrides(prefix: String, label: String, missing: String, before: List<JsonObject>, after: List<JsonObject>) {
        val old = keyed(before)
        val current = keyed(after)
        for ((key, change) in current) override(prefix, missing, old[key], change)
        for ((key, change) in old) if (key !in current) override(prefix, missing, change, null)
        order(Place(prefix, labels = listOf(label)), old.keys.toList(), current.keys.toList()) { targetName(current.getValue(it), now) }
    }

    private fun targetName(change: JsonObject, names: HistoryNames): String {
        if (change.str("op") == "insert") return layerName(change.obj("node"))
        val target = change.obj("target")
        return names.single(target, listOf("target")) ?: names.address(target)
    }

    private fun override(prefix: String, missing: String, before: JsonObject?, after: JsonObject?) {
        val change = after ?: before!!
        val names = if (after == null) was else now
        val target = targetName(change, names)
        val place = Place(if (prefix.isEmpty()) target else "$prefix › $target", missing = missing)
        val op = change.str("op")
        val prop = change.str("prop")
        if (op == "set") return fields(place, before?.obj("fields") ?: nothing, after?.obj("fields") ?: nothing)
        if (op == "run") {
            val path = listOf("text", "runs")
            return fields(place.copy(path = path, labels = listOf(fieldLabel(path) + " " + change.str("run"))),
                before?.obj("fields") ?: nothing, after?.obj("fields") ?: nothing)
        }
        val at = when (op) {
            "leaf", "mask" -> change.str("path").split('.').let { path ->
                place.copy(path = path, labels = path.indices.map { fieldLabel(path.take(it + 1)) })
            }
            "input" -> {
                val node = change.obj("target").let { names.layer(it.str("owner"), it.str("node")) }
                place.copy(path = listOf("inputs", prop), labels = listOf(fieldLabel("inputs"), names.input(node?.str("component").orEmpty(), prop)))
            }
            else -> place.copy(path = listOf("at"), labels = listOf(when (op) {
                "hide" -> fieldLabel("visible")
                "move" -> "옮긴 위치"
                "insert" -> "넣은 위치"
                "slot" -> "슬롯 $prop"
                else -> operations[op] ?: op
            }))
        }
        fun edit(side: JsonObject?): JsonElement? = if (side == null) null else when (op) {
            "hide" -> JsonPrimitive("숨김")
            "mask" -> JsonPrimitive("값 지움")
            "leaf", "input" -> side["value"]
            "move", "insert" -> side["at"]
            "slot" -> side["assignment"]
            else -> JsonObject(side - setOf("op", "target"))
        }
        value(at, edit(before), edit(after))
    }

    fun layers(before: Map<String, HistoryLayer>, after: Map<String, HistoryLayer>) {
        // 레이어 이름은 자주 겹친다. 두 레이어가 함께 쓰는 이름에는 ID를 붙인다.
        val owners = mutableMapOf<String, String>()
        val shared = (before.values + after.values).filter { layer -> owners.getOrPut(layerName(layer.node)) { layer.id } != layer.id }
            .mapTo(mutableSetOf()) { layerName(it.node) }
        fun name(layer: HistoryLayer) = layerName(layer.node).let { if (it in shared && it != layer.id) "$it (${layer.id})" else it }

        val added = freshCounts(after, before)
        val removed = freshCounts(before, after)
        for ((id, layer) in after) {
            val old = before[id]
            if (old != null) layer(name(layer), old, layer, ::name)
            else if (layer.parent == null || layer.parent.id in before) put(Place(name(layer), labels = listOf("레이어")), MISSING, layerText(layer, added[id]))
        }
        for ((id, layer) in before) if (id !in after && (layer.parent == null || layer.parent.id in after)) {
            put(Place(name(layer), labels = listOf("레이어")), layerText(layer, removed[id]), MISSING)
        }
        val oldOrder = childOrder(before)
        for ((key, children) in childOrder(after)) {
            order(Place(name(children.first().parent!!), labels = listOf(fieldLabel("children"))),
                oldOrder[key].orEmpty().map { it.id }, children.map { it.id }) { name(after.getValue(it)) }
        }
    }

    private fun layer(label: String, before: HistoryLayer, after: HistoryLayer, name: (HistoryLayer) -> String) {
        val place = Place(label)
        val apart = (listOf("id", "inputs", "overrides") + layerFields).toSet()
        fields(place, JsonObject(before.node - apart), JsonObject(after.node - apart))
        val old = before.node.obj("inputs")
        val new = after.node.obj("inputs")
        for (prop in old.keys + new.keys) {
            value(Place(label, listOf("inputs", prop), listOf(fieldLabel("inputs"), now.input(after.node.str("component"), prop))), old[prop], new[prop])
        }
        overrides(label, "덮어쓴 값", "원본과 같음", before.node.rows("overrides"), after.node.rows("overrides"))
        fun held(layer: HistoryLayer) = layer.parent?.let { name(it) + holderText(layer.place) } ?: "최상위"
        if (before.parent?.id != after.parent?.id || before.place != after.place) {
            put(Place(label, labels = listOf(fieldLabel("parent"))), held(before), held(after))
        }
    }
}

private fun holderText(place: String) = when {
    place == "children" -> ""
    place == "source" -> " · 마스크 원본"
    place.startsWith("slots.") -> " · 슬롯 " + place.removePrefix("slots.")
    else -> " · " + fieldLabel(place)
}

/** For each layer only [layers] holds, how many layers came or went with it. */
private fun freshCounts(layers: Map<String, HistoryLayer>, other: Map<String, HistoryLayer>): Map<String, Int> {
    val counts = mutableMapOf<String, Int>()
    // 자식이 늘 부모 뒤에 있으므로 거꾸로 세면 위로 넘기기 전에 합이 끝난다.
    for ((id, layer) in layers.entries.reversed()) {
        if (id in other || layer.parent == null || layer.parent.id in other) continue
        counts[layer.parent.id] = (counts[layer.parent.id] ?: 0) + (counts[id] ?: 0) + 1
    }
    return counts
}

private fun layerText(layer: HistoryLayer, inner: Int?): String {
    val text = layer.node["text"].takeIf { it.isText() }?.let { layer.node.str("text") }.orEmpty()
    return listOfNotNull(layerKinds[layer.node.kind] ?: layer.node.kind.ifEmpty { "레이어" }, text.ifEmpty { null },
        inner?.let { "하위 레이어 ${it}개" }).joinToString(" · ")
}

private fun childOrder(layers: Map<String, HistoryLayer>) =
    layers.values.filter { it.parent != null }.groupBy { it.parent!!.id to it.place }
