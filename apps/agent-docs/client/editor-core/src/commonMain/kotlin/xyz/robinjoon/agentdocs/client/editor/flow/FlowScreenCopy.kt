package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.IdSource

// 화면에 속한 주소만 바꾼다. 외부 컴포넌트 내부의 노드와 다른 화면으로 가는 이동은 그대로 둔다.
fun FlowBlocks.copyScreen(screen: String): Pair<FlowBlocks, FlowScope> {
    val original = models("screen").first { it.design.flowId == screen }
    val family = filter { it.design.str("screen") == screen && it.design.kind in setOf("state", "annotation") }
    val next = addScreen(screen)
    val placeholder = next[next.indexOf(original) + 1].design
    val taken = next.flatMap { listOf(it.flowId, it.design.flowId) }.toMutableSet()
    val ids = IdSource()
    fun allocate() = ids.next(taken).also { taken.add(it) }
    val copies = family.associate { it.design.flowId to allocate() } + (screen to placeholder.flowId)
    val nodes = mutableMapOf<Pair<String, String>, String>()
    val groups = mutableMapOf<Pair<String, String>, String>()
    fun collect(node: JsonObject, owner: String) {
        if (node.flowId.isEmpty()) return
        nodes[owner to node.flowId] = allocate()
        val group = owner to node.str("group")
        if ("group" in node && group !in groups) groups[group] = allocate()
        listOf("children", "template", "fallback", "operands").forEach { key ->
            node.rows(key).forEach { collect(it, owner) }
        }
        node.obj("slots").keys.forEach { key -> node.obj("slots").rows(key).forEach { collect(it, owner) } }
        collect(node.obj("source"), owner)
    }
    (listOf(original) + family).forEach { block ->
        val model = block.design
        collect(model.obj("root"), model.flowId)
        model.rows("changes").forEach { change ->
            collect(change.obj("node"), model.flowId)
            change.obj("assignment").rows("children").forEach { collect(it, model.flowId) }
        }
    }
    fun rewrite(value: JsonElement, owner: String): JsonElement {
        if (value is JsonArray) return JsonArray(value.map { rewrite(it, owner) })
        if (value !is JsonObject) return value
        var result = JsonObject(value.mapValues { rewrite(it.value, owner) })
        if ("kind" in value) {
            nodes[owner to value.flowId]?.let { result = result.field("id", it) }
            groups[owner to value.str("group")]?.let { result = result.field("group", it) }
        }
        val addressOwner = value.str("owner")
        if (addressOwner in copies && listOf("node", "instance", "repeat").any { it in value }) {
            result = result.field("owner", copies.getValue(addressOwner))
            for (key in listOf("node", "instance", "repeat")) {
                nodes[addressOwner to value.str(key)]?.let { result = result.field(key, it) }
            }
        }
        if ("field" in value && "repeat" in value && "owner" !in value) {
            nodes[owner to value.str("repeat")]?.let { result = result.field("repeat", it) }
        }
        if (value.str("screen") == screen) {
            result = result.field("screen", placeholder.flowId)
            copies[value.str("state")]?.let { result = result.field("state", it) }
        }
        return result
    }
    val clone = rewrite(original.design, screen).jsonObject.field("id", placeholder.flowId)
        .field("code", placeholder.str("code")).field("name", original.design.str("name").take(97) + " 사본")
    val extra = family.map {
        val model = it.design
        flowBlock(rewrite(model, model.flowId).jsonObject.field("id", copies.getValue(model.flowId)))
    }
    return (next.modifyModel(placeholder.flowId) { clone } + extra) to FlowScope(placeholder.flowId)
}
