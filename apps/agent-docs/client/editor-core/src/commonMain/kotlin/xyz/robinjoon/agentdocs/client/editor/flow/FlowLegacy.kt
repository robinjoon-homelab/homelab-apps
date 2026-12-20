package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*

// 구형 문서를 읽을 때만 쓰는 투영이다. 쓰기는 서버가 같은 버전에서 변환한 블록으로 시작한다.
fun FlowBlocks.legacyView(templates: JsonObject): FlowBlocks {
    val screens = filter { it.str("type") == "flowScreen" }.associate { it.str("screenId") to it.flowId }
    val result = mutableListOf(flowBlock(first().field("kind", "settings")))
    val used = mutableSetOf<String>()
    forEachIndexed { index, block ->
        if (block.str("type") != "flowScreen") return@forEachIndexed
        val elements = asSequence().drop(index + 1).takeWhile { it.str("type") == "flowElement" }.toList()
        val screen = buildJsonObject {
            put("kind", "screen")
            put("id", block.flowId)
            put("code", block.str("screenId"))
            put("name", block.str("name"))
            put("entry", block.str("entry"))
            put("description", block.str("desc"))
            if (block.str("frame") == "custom") putJsonObject("frame") {
                put("width", block.getValue("frameW"))
                put("height", block.getValue("frameH"))
            } else if (block.str("frame").isNotEmpty()) put("frame", block.str("frame"))
            putJsonObject("root") {
                put("kind", "box")
                put("id", "canvas")
                putJsonObject("layout") { put("mode", "free") }
                putJsonArray("children") {
                    elements.forEach { element ->
                        used.add(element.kind)
                        add(legacyElement(element))
                    }
                }
            }
        }
        result.add(flowBlock(screen))
        elements.forEach { element ->
            result.add(flowBlock(buildJsonObject {
                put("kind", "annotation")
                put("screen", block.flowId)
                put("id", element.flowId)
                put("target", flowTarget(block.flowId, element.flowId))
                put("name", element.str("label"))
                put("description", element.str("desc"))
                put("enabled", element.str("annotated") == "true")
                put("legacyStateNames", element["states"] ?: JsonArray(emptyList()))
                putJsonArray("actions") {
                    element.rows("actions").forEach { action ->
                        val code = action.str("to")
                        add(if (code.isEmpty()) action else action.field("to", buildJsonObject {
                            put("screen", screens[code] ?: code)
                        }))
                    }
                }
            }))
        }
    }
    used.forEach { result.add(flowBlock(templates.obj(it))) }
    return result
}

private fun legacyElement(element: JsonObject) = buildJsonObject {
    put("id", element.flowId)
    put("name", element.str("label"))
    putJsonObject("position") {
        put("mode", "absolute")
        putJsonObject("x") { put("start", element.getValue("x")) }
        putJsonObject("y") { put("start", element.getValue("y")) }
    }
    putJsonObject("size") {
        put("x", fixedAxis(element.num("w").toInt()))
        put("y", fixedAxis(element.num("h").toInt()))
    }
    if (element.kind == "image" && element.str("value").startsWith("asset:")) {
        put("kind", "image")
        put("asset", element.str("value").removePrefix("asset:"))
        put("alt", element.str("label"))
    } else {
        put("kind", "instance")
        put("component", "wire:" + element.kind)
        putJsonObject("inputs") {
            put("label", element.str("label"))
            put("value", element.str("value"))
            if (element.str("look").isNotBlank()) put("look", element.str("look"))
            (element["items"] as? JsonArray)?.let { items ->
                putJsonArray("items") {
                    items.forEachIndexed { index, text ->
                        addJsonObject {
                            put("itemKey", "row-$index")
                            putJsonObject("fields") { put("text", text) }
                        }
                    }
                }
            }
        }
    }
}
