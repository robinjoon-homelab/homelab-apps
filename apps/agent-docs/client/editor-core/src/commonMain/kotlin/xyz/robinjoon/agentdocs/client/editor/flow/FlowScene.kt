package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*

data class FlowLayer(
    val target: JsonObject,
    val node: JsonObject,
    val children: List<FlowLayer>,
    val source: JsonObject = node,
    val mask: FlowLayer? = null,
) {
    fun flatten(): List<FlowLayer> = listOf(this) + children.flatMap { it.flatten() }
    val title get() = source.str("name", node.str("name", node.str("text", node.kind)))
}

private fun JsonObject.mergeFields(other: JsonObject): JsonObject = JsonObject(this + other.mapValues { (k, v) ->
    val prior = get(k)
    if (v is JsonObject && prior is JsonObject && (v.keys + prior.keys).none { it in setOf("token", "prop", "repeat") })
        prior.mergeFields(v) else v
})

private fun JsonObject.changed(change: JsonObject) = when (change.str("op")) {
    "slot" -> field("slots", obj("slots").field(change.str("prop"), change.obj("assignment")["children"]))
    "hide" -> field("visible", JsonPrimitive(false))
    "set" -> mergeFields(change.obj("fields"))
    "input" -> field("inputs", obj("inputs").field(change.str("prop"), change["value"]))
    "leaf", "mask" -> writePath(change.str("path"), change["value"])
    else -> this
}

private data class Context(
    val owner: String,
    val via: FlowBlocks = emptyList(),
    val props: JsonObject = JsonObject(emptyMap()),
    val slots: JsonObject = JsonObject(emptyMap()),
    val rows: Map<String, JsonObject> = emptyMap(),
    val theme: String = "",
    val changes: FlowBlocks = emptyList(),
)

class FlowScene(blocks: FlowBlocks, val scope: FlowScope) {
    private val models = blocks.associate { it.design.flowId to it.design }
    private val screen = models.getValue(scope.screen)
    private val state = models[scope.state] ?: JsonObject(emptyMap())
    private val tokens = blocks.models("tokens").firstOrNull()?.design
    private val colors = tokens?.rows("entries").orEmpty().associateBy { it.flowId }
    private val styles = tokens?.rows("styles").orEmpty().associateBy { it.flowId }
    val preset = if (screen["frame"] is JsonObject) "custom" else screen.str("frame", blocks.first().design.str("frame"))
    val frame: FlowFrame
    val root: FlowLayer?
    private var count = 0

    init {
        val base = flowFrames[preset] ?: FlowFrame("직접 입력", 800, 600)
        fun dimension(key: String, default: Int) =
            state.obj("frame").num(key, screen.obj("frame").num(key, default.toFloat())).toInt().coerceIn(1, 16000)
        frame = base.copy(width = dimension("width", base.width), height = dimension("height", base.height))
        root = expand(screen.obj("root"), Context(scope.screen, theme = screen.str("themeMode"), changes = state.rows("changes"))).firstOrNull()
    }

    private fun resolve(value: JsonElement, ctx: Context, depth: Int = 0): JsonElement {
        if (depth > 32) return JsonNull
        if (value is JsonArray) return JsonArray(value.map { resolve(it, ctx, depth + 1) })
        if (value !is JsonObject) return value
        if (value.size == 1 && "prop" in value) return ctx.props[value.str("prop")] ?: JsonNull
        if ("repeat" in value && "field" in value) return ctx.rows[value.str("repeat")]?.get(value.str("field")) ?: JsonNull
        if ("token" in value && value.size == 1) {
            val token = colors[value.str("token")] ?: return JsonNull
            val mode = token.rows("modes").firstOrNull { it.str("mode") == ctx.theme }
            return resolve(mode?.get("value") ?: token["value"] ?: JsonNull, ctx, depth + 1)
        }
        return JsonObject(value.mapValues { resolve(it.value, ctx, depth + 1) })
    }

    private fun expand(raw: JsonObject, ctx: Context): List<FlowLayer> {
        if (ctx.via.size > 32 || count++ > 10000) return emptyList()
        if (raw.kind == "slot") {
            val key = raw.str("prop")
            val children = if (key in ctx.slots) ctx.slots.rows(key) else raw.rows("fallback")
            return children.flatMap { expand(it, ctx) }
        }
        if (raw.kind == "repeat") {
            val items = resolve(raw["items"] ?: JsonNull, ctx) as? JsonArray ?: return emptyList()
            return items.filterIsInstance<JsonObject>().flatMap { row ->
                val hop = buildJsonObject {
                    put("owner", ctx.owner)
                    put("repeat", raw.flowId)
                    put("itemKey", row.str("itemKey"))
                }
                val local = ctx.copy(via = ctx.via + hop, rows = ctx.rows + (raw.flowId to row.obj("fields")))
                raw.rows("template").flatMap { expand(it, local) }
            }
        }
        val target = flowTarget(ctx.owner, raw.flowId, ctx.via)
        val changed = ctx.changes.filter { it.obj("target") == target }.fold(raw) { node, change -> node.changed(change) }
        val local = ctx.copy(theme = changed.str("themeMode", ctx.theme))
        val fields = resolve(JsonObject(changed - setOf("children", "operands", "overrides", "slots")), local).jsonObject
        if (fields.str("visible") == "false") return emptyList()
        if (fields.kind == "instance") return instance(changed, fields, local, target)
        val shared = styles[fields.str("sharedStyle")]?.obj("value") ?: JsonObject(emptyMap())
        val style = resolve(shared, local).jsonObject.mergeFields(fields.obj("style"))
        val children = changed.rows(if (fields.kind == "boolean") "operands" else "children")
            .flatMap { expand(it, local) }.toMutableList()
        for (op in ctx.changes.filter { it.str("op") == "insert" && it.obj("at").obj("parent") == target }) {
            val added = expand(op.obj("node"), Context(scope.state, changes = ctx.changes))
            val at = op.obj("at")
            val pos = children.indexOfFirst { it.target == (at["before"] ?: at["after"]) }
            children.addAll(when {
                pos >= 0 -> if ("after" in at) pos + 1 else pos
                at.str("edge") == "first" -> 0
                else -> children.size
            }, added)
        }
        val mask = if (fields.kind == "mask") expand(changed.obj("source"), local).firstOrNull() else null
        return listOf(FlowLayer(target, fields.field("style", style), children, fields, mask))
    }

    private fun instance(raw: JsonObject, node: JsonObject, ctx: Context, target: JsonObject): List<FlowLayer> {
        val id = node.str("component")
        val component = models[id]
        if (component == null || ctx.via.any { it.str("component") == id }) {
            return listOf(FlowLayer(target, node.field("kind", "unresolved"), emptyList()))
        }
        val props = JsonObject(component.rows("props").associate { it.flowId to (it["initial"] ?: JsonNull) } + node.obj("inputs"))
        val hop = buildJsonObject {
            put("owner", ctx.owner)
            put("instance", node.flowId)
            put("component", id)
        }
        val via = ctx.via + hop
        val rules = component.rows("variants").filter {
            val condition = it.obj("when")
            props[condition.str("prop")] == condition["choice"]
        }.map { it.field("op", "set").field("fields", it.obj("set")) }
        val changes = (rules + raw.rows("overrides")).map {
            val address = it.obj("target")
            it.field("target", flowTarget(address.str("owner"), address.str("node"), via + address.rows("via")))
        }
        val child = Context(id, via, props, raw.obj("slots"), theme = ctx.theme, changes = changes + ctx.changes)
        val placement = JsonObject(node.filterKeys { it in setOf("size", "position", "margin", "style", "locked", "group", "alignSelf", "name", "accessibleName",
            "aspectRatio", "boxSizing", "cell", "flexItem", "localTransform", "themeMode", "role") })
        return expand(component.obj("root"), child).map {
            it.copy(target = target, node = it.node.mergeFields(placement), source = node)
        }
    }
}
