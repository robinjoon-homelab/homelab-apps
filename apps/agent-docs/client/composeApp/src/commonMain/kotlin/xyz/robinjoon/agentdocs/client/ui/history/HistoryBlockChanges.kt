package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/** One item of a block, in the layer it belongs to if any. [before] is null when nothing is compared. */
internal data class BlockField(val layer: String, val label: String, val before: String?, val after: String)

private val leadingFields = listOf("kind", "code", "name", "entry", "description", "text")

/** [path] holds the stored field names and decides how a value reads; [labels] is what the reader sees. */
private data class Place(val layer: String, val path: List<String> = emptyList(), val labels: List<String> = emptyList()) {
    fun row(name: String) = copy(labels = labels.dropLast(1) + (labels.lastOrNull().orEmpty() + " " + name).trim())
}

private fun JsonElement.asRows() = (this as? JsonArray)?.takeIf { rows -> rows.all { it is JsonObject } }?.map { it as JsonObject }

/** Keys that follow a row when the order changes, or null when rows can only be told apart by position. */
private fun rowKeys(rows: List<JsonObject>) = rows.mapNotNull { row -> listOf("id", "itemKey").firstOrNull { row[it].isText() }?.let(row::str) }
    .takeIf { it.toSet().size == rows.size }

/**
 * Every stored difference between two versions of one block, in the words of the editor. The web history compares by
 * the same rules in `domain/flow/historyChanges.ts`, so a change here belongs there too.
 */
internal fun blockChanges(form: String, before: JsonObject, after: JsonObject, was: HistoryNames, now: HistoryNames): List<BlockField> {
    val list = ChangeList(was, now)
    val apart = setOf("root") + if (form == "state") setOf("changes") else emptySet()
    list.fields(Place("", listOf(form)), JsonObject(before - apart), JsonObject(after - apart))
    list.layers(blockLayers(before), blockLayers(after))
    if (form == "state") list.overrides("", "화면과 같음", after.flowId, stateParts(before).second, stateParts(after).second)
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
        val missing = inheritedLabel(place.path) ?: MISSING
        pair(place, before, if (before == null) missing else was.text(before, place.path), after, if (after == null) missing else now.text(after, place.path))
    }

    private fun pair(place: Place, before: JsonElement?, left: String, after: JsonElement?, right: String) {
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
        val taken = current.values.toSet()
        before.forEachIndexed { index, row ->
            // 번호로 부르는 항목은 그 자리에 들어온 다른 항목과 번호가 같을 수 있다.
            val label = name(row, index).let { if (it in taken) "$it (${oldKeys[index]})" else it }
            if (oldKeys[index] !in current) value(place.row(label), row, null)
        }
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
    private fun <K> order(place: Place, before: List<K>, after: List<K>, name: (K) -> String) {
        val common = before.toSet() intersect after.toSet()
        val left = before.filter { it in common }
        val right = after.filter { it in common }
        val first = left.indices.firstOrNull { left[it] != right[it] } ?: return
        val end = left.indices.last { left[it] != right[it] } + 1
        fun moved(keys: List<K>, word: (K) -> String) = keys.subList(first, end).joinToString(transform = word)
        val word = if (moved(left, name) == moved(right, name)) { key: K -> name(key) + " ($key)" } else name
        put(place.row("순서"), moved(left, word), moved(right, word))
    }

    /** Changes a state makes to its screen, or an instance makes to its component; [holders] are the two sides of the instance. */
    fun overrides(prefix: String, missing: String, owner: String, before: List<JsonObject>, after: List<JsonObject>,
        holders: Pair<JsonObject?, JsonObject?> = null to null) {
        val old = settledChanges(before, owner)
        val current = settledChanges(after, owner)
        val name = targetNames(old, current)
        fun layer(key: JsonElement) = if (prefix.isEmpty()) name(key) else "$prefix › ${name(key)}"
        for (key in current.keys + old.keys) {
            val target = (current[key] ?: old.getValue(key)).target
            val earlier = old[key]?.edits.orEmpty()
            val later = current[key]?.edits.orEmpty()
            val left = earlier.levelledWith(later) { was.original(target, holders.first) }
            val right = later.levelledWith(earlier) { now.original(target, holders.second) }
            // 상태가 넣은 레이어는 화면에 짝이 없고, 그 레이어를 만든 원본을 따른다.
            val inner = target.rows("via").firstOrNull()?.str("owner") ?: target.str("owner")
            val fallback = if (owner.isNotEmpty() && inner == owner) "원본과 같음" else missing
            for (path in right.keys + left.keys) edit(layer(key), target, fallback, left[path], right[path])
        }
        positions(prefix, positionLists(old), positionLists(current), name, ::layer)
    }

    /** The words for each edited layer. A name that two layers share is followed by the layer id. */
    private fun targetNames(old: Map<JsonElement, SettledTarget>, current: Map<JsonElement, SettledTarget>): (JsonElement) -> String {
        fun name(target: JsonObject, names: HistoryNames) = names.single(target, listOf("target")).orEmpty()
        val words = old.mapValues { name(it.value.target, was) } + current.mapValues { name(it.value.target, now) }
        val shared = words.values.groupingBy { it }.eachCount()
        return { key ->
            val word = words[key] ?: key.toString()
            val id = (key as? JsonObject)?.str("node").orEmpty()
            if ((shared[word] ?: 0) > 1 && id != word) "$word ($id)" else word
        }
    }

    private fun edit(layer: String, target: JsonObject, missing: String, before: SettledEdit?, after: SettledEdit?) {
        val edit = (after ?: before)!!
        val place = editPlace(layer, edit.path, edit.added, target, if (after == null) was else now)
        val entryPosition = edit.path.last() == POSITION && edit.path.size > 1
        if (before?.value != null && after?.value != null && !entryPosition) return value(place, before.value, after.value)
        if (before != null && after != null && before.value == after.value) return
        val absent = if (edit.added || before?.added == true) MISSING else missing
        fun words(side: SettledEdit?, names: HistoryNames) = when {
            side == null -> absent
            side.value == null -> if (side.removed) "삭제" else "값 지움"
            entryPosition -> positionText(side.value as? JsonObject ?: JsonObject(emptyMap()))
            else -> names.text(side.value, place.path)
        }
        pair(place, before?.value, words(before, was), after?.value, words(after, now))
    }

    /** The same positions given in another order can still arrange the layers differently. */
    private fun positions(prefix: String, before: Map<Any, PositionList>, after: Map<Any, PositionList>,
        name: (JsonElement) -> String, layer: (JsonElement) -> String) {
        for ((id, list) in after) {
            val earlier = before[id]?.positions.orEmpty()
            val at = earlier.toMap()
            val same = list.positions.filter { at[it.first] == it.second }
            val kept = same.mapTo(mutableSetOf()) { it.first }
            val path = list.path
            val place = if (path == null) Place(listOf(prefix, now.single(list.target, listOf("parent")).orEmpty()).filter { it.isNotEmpty() }.joinToString(" › "),
                labels = listOf(fieldLabel("children"))) else editPlace(layer(targetKey(list.target)), path, false, list.target, now)
            fun arranged(positions: List<Pair<JsonElement, JsonObject>>) =
                arrangement(positions) { if (path == null) targetKey(it) else JsonPrimitive("#" + (it as? JsonPrimitive)?.content.orEmpty()) }
            order(place, arranged(earlier.filter { it.first in kept }), arranged(same)) { if (path == null) name(it) else (it as JsonPrimitive).content.drop(1) }
        }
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
        overrides(label, "원본과 같음", "", before.node.rows("overrides"), after.node.rows("overrides"), before.node to after.node)
        fun held(layer: HistoryLayer) = layer.parent?.let { name(it) + holderText(layer.place) } ?: "최상위"
        if (before.parent?.id != after.parent?.id || before.place != after.place) {
            put(Place(label, labels = listOf(fieldLabel("parent"))), held(before), held(after))
        }
    }
}

private fun editPlace(layer: String, steps: List<String>, added: Boolean, target: JsonObject, names: HistoryNames): Place {
    val path = mutableListOf<String>()
    val labels = mutableListOf<String>()
    for (step in steps) when {
        step.isEntry() -> labels.add((labels.removeLastOrNull().orEmpty() + " " + step.drop(1)).trim())
        step == POSITION -> {
            path += "at"
            labels += if (labels.isNotEmpty()) fieldLabel("edge") else if (added) "넣은 위치" else "옮긴 위치"
        }
        else -> {
            path += step
            if (path.size == 2 && path[0] == "slots") labels[0] = "슬롯 $step"
            else labels += if (path.size == 2 && path[0] == "inputs") {
                names.input(names.layer(target.str("owner"), target.str("node"))?.str("component").orEmpty(), step)
            } else fieldLabel(path)
        }
    }
    return Place(layer, path, labels)
}

private fun positionText(at: JsonObject) = when {
    "edge" in at -> valueLabel(listOf("edge"), at.str("edge")) ?: MISSING
    "before" in at -> at.str("before") + " 앞"
    else -> at.str("after") + " 뒤"
}

/** The positions given to the layers of one parent, or with a [path] to the entries of one list in [target]. */
private class PositionList(val target: JsonObject, val path: List<String>?) {
    val positions = mutableListOf<Pair<JsonElement, JsonObject>>()
}

private fun positionLists(targets: Map<JsonElement, SettledTarget>): Map<Any, PositionList> {
    val lists = linkedMapOf<Any, PositionList>()
    for ((key, settled) in targets) for (edit in settled.edits.values) {
        val at = edit.value as? JsonObject ?: continue
        if (edit.path.last() != POSITION) continue
        if (edit.path.size == 1) lists.getOrPut(targetKey(at["parent"])) { PositionList(at.obj("parent"), null) }.positions += key to at
        else edit.path.dropLast(2).let { path ->
            lists.getOrPut(key to path) { PositionList(settled.target, path) }.positions += JsonPrimitive(edit.path[path.size]) to at
        }
    }
    return lists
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
