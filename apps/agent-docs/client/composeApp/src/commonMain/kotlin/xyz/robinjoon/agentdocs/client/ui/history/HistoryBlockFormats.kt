package xyz.robinjoon.agentdocs.client.ui.history

import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

/** A legacy block and the block it was converted to keep one id. */
private val legacyForms = mapOf("settings" to "flowSettings", "screen" to "flowScreen", "annotation" to "flowElement")

internal class FormatSide(val form: String, val block: JsonObject, val fields: JsonObject, val names: HistoryNames)

/**
 * Both sides in the fields of the legacy format, so that a converted block is compared by meaning and not by where each
 * format keeps a value. Null when the two kinds do not stand for the same thing.
 */
internal fun sharedFields(before: FormatSide, after: FormatSide): Triple<String, JsonObject, JsonObject>? {
    val form = legacyForms[before.form] ?: before.form
    if (form != (legacyForms[after.form] ?: after.form)) return null
    val old = before.legacyFields()
    val new = after.legacyFields()
    if (form != "flowScreen") return Triple(form, old, new)
    // 이름이 바뀐 요소는 그 요소의 블록에서 알리므로 여기서는 양쪽을 같은 이름으로 부른다.
    val names = (old.rows("elements") + new.rows("elements")).filter { it.str("name").isNotEmpty() }.associate { it.flowId to it.str("name") }
    return Triple(form, old.withElements(new, names), new.withElements(old, names))
}

/** The layers of a legacy screen are never inside one another, so an inner layer counts only if it once was an element. */
private fun JsonObject.withElements(other: JsonObject, names: Map<String, String>): JsonObject {
    val known = other.rows("elements").mapTo(mutableSetOf()) { it.flowId }
    return field("elements", JsonArray(rows("elements").filter { it.str("nested") != "true" || it.flowId in known }.map { element(it.flowId, names[it.flowId] ?: "이름 없음") }))
}

private fun element(id: String, name: String, nested: Boolean = false) = buildJsonObject {
    put("id", id)
    put("name", name)
    if (nested) put("nested", true)
}

private fun FormatSide.legacyFields() = when (form) {
    "flowScreen" -> JsonObject((if (fields.str("frame") == "custom") fields else fields - setOf("frameW", "frameH")) +
        ("elements" to JsonArray(names.elements(block.flowId).map { element(it.flowId, it.str("label")) })))
    "settings" -> JsonObject(fields.filterKeys { it in setOf("frame", "idPrefix", "nextScreen", "theme") })
    "screen" -> screenFields()
    "annotation" -> elementFields()
    else -> fields
}.let { fields -> JsonObject(fields.filterValues { it != JsonNull }) }

private fun FormatSide.screenFields() = buildJsonObject {
    put("screenId", fields.str("code"))
    put("name", fields.str("name"))
    put("entry", fields.str("entry"))
    put("desc", fields.str("description"))
    val frame = fields["frame"]
    if (frame is JsonObject) {
        put("frame", "custom")
        put("frameW", frame["width"] ?: JsonNull)
        put("frameH", frame["height"] ?: JsonNull)
    } else frame?.let { put("frame", it) }
    put("elements", JsonArray(blockLayers(fields).values.filter { it.parent != null }.map { element(it.id, it.node.str("name"), it.parent!!.parent != null) }))
    fields["themeMode"]?.let { put("themeMode", it) }
}

/** The converted element is an annotation for its words and a layer of the screen for its looks. */
private fun FormatSide.elementFields() = buildJsonObject {
    val target = fields.obj("target")
    names.layer(target.str("owner"), target.str("node"))?.let { layer ->
        val inputs = layer.obj("inputs")
        val kind = layer.str("component").takeIf { layer.kind == "instance" && it.startsWith("wire:") }?.removePrefix("wire:")
        if (kind == null) {
            put("kind", layerKinds[layer.kind] ?: layer.kind)
            put("value", layer.obj("library").str("text", layer.str("text")))
        } else {
            put("kind", kind)
            put("value", inputs.str("value"))
            for (key in listOf("look", "date")) inputs[key]?.takeIf { it.isText() }?.let { put(key, it) }
            if (kind == "list") put("items", JsonArray(inputs.rows("items").map { JsonPrimitive(it.obj("fields").str("text")) }))
        }
        for ((axis, start, length) in listOf(Triple("x", "x", "w"), Triple("y", "y", "h"))) {
            layer.obj("position").obj(axis)["start"]?.let { put(start, it) }
            val size = layer.obj("size").obj(axis)
            if (size.isNotEmpty()) put(length, size["px"].takeIf { size.str("mode") == "fixed" } ?: JsonPrimitive(names.text(size, listOf("size", axis))))
        }
        put("pinned", layer.str("locked") == "true")
        layer["group"]?.let { put("group", it) }
    }
    put("label", fields.str("name"))
    put("desc", fields.str("description"))
    put("annotated", fields.str("enabled") != "false")
    putJsonArray("actions") { fields.rows("actions").forEach { add(actionFields(it)) } }
    put("states", fields["legacyStateNames"] ?: JsonArray(emptyList()))
}

private fun FormatSide.actionFields(action: JsonObject) = buildJsonObject {
    put("when", action.str("when"))
    val to = action.obj("to")
    if (to.isEmpty()) put("to", JsonNull) else {
        val screen = to.obj("screen").str("unresolvedName").ifEmpty { to.str("screen").let { names.design(it)?.str("code") ?: it } }
        put("to", listOfNotNull(screen, to["state"]?.let { names.text(it, listOf("state")) }).joinToString(" "))
    }
    put("mode", action.str("mode"))
}
