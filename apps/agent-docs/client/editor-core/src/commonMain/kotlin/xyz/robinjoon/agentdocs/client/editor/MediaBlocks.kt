package xyz.robinjoon.agentdocs.client.editor

import kotlinx.serialization.json.*

fun EditorBlock.mediaFields(): JsonObject = Json.parseToJsonElement(text).jsonObject

fun EditorBlock.changeMedia(vararg fields: Pair<String, String>): EditorBlock {
    val changes = fields.associate { (key, value) -> key to JsonPrimitive(value) }
    return copy(text = JsonObject(mediaFields() + changes).toString())
}

fun mediaBlock(id: String, assetId: String, name: String, mime: String): EditorBlock {
    val html = mime == "text/html"
    val type = if (html || mime.startsWith("image/")) "image" else "paragraph"
    val data = buildJsonObject {
        put("id", id)
        put("type", type)
        if (type == "image") {
            put("assetId", assetId)
            put("alt", if (html) name else "")
            put("caption", if (html) "mockup" else "")
        } else {
            put("text", InlineMarkdown.serialize(RichText.plain(name, href = "asset:$assetId")))
        }
    }
    return EditorBlock(id, type, data.toString())
}

fun drawingBlock(id: String, svg: String, scene: String, alt: String): EditorBlock {
    val data = buildJsonObject {
        put("id", id)
        put("type", "drawing")
        put("svgAssetId", svg)
        put("sceneAssetId", scene)
        put("alt", alt)
    }
    return EditorBlock(id, "drawing", data.toString())
}
