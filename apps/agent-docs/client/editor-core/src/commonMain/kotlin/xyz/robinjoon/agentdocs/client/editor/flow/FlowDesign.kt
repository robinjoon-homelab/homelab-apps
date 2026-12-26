package xyz.robinjoon.agentdocs.client.editor.flow

import kotlinx.serialization.json.*

typealias FlowBlocks = List<JsonObject>

fun JsonObject.str(key: String, fallback: String = "") =
    (get(key) as? JsonPrimitive)?.contentOrNull ?: fallback
fun JsonObject.num(key: String, fallback: Float = 0f) =
    str(key).toFloatOrNull()?.takeIf { it.isFinite() } ?: fallback
fun JsonObject.obj(key: String) = get(key) as? JsonObject ?: JsonObject(emptyMap())
fun JsonObject.rows(key: String) = (get(key) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
fun JsonObject.field(key: String, value: JsonElement?) =
    JsonObject(if (value == null) this - key else this + (key to value))
fun JsonObject.field(key: String, value: String) = field(key, JsonPrimitive(value))
val JsonObject.flowId get() = str("id")
val JsonObject.design get() = obj("design")
val JsonObject.kind get() = str("kind")
fun FlowBlocks.models(kind: String) = filter { it.design.kind == kind }
fun FlowBlocks.newFlowId() = freshId(flatMap { listOf(it.flowId, it.design.flowId) }.toSet())

// 서버의 블록 ID 형식인 소문자와 숫자 10자다.
internal fun freshId(taken: Set<String>): String {
    val alphabet = ('a'..'z') + ('0'..'9')
    while (true) {
        val id = CharArray(10) { alphabet.random() }.concatToString()
        if (id !in taken) return id
    }
}

fun flowBlock(model: JsonObject, storage: String = model.flowId) = buildJsonObject {
    put("id", storage)
    put("type", "flowDesign")
    put("design", model)
}

data class FlowFrame(val label: String, val width: Int, val height: Int)
val flowFrames = mapOf(
    "phone" to FlowFrame("휴대폰", 390, 844),
    "phoneSmall" to FlowFrame("작은 휴대폰", 360, 800),
    "tabletP" to FlowFrame("태블릿 세로", 820, 1180),
    "tabletL" to FlowFrame("태블릿 가로", 1180, 820),
    "laptop" to FlowFrame("노트북", 1280, 800),
    "desktop" to FlowFrame("데스크톱", 1440, 900),
    "modal" to FlowFrame("팝업·모달", 480, 560),
)

val flowThemes = mapOf("homelab" to "0.4.0", "minimal" to "0.3.0")
fun flowTheme(system: String) = buildJsonObject {
    put("systemId", system)
    put("version", flowThemes.getValue(system))
}

fun newFlow(frame: String, prefix: String): FlowBlocks {
    require(frame in flowFrames && prefix.matches(Regex("[A-Z0-9]{0,4}")))
    val settings = flowBlock(buildJsonObject {
        put("id", emptyList<JsonObject>().newFlowId())
        put("kind", "settings")
        put("modelVersion", 4)
        put("frame", frame)
        put("idPrefix", prefix)
        put("nextScreen", 1)
        put("theme", flowTheme("homelab"))
    })
    return listOf(settings).addScreen(settings.flowId)
}

fun FlowBlocks.modifyModel(id: String, edit: (JsonObject) -> JsonObject): FlowBlocks =
    map { if (it.design.flowId == id) it.field("design", edit(it.design)) else it }

fun FlowBlocks.addScreen(after: String, note: Boolean = false): FlowBlocks {
    val settings = first().design
    val number = maxOf(settings.num("nextScreen").toInt(), 1 + (models("screen").maxOfOrNull {
        it.design.str("code").substringAfterLast('-').toIntOrNull() ?: 0
    } ?: 0))
    val screen = flowBlock(buildJsonObject {
        put("id", newFlowId())
        put("kind", "screen")
        put("name", if (note) "글 페이지" else "새 화면")
        put("code", settings.str("idPrefix").ifEmpty { "S" } + "-" + number.toString().padStart(2, '0'))
        if (note) put("frame", "note")
        putJsonObject("root") {
            put("kind", "box")
            put("id", "canvas")
            put("name", "화면")
            putJsonObject("layout") { put("mode", "free") }
            putJsonArray("children") {}
        }
    })
    return modifyModel(settings.flowId) { it.field("nextScreen", JsonPrimitive(number + 1)) }
        .toMutableList().apply { add(indexOfFirst { it.design.flowId == after } + 1, screen) }
}

fun FlowBlocks.addState(screen: String, name: String) = this + flowBlock(buildJsonObject {
    put("id", newFlowId())
    put("kind", "state")
    put("name", name)
    put("screen", screen)
    putJsonArray("changes") {}
})

fun FlowBlocks.removeScreen(id: String): FlowBlocks {
    require(models("screen").size > 1) { "마지막 화면은 삭제할 수 없습니다." }
    return filterNot { it.design.flowId == id || (it.design.kind in listOf("state", "annotation") && it.design.str("screen") == id) }
}

fun FlowBlocks.moveScreen(id: String, delta: Int): FlowBlocks {
    val screens = indices.filter { get(it).design.kind == "screen" }
    val index = screens.indexOfFirst { get(it).design.flowId == id }
    val other = screens.getOrNull(index + delta) ?: return this
    return toMutableList().apply {
        val here = screens[index]
        this[here] = set(other, this[here])
    }
}

fun flowTarget(owner: String, node: String, via: FlowBlocks = emptyList()) = buildJsonObject {
    put("owner", owner)
    put("node", node)
    if (via.isNotEmpty()) put("via", JsonArray(via))
}

data class FlowScope(val screen: String, val state: String = "") {
    val owner get() = state.ifEmpty { screen }

    fun annotations(blocks: FlowBlocks): Map<JsonObject, JsonObject> =
        blocks.models("annotation").filter {
            it.design.str("screen") == screen && it.design.str("state") in listOf("", state)
        }.sortedWith(compareBy({ it.design.str("state").isNotEmpty() }, { it.design.str("enabled") != "false" }))
            .associateBy { it.design.obj("target") }

    fun annotate(blocks: FlowBlocks, target: JsonObject, name: String, edit: (JsonObject) -> JsonObject): FlowBlocks {
        val old = annotations(blocks)[target]?.design
        if (old != null && old.str("state") == state) return blocks.modifyModel(old.flowId, edit)
        val model = buildJsonObject {
            old?.forEach { (key, value) -> put(key, value) }
            put("id", blocks.newFlowId())
            put("kind", "annotation")
            put("screen", screen)
            if (state.isNotEmpty()) put("state", state)
            put("target", target)
            put("name", old?.str("name") ?: name)
            put("description", old?.str("description").orEmpty())
            put("enabled", true)
        }
        return blocks + flowBlock(edit(model))
    }
}
