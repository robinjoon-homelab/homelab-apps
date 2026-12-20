package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow

data class LibraryCreation(
    val title: String,
    val path: String,
    val parent: String?,
    val template: LibraryTemplate?,
    val lifecycle: LibraryDefinition?,
    val flow: LibraryFlow? = null,
)

class LibraryFlow(val frame: String, val prefix: String) {
    internal val blocks = JsonArray(newFlow(frame, prefix))
}

private fun String.normalized() = split('/').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")

private val segment = Regex("[\\p{L}\\p{N}._-]{1,80}")

internal fun LibraryCreation.payload() = buildJsonObject {
    put("type", if (flow == null) "doc" else "flow")
    if (title.isNotBlank()) put("title", title.trim())
    if (path.isNotBlank() || flow != null) {
        val normalized = path.normalized()
        val parts = normalized.split('/')
        require(normalized.length <= 300 && parts.size <= 10 && parts.all(segment::matches)) {
            "경로는 /로 나눈 이름 1~10개입니다. 이름은 글자, 숫자, . _ - 로 1~80자이고 전체 300자 이하입니다. 예: guides/setup"
        }
        require(title.isNotBlank()) { "제목을 입력하세요." }
        put("path", normalized)
    } else if (!parent.isNullOrBlank()) put("parentPath", parent.normalized())
    if (flow != null) {
        put("frame", flow.frame)
        put("idPrefix", flow.prefix)
        put("blocks", flow.blocks)
    } else {
        template?.let { putJsonObject("template") { put("id", it.id); put("version", it.version) } }
        lifecycle?.let { putJsonObject("lifecycle") { put("definitionId", it.id); put("version", it.version) } }
    }
}

suspend fun ClientStore.createLibraryDocument(space: String, draft: LibraryCreation, operation: LibraryOperation): String =
    withRemote {
        val path = "/api/spaces/${libraryKey(space)}/documents"
        requestJson(path, HttpMethod.Post, operation.identify(draft.payload())).jsonObject.required("id")
    }
