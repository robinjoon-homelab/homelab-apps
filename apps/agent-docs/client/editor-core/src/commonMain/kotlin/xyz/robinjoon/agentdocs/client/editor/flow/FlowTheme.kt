package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*

private val wireRoles = mapOf(
    "#1f1f1d" to "ink", "#5f5e5a" to "muted", "#6b6a65" to "muted", "#ffffff" to "paper",
    "#cfcdc7" to "edge", "#9a9893" to "edge", "#e3e2de" to "line", "#efefec" to "surface",
    "#f7f7f5" to "surface", "#e7e7e3" to "surface", "#2a5bd7" to "action", "#eef3fe" to "wash",
    "#cddcfb" to "action", "#1f3f8f" to "action", "#fdece8" to "danger-bg", "#f5c9bf" to "danger",
    "#a42d18" to "danger", "#e3f5e8" to "ok-bg", "#bfe5cb" to "ok", "#1d7a3d" to "ok", "#1414126b" to "ink",
)

private fun JsonObject.color(role: String, mode: String = ""): JsonElement? =
    (obj("color")[role] as? JsonArray)?.getOrNull(if (mode == "dark" || mode == "hl-dark") 1 else 0)

private fun JsonObject.wireValue(id: String, mode: String, key: String, value: JsonElement): JsonElement {
    if (value is JsonArray) return JsonArray(value.map { wireValue(id, mode, "", it) })
    if (value is JsonObject) {
        if (key == "radius" && value.values.all { it.jsonPrimitive.intOrNull in setOf(6, 8, 10) }) {
            val group = id in setOf("wire:box", "wire:list", "wire:option", "wire:image") &&
                !(id == "wire:box" && value.num("topLeft") == 6f)
            val radius = obj("radius")[if (group) "group" else "control"]
            if (radius != null) return JsonObject(value.mapValues { radius })
        }
        return JsonObject(value.mapValues { wireValue(id, mode, it.key, it.value) })
    }
    if (key != "color" && key != "fill") return value
    val hex = value.jsonPrimitive.content
    val role = when {
        id == "wire:button" && key == "fill" && hex == "#1f1f1d" -> "action"
        id == "wire:button" && key == "color" && hex == "#ffffff" -> "on-action"
        key == "color" && hex == "#efefec" -> "line"
        else -> wireRoles[hex] ?: return value
    }
    val result = color(role, mode) ?: return value
    return JsonPrimitive(result.jsonPrimitive.content + hex.drop(7))
}

// 미리보기 전용 사본에서만 원본과 일치하는 부품 및 토큰을 바꾼다.
fun FlowBlocks.themed(scope: FlowScope, templates: JsonObject, catalogs: JsonObject, preview: String): FlowBlocks {
    val theme = if (preview.isEmpty()) first().design.obj("theme") else flowTheme(preview)
    val colors = catalogs.obj(theme.str("systemId") + "/" + theme.str("version"))
    if (colors.isEmpty()) return this
    val mode = firstOrNull { it.design.flowId == scope.screen }?.design?.str("themeMode").orEmpty()
    return map { block ->
        val model = block.design
        val id = model.flowId
        when {
            model.kind == "component" && id.startsWith("wire:") && model == templates[id.removePrefix("wire:")] ->
                block.field("design", colors.wireValue(id, mode, "", model))
            model.kind == "tokens" -> block.field("design", model.field("entries", JsonArray(model.rows("entries").map { entry ->
                val role = entry.flowId.removePrefix("hl-")
                val standard = entry.flowId.startsWith("hl-") && entry.str("type") == "color" && catalogs.values.any { original ->
                    original.jsonObject.color(role) == entry["value"] && entry.rows("modes").all {
                        original.jsonObject.color(role, it.str("mode")) == it["value"]
                    }
                }
                val value = colors.color(role)
                if (standard && value != null) {
                    entry.field("value", value).field("modes", JsonArray(entry.rows("modes").map {
                        it.field("value", colors.color(role, it.str("mode")))
                    }))
                } else entry
            })))
            else -> block
        }
    }
}
