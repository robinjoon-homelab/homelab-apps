package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/** One stored layer of a block. [place] is the field of the parent that holds it. */
internal class HistoryLayer(val id: String, val node: JsonObject, val parent: HistoryLayer?, val place: String)

private val childLists = listOf("children", "operands", "fallback", "template")

/** Fields that hold other layers. They are compared layer by layer, not as values of their parent. */
internal val layerFields = childLists + listOf("source", "slots")
private val references = setOf("screen", "state", "component", "to")

internal fun isLayer(value: JsonElement?) = value is JsonObject && value["id"].isText() && value.kind in layerKinds
internal fun JsonElement?.isText() = this is JsonPrimitive && isString

private fun held(node: JsonObject): List<Pair<String, JsonObject>> =
    listOfNotNull((node["source"] as? JsonObject)?.let { "source" to it }) +
        childLists.flatMap { place -> node.rows(place).map { place to it } } +
        node.obj("slots").keys.flatMap { prop -> node.obj("slots").rows(prop).map { "slots.$prop" to it } }

/** The layers of a block in drawing order. A screen and a component own one tree, a state the layers it inserts. */
internal fun blockLayers(design: JsonObject): Map<String, HistoryLayer> {
    val roots = (design["root"] as? JsonObject)?.let(::listOf)
        ?: design.rows("changes").filter { it.str("op") == "insert" }.mapNotNull { it["node"] as? JsonObject }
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
    private val screens = blocks.filter { it.str("type") == "flowScreen" }.associateBy { it.str("screenId") }
    private val legacyCodes = mutableMapOf<String, String>()
    private val layers = mutableMapOf<String, Map<String, HistoryLayer>>()

    init {
        var screen = ""
        for (block in blocks) {
            if (block.str("type") == "flowScreen") screen = block.str("screenId")
            if (block.str("type") in setOf("flowScreen", "flowElement")) legacyCodes[block.flowId] = screen
        }
    }

    /** The code of the screen a block is, or belongs to. */
    fun screenCode(block: JsonObject): String {
        val design = block.design
        return legacyCodes[block.flowId] ?: (if (design.kind == "screen") design else designs[design.str("screen")])?.str("code").orEmpty()
    }

    private fun reference(id: String) = designs[id]?.let { (it.str("code") + " " + it.str("name")).trim() }
        ?: screens[id]?.let { (id + " " + it.str("name")).trim() }

    fun layer(owner: String, id: String): JsonObject? =
        designs[owner]?.let { design -> layers.getOrPut(owner) { blockLayers(design) }[id]?.node }

    fun input(component: String, prop: String) =
        designs[component]?.rows("props")?.firstOrNull { it.flowId == prop }?.str("name", prop) ?: prop

    /** The words for a layer address. An address into a component names the layer of the component. */
    fun address(address: JsonObject) = address.str("node").let { id -> layer(address.str("owner"), id)?.let(::layerName) ?: id }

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
            else -> valueLabel(path, value.content) ?: (if (path.lastOrNull() in references) reference(value.content) else null) ?: value.content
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
