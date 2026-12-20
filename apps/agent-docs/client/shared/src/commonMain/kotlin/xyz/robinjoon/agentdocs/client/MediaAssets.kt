package xyz.robinjoon.agentdocs.client

import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class MediaAsset(val id: String, val name: String, val mediaType: String)

private fun String.mediaSegment(): String {
    require(isNotBlank() && this != "." && this != ".." && none { it in "/\\" || it.isISOControl() })
    return encodeURLPathPart()
}

internal fun mediaPath(document: String?, asset: String): String {
    val root = document?.let { "/api/documents/${it.mediaSegment()}" } ?: "/api"
    return "$root/assets/${asset.mediaSegment()}"
}

suspend fun ClientStore.mediaBytes(document: String?, asset: String) = withRemote {
    download("${mediaPath(document, asset)}/content")
}

suspend fun ClientStore.mediaSource(document: String?, asset: String) = withRemote {
    requestJson("${mediaPath(document, asset)}/source").jsonObject.getValue("source").jsonPrimitive.content
}

suspend fun ClientStore.attachMedia(document: ClientDocument, name: String, mime: String, bytes: ByteArray): MediaAsset {
    require(document.canEdit) { "편집 권한이 필요합니다." }
    require(bytes.isNotEmpty()) { "빈 파일은 첨부할 수 없습니다." }
    require(bytes.size <= 20 * 1024 * 1024) { "20MB 이하의 파일을 선택하세요." }
    return withRemote {
        val space = document.summary.space.mediaSegment()
        val data = upload("/api/spaces/$space/assets", name, mime, bytes, emptyMap())
        MediaAsset(
            data.getValue("id").jsonPrimitive.content,
            data["fileName"]?.jsonPrimitive?.content ?: name,
            data.getValue("mediaType").jsonPrimitive.content,
        )
    }
}
