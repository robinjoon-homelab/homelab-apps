package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/** One stored layer of a block. [place] is the field of the parent that holds it. */
internal class HistoryLayer(val id: String, val node: JsonObject, val parent: HistoryLayer?, val place: String)

private val childLists = listOf("children", "operands", "fallback", "template")

/** Fields that hold other layers. They are compared layer by layer, not as values of their parent. */
internal val layerFields = childLists + listOf("source", "slots")
private val referenceFields = setOf("screen", "state", "component", "to")

internal fun isLayer(value: JsonElement?) = value is JsonObject && value["id"].isText() && value.kind in layerKinds
internal fun JsonElement?.isText() = this is JsonPrimitive && isString

/** The layers slot changes put in place. A later assignment of the same slot replaces the earlier one. */
private fun assignedLayers(changes: List<JsonObject>) = changes.filter { it.str("op") == "slot" }.associateBy { it["target"] to it.str("prop") }
    .flatMap { (slot, change) -> change.obj("assignment").rows("children").map { "slots.${slot.second}" to it } }

private fun held(node: JsonObject): List<Pair<String, JsonObject>> =
    listOfNotNull((node["source"] as? JsonObject)?.let { "source" to it }) +
        childLists.flatMap { place -> node.rows(place).map { place to it } } +
        node.obj("slots").keys.flatMap { prop -> node.obj("slots").rows(prop).map { "slots.$prop" to it } } +
        assignedLayers(node.rows("overrides"))

/**
 * Splits a state into the layers it adds and the changes it makes to its screen. The editor also records an edit of an
 * added layer as a change of the state; it belongs to that layer, which has no value on the screen to compare with.
 */
internal fun stateParts(state: JsonObject): Pair<List<JsonObject>, List<JsonObject>> {
    val all = state.rows("changes")
    val added = all.filter { it.str("op") == "insert" }.mapNotNull { it["node"] as? JsonObject } + assignedLayers(all).map { it.second }
    val ids = layersFrom(added).keys
    val (own, changes) = all.partition { change ->
        val target = change.obj("target")
        change.str("op") !in setOf("insert", "move", "slot") && target.str("owner") == state.flowId && "via" !in target && target.str("node") in ids
    }
    if (own.isEmpty()) return added to changes
    val edits = settledChanges(own, state.flowId).values.associate { it.target.str("node") to it.edits.values }
    return added.map { withEdits(it, edits) as JsonObject } to changes
}

private fun withEdits(value: JsonElement, edits: Map<String, Collection<SettledEdit>>): JsonElement = when (value) {
    is JsonArray -> JsonArray(value.map { withEdits(it, edits) })
    is JsonObject -> {
        val own = if (isLayer(value)) edits[value.flowId].orEmpty() else emptyList()
        val node = own.fold(value) { node, edit -> editInside(node, edit.path, edit.value) as JsonObject }
        JsonObject(node.mapValues { withEdits(it.value, edits) })
    }
    is JsonPrimitive -> value
}

/** The layers of a block in drawing order. A screen and a component own one tree, a state the layers it adds. */
internal fun blockLayers(design: JsonObject) = layersFrom((design["root"] as? JsonObject)?.let(::listOf) ?: stateParts(design).first)

private fun layersFrom(roots: List<JsonObject>): Map<String, HistoryLayer> {
    val layers = linkedMapOf<String, HistoryLayer>()
    val copies = mutableMapOf<String, Int>()
    // 저장된 레이어가 얼마나 깊은지 알 수 없으므로 재귀 대신 할 일 목록을 쓴다.
    val waiting = roots.reversed().mapTo(mutableListOf()) { Triple(it, null as HistoryLayer?, "root") }
    while (waiting.isNotEmpty()) {
        val (node, parent, place) = waiting.removeAt(waiting.lastIndex)
        var id = node.flowId
        while (id in layers) id = node.flowId + "#" + copies.getOrElse(node.flowId) { 2 }.also { copies[node.flowId] = it + 1 }
        val layer = HistoryLayer(id, node, parent, place)
        layers[id] = layer
        held(node).asReversed().forEach { (field, child) -> waiting.add(Triple(child, layer, field)) }
    }
    return layers
}

/** The name people know a layer by: its own first, then the words it shows. */
internal fun layerName(node: JsonObject): String {
    val rich = node.obj("text")
    val words = (rich.rows("paragraphs").flatMap { it.rows("runs") } + rich.rows("runs")).joinToString("") { it.str("text") }
    return sequenceOf(
        node.str("name"), node.str("alias"), node.str("accessibleName"), (node.str("text") + words).trim().take(36),
        node.obj("library").str("text"), node.obj("inputs").str("label"), layerKinds[node.kind].orEmpty(), node.flowId,
    ).firstOrNull { it.isNotBlank() } ?: "레이어"
}

/** Turns the ids and values of one revision into the words its reader saw at that time. */
internal class HistoryNames(blocks: FlowBlocks) {
    private val designs = blocks.map { it.design }.filter { it.isNotEmpty() }.associateBy { it.flowId }
    private val references = mutableMapOf<String, String>()
    private val legacyCodes = mutableMapOf<String, String>()
    private val elements = mutableMapOf<String, MutableList<JsonObject>>()
    private val layers = mutableMapOf<String, Map<String, HistoryLayer>>()

    init {
        var screen = JsonObject(emptyMap())
        for (block in blocks) {
            val type = block.str("type")
            if (type == "flowScreen") {
                screen = block
                references[block.str("screenId")] = (block.str("screenId") + " " + block.str("name")).trim()
            }
            if (type == "flowElement") elements.getOrPut(screen.flowId) { mutableListOf() }.add(block)
            if (type == "flowScreen" || type == "flowElement") legacyCodes[block.flowId] = screen.str("screenId")
        }
        for (design in designs.values) {
            val words = (design.str("code") + " " + design.str("name")).trim()
            for (id in listOf(design.flowId, design.str("code"))) if (id.isNotEmpty() && words.isNotEmpty()) references[id] = words
        }
    }

    /** The elements that follow a legacy screen, in drawing order. */
    fun elements(screen: String): List<JsonObject> = elements[screen].orEmpty()
    fun design(id: String) = designs[id]

    /** The code of the screen a block is, or belongs to. */
    fun screenCode(block: JsonObject): String {
        val design = block.design
        return legacyCodes[block.flowId] ?: (if (design.kind == "screen") design else designs[design.str("screen")])?.str("code").orEmpty()
    }

    fun layer(owner: String, id: String): JsonObject? =
        designs[owner]?.let { design -> layers.getOrPut(owner) { blockLayers(design) }[id]?.node }

    /** The variants an instance picks with its inputs, as changes of the layers they set. */
    private fun variants(instance: JsonObject): List<JsonObject> {
        val component = designs[instance.str("component")] ?: return emptyList()
        return component.rows("variants").filter { rule ->
            val prop = rule.obj("when").str("prop")
            val picked = instance.obj("inputs")[prop] ?: component.rows("props").firstOrNull { it.flowId == prop }?.get("initial")
            picked == rule.obj("when")["choice"]
        }.map { rule -> JsonObject(mapOf("op" to JsonPrimitive("set"), "target" to rule.obj("target"), "fields" to rule.obj("set"))) }
    }

    /**
     * The layer a change edits, as it is without the change: its definition with what the instances around it set.
     * [holder] is the instance whose own list of changes is being read.
     */
    fun original(target: JsonObject, holder: JsonObject?): JsonObject {
        val hops = target.rows("via")
        fun JsonObject.changedBy(changes: List<JsonObject>, depth: Int): JsonObject {
            val key = targetKey(flowTarget(target.str("owner"), target.str("node"), hops.drop(depth)))
            return settledChanges(changes, "")[key]?.edits.orEmpty().values.fold(this) { node, edit -> editInside(node, edit.path, edit.value) as JsonObject }
        }
        var layer = layer(target.str("owner"), target.str("node")) ?: JsonObject(emptyMap())
        for (index in hops.indices.reversed()) {
            val instance = layer(hops[index].str("owner"), hops[index].str("instance")) ?: continue
            layer = layer.changedBy(variants(instance) + instance.rows("overrides"), index + 1)
        }
        return if (holder == null) layer else layer.changedBy(variants(holder), 0)
    }

    fun input(component: String, prop: String) =
        designs[component]?.rows("props")?.firstOrNull { it.flowId == prop }?.str("name", prop) ?: prop

    /** The words for a layer address, starting with the instances and list entries that lead to the layer. */
    private fun address(address: JsonObject): String {
        fun name(owner: String, id: String) = layer(owner, id)?.let(::layerName) ?: id
        return (address.rows("via").map { hop -> hop.str("itemKey").ifEmpty { name(hop.str("owner"), hop.str("instance")) } } +
            name(address.str("owner"), address.str("node"))).joinToString(" › ")
    }

    /** Text of an object that stands for one value, such as a token. Other objects are compared field by field. */
    fun single(value: JsonObject, path: List<String>): String? = when {
        value["unresolvedName"].isText() -> "찾지 못한 이름 " + value.str("unresolvedName")
        value.keys == setOf("token") -> "토큰 " + text(value["token"], listOf("token"))
        value.keys == setOf("prop") -> "속성 " + text(value["prop"], listOf("prop"))
        value.keys == setOf("repeat", "field") -> "반복 항목의 " + text(value["field"], listOf("field"))
        value.keys == setOf("percent") -> text(value["percent"], listOf("percent")) + "%"
        value["owner"].isText() && value["node"].isText() -> address(value)
        path.getOrNull(path.size - 2) == "size" && value["mode"].isText() -> size(value)
        else -> null
    }

    private fun size(value: JsonObject): String {
        val mode = when (val mode = value.str("mode")) {
            "fixed" -> "고정 ${text(value["px"], listOf("px"))}px"
            "percent" -> "부모 비율 ${text(value["percent"], listOf("percent"))}%"
            "fill" -> "영역 채우기"
            "hug" -> "내용에 맞춤"
            else -> mode
        }
        return (listOf(mode) + listOf("min", "max").filter { it in value }.map { fieldLabel(it) + " " + text(value[it], listOf(it)) }).joinToString()
    }

    /** Readable text of a stored value. Field names become words where there are any and stay as stored otherwise. */
    fun text(value: JsonElement?, path: List<String>, nested: Boolean = false): String = when (value) {
        null, JsonNull -> MISSING
        is JsonPrimitive -> when {
            !value.isString -> value.booleanOrNull?.let { if (it) "예" else "아니요" } ?: value.content
            value.content.isEmpty() -> EMPTY
            else -> valueLabel(path, value.content) ?: (if (path.lastOrNull() in referenceFields) references[value.content] else null) ?: value.content
        }
        is JsonArray -> value.joinToString(if (!nested && value.any { it is JsonObject }) "\n" else ", ") { text(it, path, true) }.ifEmpty { EMPTY }
        is JsonObject -> when {
            isLayer(value) -> layerKinds.getValue(value.kind) + " " + layerName(value)
            else -> single(value, path) ?: value.keys.filter { it != "id" || value.size == 1 }.joinToString { key ->
                val words = text(value[key], path + key, true)
                val grouped = value[key] !is JsonPrimitive && ": " in words
                fieldLabel(path + key) + ": " + if (grouped) "($words)" else words
            }.ifEmpty { EMPTY }
        }
    }
}
