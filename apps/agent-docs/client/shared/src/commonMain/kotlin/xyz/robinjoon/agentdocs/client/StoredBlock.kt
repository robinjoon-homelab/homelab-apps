package xyz.robinjoon.agentdocs.client

import kotlinx.serialization.KSerializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import xyz.robinjoon.agentdocs.client.editor.EditorBlock

internal fun JsonObject.value(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.required(key: String) = value(key) ?: error("필수 항목이 누락됐습니다.")

internal fun JsonObject.editorBlock(): EditorBlock =
    EditorBlock(required("id"), required("type"), JsonObject(this - "hash").toString())

internal fun EditorBlock.payload(): JsonObject {
    val fields = Json.parseToJsonElement(text).jsonObject
    require(fields.required("id") == id && fields.required("type") == type) { "블록 정보가 일치하지 않습니다." }
    return JsonObject(fields - "hash")
}

internal fun ClientDocument.forStorage(): ClientDocument {
    require(canEdit) { "이 문서는 편집할 수 없습니다." }
    require(blocks.distinctBy { it.id }.size == blocks.size) { "블록 ID가 중복됐습니다." }
    val keep = blocks.map { it.payload() }.filterNot {
        it.value("type") in setOf("paragraph", "quote", "heading", "callout") && it.required("text").isBlank()
    }
    require(keep.size <= 5000) { "문서에는 블록을 최대 5,000개 저장할 수 있습니다." }
    require(keep.all { it.required("id").matches(BLOCK_ID) }) { "블록 ID를 확인하세요." }
    return copy(blocks = keep.map { it.editorBlock() })
}

private val BLOCK_ID = Regex("[a-z0-9]{4,16}")

internal object StoredBlock : KSerializer<EditorBlock> {
    override val descriptor = JsonObject.serializer().descriptor

    override fun serialize(encoder: Encoder, value: EditorBlock) =
        encoder.encodeSerializableValue(JsonObject.serializer(), value.payload())

    override fun deserialize(decoder: Decoder): EditorBlock =
        decoder.decodeSerializableValue(JsonObject.serializer()).editorBlock()
}
