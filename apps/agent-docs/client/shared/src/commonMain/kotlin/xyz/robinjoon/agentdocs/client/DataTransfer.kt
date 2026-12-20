package xyz.robinjoon.agentdocs.client

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.*

data class DataFile(val path: String, val mediaType: String, val bytes: ByteArray)
data class DataResult(val path: String, val status: String, val code: String?, val relatedPath: String?)

internal fun dataSegment(value: String): String {
    require(value.isNotBlank() && value != "." && value != ".." && '/' !in value && '\\' !in value)
    return value.encodeURLParameter()
}

suspend fun ClientStore.importData(space: String, tool: String, files: List<DataFile>): List<DataResult> {
    check(owner) { "접근 권한이 없습니다." }
    require(tool.isNotBlank() && tool.length <= 100 && files.isNotEmpty()) { "원본 도구와 폴더를 확인하세요." }
    val drive = Regex("^[a-zA-Z]:")
    for (file in files) {
        val path = file.path
        require('\\' !in path && !drive.containsMatchIn(path) &&
            path.split('/').none { it.isEmpty() || it == "." || it == ".." }) { "폴더의 상대 경로가 필요합니다." }
    }
    val response = withRemote {
        uploadFolder("/api/spaces/${dataSegment(space)}/imports/folder", tool.trim(), files)
    }
    val entries = response["files"] as? JsonArray ?: error("가져오기 결과가 올바르지 않습니다.")
    return entries.map {
        val entry = it.jsonObject
        val status = entry.required("status")
        check(status in setOf("created", "failed", "skipped")) { "가져오기 결과가 올바르지 않습니다." }
        DataResult(entry.required("path"), status, entry.value("code"), entry.value("relatedPath"))
    }
}

suspend fun ClientStore.exportData(space: String?): ByteArray {
    check(owner) { "접근 권한이 없습니다." }
    val path = if (space == null) "/api/exports/workspace.zip" else "/api/spaces/${dataSegment(space)}/export.zip"
    try {
        return withRemote { download(path) }
    } catch (failure: ExportIncomplete) {
        val asset = failure.body["failedAsset"] as? JsonObject
        val id = asset?.get("id") as? JsonPrimitive
        val sha = asset?.get("sha256") as? JsonPrimitive
        error(buildString {
            append("저장된 첨부 원본이 없어 내보내기를 완료하지 못했습니다.\n")
            append("검증된 원본이나 보관 사본을 확인해 누락된 첨부 원본을 복구한 뒤 다시 시도하세요. 첨부 정보와 문서 이력은 삭제하지 마세요.")
            if (failure.body["scanComplete"] == JsonPrimitive(false) && id?.isString == true && sha?.isString == true) {
                append("\n처음 확인된 누락 첨부입니다. 추가로 누락된 원본이 있을 수 있습니다.")
                append("\n첨부 ID: ${id.content}\n원본 SHA256: ${sha.content}")
            }
        })
    }
}
