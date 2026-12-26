package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.flow.*

data class FlowDocument(
    val id: String,
    val space: String,
    val path: String,
    val title: String,
    val permission: String,
    val version: Long,
    val blocks: FlowBlocks,
    val status: String,
    val revision: Long = 0,
    val tags: List<String> = emptyList(),
    val assignee: String? = null,
    val warnings: List<String> = emptyList(),
) {
    val header get() = ClientDocument(
        ClientSummary(id, space, path, title),
        version, revision, permission, emptyList(), status, tags, assignee = assignee,
    )
    val editable get() = permission == "edit" || permission == "owner"
    val commentable get() = editable || permission == "comment"
    val legacy get() = blocks.first().str("type") == "flowSettings"
}

private fun segmentForFlow(value: String): String {
    require(value.matches(Regex("[a-zA-Z0-9_-]+"))) { "잘못된 문서 주소입니다." }
    return value
}

private fun flowPath(id: String) = "/api/documents/" + segmentForFlow(id)

internal fun JsonObject.flowBlocks(): FlowBlocks {
    val blocks = getValue("blocks").jsonArray.map { it.jsonObject.block() }
    val first = blocks.firstOrNull()
    require(first != null && (first.str("type") == "flowSettings" ||
        (first.design.str("modelVersion") == "4" && blocks.all { it.str("type") == "flowDesign" }))) {
        "지원하지 않는 화면 흐름 형식입니다."
    }
    return blocks
}

internal fun JsonObject.flowDocument(): FlowDocument {
    require(str("type") == "flow") { "화면 흐름 문서가 아닙니다." }
    return FlowDocument(
        required("id"), obj("space").str("slug"), required("path"), required("title"),
        if (str("trashedAt").isEmpty()) str("permission", "read") else "read",
        required("version").toLong(), flowBlocks(), str("status"),
        str("revision").toLongOrNull() ?: 0,
        (get("tags") as? JsonArray).orEmpty().map { it.jsonPrimitive.content }, value("assignee"),
    )
}

suspend fun ClientStore.openFlow(id: String) = withRemote {
    requestJson(flowPath(id)).jsonObject.flowDocument()
}

private val pathSegment = Regex("[\\p{L}\\p{N}._-]{1,80}")

private fun newFlowPath(value: String): String {
    val parts = value.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    val path = parts.joinToString("/")
    require(path.length <= 300 && parts.size in 1..10 && parts.all(pathSegment::matches)) {
        "경로는 /로 나눈 이름 1~10개입니다. 이름은 글자, 숫자, . _ - 로 1~80자이고 전체 300자 이하입니다. 예: guides/setup"
    }
    // 마지막 /를 떼면 문서가 상위 경로 자체에 만들어진다.
    require(!value.trimEnd().endsWith('/')) { "경로 끝에 문서 이름을 넣으세요. 예: guides/setup" }
    return path
}

/** Creates a flow document; the same [operation] for the same input makes a retry after a lost answer safe. */
suspend fun ClientStore.createFlow(space: String, title: String, path: String, blocks: FlowBlocks, operation: String): FlowDocument {
    val normalized = newFlowPath(path)
    require(title.isNotBlank()) { "제목을 입력하세요." }
    val data = buildJsonObject {
        put("type", "flow")
        put("path", normalized)
        put("title", title.trim())
        put("frame", blocks.first().design.str("frame"))
        put("idPrefix", blocks.first().design.str("idPrefix"))
        put("opId", operation)
        put("blocks", JsonArray(blocks))
    }
    return withRemote {
        requestJson("/api/spaces/" + segmentForFlow(space) + "/documents", HttpMethod.Post, data)
            .jsonObject.flowDocument()
    }
}

suspend fun ClientStore.previewFlow(document: FlowDocument) = withRemote {
    val preview = requestJson(flowPath(document.id) + "/flow-design/preview").jsonObject
    if (preview.required("version").toLong() != document.version) throw ClientConflict()
    preview.flowBlocks()
}

suspend fun ClientStore.saveFlow(document: FlowDocument, blocks: FlowBlocks): FlowDocument {
    require(document.editable) { "편집 권한이 필요합니다." }
    require(blocks.first().design.str("modelVersion") == "4")
    return withRemote {
        val data = buildJsonObject {
            put("baseVersion", document.version)
            put("blocks", JsonArray(blocks))
        }
        val result = requestJson(flowPath(document.id) + "/content", HttpMethod.Put, data).jsonObject
        document.copy(
            version = result.required("version").toLong(),
            blocks = result.flowBlocks(),
            revision = result.required("revision").toLong(),
            warnings = result.rows("warnings").map { it.str("detail", it.str("code")) },
        )
    }
}

suspend fun ClientStore.flowComment(document: FlowDocument, block: String, state: String?, body: String) {
    require(document.commentable && body.isNotBlank())
    withRemote {
        val data = buildJsonObject {
            put("body", body.trim())
            putJsonObject("anchor") {
                put("kind", "block")
                put("blockId", block)
                if (state != null) put("viewedStateId", state)
            }
        }
        requestJson(flowPath(document.id) + "/threads", HttpMethod.Post, data)
    }
}

data class FlowThread(val thread: ClientThread, val revision: Long?, val target: String, val viewedState: String?)

suspend fun ClientStore.flowThreads(document: FlowDocument) = withRemote {
    list(flowPath(document.id) + "/threads?flowTargets=true").map { raw ->
        FlowThread(
            raw.thread(),
            raw.str("anchoredRevision").toLongOrNull(),
            if (raw.str("targetVersion").toLongOrNull() == document.version) raw.str("target") else "",
            raw.obj("anchor").value("viewedStateId"),
        )
    }
}

suspend fun ClientStore.flowRevision(document: FlowDocument, revision: Long) = withRemote {
    require(revision > 0)
    requestJson(flowPath(document.id) + "/revisions/" + revision).jsonObject.flowBlocks()
}

suspend fun ClientStore.flowImage(document: FlowDocument, name: String, type: String, data: ByteArray): String {
    require(document.editable) { "편집 권한이 필요합니다." }
    require(type.startsWith("image/")) { "이미지 파일을 골라 주세요." }
    require(data.isNotEmpty() && data.size <= 20 * 1024 * 1024) { "20MB 이하의 이미지 파일을 선택하세요." }
    return withRemote {
        upload("/api/spaces/" + segmentForFlow(document.space) + "/assets", name, type, data).required("id")
    }
}

suspend fun ClientStore.updateFlowHeader(document: FlowDocument, next: ClientDocument): FlowDocument {
    require(document.editable && next.id == document.id)
    val patch = buildJsonObject {
        put("baseVersion", document.version)
        if (document.path != next.summary.path) put("path", next.summary.path)
        if (document.title != next.title) put("title", next.title)
        if (document.status != next.status) put("status", next.status)
        if (document.tags != next.tags) put("tags", JsonArray(next.tags.map(::JsonPrimitive)))
        if (document.assignee != next.assignee) put("assignee", next.assignee)
    }
    if (patch.size == 1) return document
    return withRemote { requestJson(flowPath(document.id), HttpMethod.Patch, patch).jsonObject.flowDocument() }
}
