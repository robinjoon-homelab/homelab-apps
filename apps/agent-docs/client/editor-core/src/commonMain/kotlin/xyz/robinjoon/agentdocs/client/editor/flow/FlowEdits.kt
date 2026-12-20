package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*

internal fun JsonObject.writePath(path: String, value: JsonElement?): JsonObject {
    val key = path.substringBefore('.')
    return if (key == path) field(key, value) else field(key, obj(key).writePath(path.substringAfter('.'), value))
}

private fun JsonObject.transformNode(id: String, edit: (JsonObject) -> JsonObject?): JsonObject? {
    if (flowId == id) return edit(this)
    if ("children" !in this) return this
    val children = getValue("children").jsonArray.mapNotNull {
        if (it is JsonObject) it.transformNode(id, edit) else it
    }
    return field("children", JsonArray(children))
}

private fun JsonObject.appendOp(key: String, op: JsonObject): JsonObject {
    val previous = rows(key)
    val last = previous.lastOrNull()
    val replace = op.str("op") in listOf("leaf", "input") && last != null && last - "value" == op - "value"
    return field(key, JsonArray((if (replace) previous.dropLast(1) else previous) + op))
}

fun FlowScope.editNode(blocks: FlowBlocks, target: JsonObject, path: String, value: JsonElement?): FlowBlocks {
    val via = target.rows("via")
    val mount = via.firstOrNull()
    val op = buildJsonObject {
        if (path.startsWith("inputs.")) {
            put("op", "input")
            put("prop", path.substringAfter('.'))
        } else {
            put("op", if (value == null) "mask" else "leaf")
            put("path", path)
        }
        if (value != null) put("value", value)
        put("target", if (state.isNotEmpty()) target else flowTarget(target.str("owner"), target.str("node"), via.drop(1)))
    }
    if (state.isNotEmpty()) return blocks.modifyModel(state) { it.appendOp("changes", op) }
    require((mount?.str("owner") ?: target.str("owner")) == screen)
    val id = mount?.str("instance") ?: target.str("node")
    require(id.isNotBlank()) { "반복 항목은 상태에서 수정하세요." }
    return blocks.modifyModel(screen) { model ->
        model.field("root", model.obj("root").transformNode(id) {
            if (mount == null) it.writePath(path, value) else it.appendOp("overrides", op)
        })
    }
}

fun FlowScope.removeNode(blocks: FlowBlocks, target: JsonObject): FlowBlocks {
    if (state.isNotEmpty() || target.rows("via").isNotEmpty()) {
        return editNode(blocks, target, "visible", JsonPrimitive(false))
    }
    val node = target.str("node")
    return blocks.modifyModel(screen) { model ->
        require(model.obj("root").flowId != node)
        model.field("root", model.obj("root").transformNode(node) { null })
    }.filterNot { it.design.kind == "annotation" && it.design.obj("target") == target }
}

val flowShapes = mapOf("rect" to "직사각형", "ellipse" to "타원", "arc" to "호", "line" to "선", "polygon" to "다각형", "star" to "별")
val flowParts = mapOf(
    "wa-button" to "버튼", "wa-input" to "한 줄 입력", "wa-badge" to "배지",
    "wa-checkbox" to "체크박스", "wa-textarea" to "여러 줄 입력", "wa-switch" to "스위치",
    "wa-callout" to "안내문", "wa-card" to "카드", "hl-stack" to "한 방향 배치",
    "hl-grid" to "격자 배치", "hl-cluster" to "자동 줄바꿈 배치",
)
val flowWires = mapOf(
    "title" to "제목", "text" to "텍스트", "field" to "입력칸", "select" to "선택", "area" to "여러 줄 입력",
    "button" to "버튼", "link" to "링크", "list" to "목록", "option" to "선택 항목", "notice" to "알림",
    "path" to "값 표시", "bar" to "상단 바", "crumb" to "위치 표시", "block" to "본문 블록", "box" to "사각형", "image" to "이미지 자리",
)

private fun point(x: Int, y: Int) = buildJsonObject { put("x", x); put("y", y) }

private fun geometry(shape: String) = buildJsonObject {
    put("kind", shape)
    when (shape) {
        "rect" -> {
            put("origin", point(0, 0))
            put("width", 100)
            put("height", 100)
        }
        "line" -> {
            put("from", point(0, 2))
            put("to", point(100, 2))
        }
        else -> {
            put("center", point(50, 50))
            put("radii", point(50, 50))
            when (shape) {
                "arc" -> {
                    put("startAngle", -90)
                    put("sweepAngle", 270)
                    put("closure", "open")
                }
                "polygon" -> put("sides", 6)
                "star" -> {
                    put("points", 5)
                    put("innerRatio", 0.5)
                }
            }
        }
    }
}

fun fixedAxis(px: Int) = buildJsonObject {
    put("mode", "fixed")
    put("px", px)
}

fun FlowScope.addElement(
    source: FlowBlocks,
    key: String,
    templates: JsonObject,
    frame: FlowFrame,
    y: Int,
    parent: FlowLayer? = null,
): Pair<FlowBlocks, JsonObject> {
    val label = when (key) {
        "plain-box" -> "상자"
        "plain-text" -> "텍스트"
        else -> flowWires[key] ?: flowParts[key] ?: flowShapes.getValue(key)
    }
    val root = source.first { it.design.flowId == screen }.design.obj("root")
    val container = parent?.source ?: root
    val containerTarget = parent?.target ?: flowTarget(screen, root.flowId)
    require(state.isNotEmpty() || (containerTarget.str("owner") == screen && containerTarget.rows("via").isEmpty())) {
        "기본 화면의 상자를 선택하세요."
    }
    require(container.kind in setOf("box", "group")) { "요소를 넣을 수 있는 디자인 화면을 선택하세요." }
    var blocks = source
    if (key in flowWires && source.none { it.design.flowId == "wire:$key" }) {
        blocks = source + flowBlock(templates.getValue(key).jsonObject, source.newFlowId())
    }
    val id = blocks.newFlowId()
    val height = when (key) {
        "line" -> 4
        "title", "path" -> 30
        "text" -> 40
        "field", "select" -> 58
        "area" -> 110
        "list" -> 132
        "link" -> 26
        "crumb" -> 20
        "block" -> 48
        "box" -> 120
        "image" -> 180
        "wa-input" -> 100
        "wa-textarea" -> 160
        "wa-callout" -> 84
        "wa-card", "hl-stack", "hl-grid", "hl-cluster" -> 120
        in flowShapes -> 100
        else -> 44
    }
    val desiredWidth = when (key) {
        "title" -> 240
        "text", "crumb" -> 300
        "link", "line" -> 160
        "box" -> 200
        in flowShapes -> 100
        else -> 354
    }
    val width = if (key == "bar") frame.width else minOf(frame.width - 32, desiredWidth).coerceAtLeast(1)
    val top = if (key == "bar") 0 else if (y >= 0) y else maxOf(16, frame.height / 3 - height / 2)
    val fixed = parent == null || container.obj("layout").str("mode") == "free" || container.kind == "group"
    val element = buildJsonObject {
        put("id", id)
        put("name", label)
        put("accessibleName", label)
        putJsonObject("size") {
            if (fixed) put("x", fixedAxis(width)) else putJsonObject("x") { put("mode", "fill") }
            put("y", fixedAxis(height))
        }
        if (fixed) putJsonObject("position") {
            put("mode", "absolute")
            putJsonObject("x") { put("start", (frame.width - width + 1) / 2) }
            putJsonObject("y") { put("start", top) }
        }
        when (key) {
            "plain-box" -> {
                put("kind", "box")
                putJsonObject("layout") { put("mode", "column") }
                putJsonArray("children") {}
            }
            "plain-text" -> {
                put("kind", "text")
                put("text", label)
            }
            in flowWires -> {
                put("kind", "instance")
                put("component", "wire:$key")
                putJsonObject("inputs") {
                    put("label", label)
                    put("value", when (key) {
                        "text" -> "안내 문구를 입력하세요"
                        "select" -> "항목을 고르세요"
                        "notice" -> "알림 문구"
                        "path" -> "값"
                        "crumb" -> "스페이스 · 경로"
                        "block" -> "본문"
                        "area", "field", "bar", "box", "list" -> ""
                        else -> label
                    })
                    if (key == "list") putJsonArray("items") {
                        repeat(3) { index ->
                            addJsonObject {
                                put("itemKey", "row-$index")
                                putJsonObject("fields") { put("text", "항목 ${index + 1}") }
                            }
                        }
                    }
                    when (key) {
                        "button" -> put("look", "primary")
                        "title" -> put("look", "large")
                        "box" -> put("look", "white")
                        "field", "select", "area" -> put("look", "normal")
                        "notice" -> put("look", "info")
                    }
                    if (key == "path") put("dateLayout", "undated")
                }
            }
            in flowShapes -> {
                put("kind", "shape")
                put("geometry", geometry(key))
                putJsonObject("viewBox") {
                    put("x", 0)
                    put("y", 0)
                    put("width", 100)
                    put("height", height)
                    put("fit", "stretch")
                }
            }
            else -> {
                put("kind", "box")
                putJsonObject("layout") { put("mode", "column") }
                putJsonArray("children") {}
                putJsonObject("library") {
                    put("component", key)
                    if (key in listOf("wa-button", "wa-badge", "wa-checkbox", "wa-switch", "wa-callout")) put("text", label)
                }
            }
        }
    }
    blocks = if (state.isEmpty()) blocks.modifyModel(screen) {
        it.field("root", root.transformNode(containerTarget.str("node")) { owner ->
            owner.field("children", JsonArray(owner.rows("children") + element))
        })
    } else blocks.modifyModel(state) {
        it.appendOp("changes", buildJsonObject {
            put("op", "insert")
            put("node", element)
            putJsonObject("at") {
                put("parent", containerTarget)
                put("edge", "last")
            }
        })
    }
    val target = flowTarget(owner, id)
    return annotate(blocks, target, label) { it.field("id", id).field("enabled", JsonPrimitive(key !in flowShapes && key != "box" && key != "title")) } to target
}

fun FlowScope.picture(blocks: FlowBlocks, target: JsonObject, alt: String, asset: String): FlowBlocks {
    val picture = buildJsonArray {
        addJsonObject {
            put("kind", "image")
            put("id", blocks.newFlowId())
            put("asset", asset)
            put("alt", alt)
            put("fit", "contain")
            putJsonObject("size") {
                putJsonObject("x") { put("mode", "fill") }
                putJsonObject("y") { put("mode", "fill") }
            }
        }
    }
    val next = editNode(blocks, target, "inputs.value", JsonPrimitive("asset:$asset"))
    if (state.isEmpty() && target.rows("via").isEmpty()) return editNode(next, target, "slots.picture", picture)
    val op = buildJsonObject {
        put("op", "slot")
        put("target", target)
        put("prop", "picture")
        putJsonObject("assignment") { put("children", picture) }
    }
    require(state.isNotEmpty()) { "상태에서 이미지를 바꿀 수 있습니다." }
    return next.modifyModel(state) { it.appendOp("changes", op) }
}
