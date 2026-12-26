package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.runtime.Composable

data class NativeFile(val name: String, val mediaType: String, val bytes: ByteArray)

fun interface NativeFiles {
    suspend fun pick(): NativeFile?
}

@Composable
expect fun rememberNativeFiles(): NativeFiles

internal const val MAX_FILE_BYTES = 20 * 1024 * 1024

internal fun checkFileSize(size: Long) {
    require(size > 0) { "빈 파일은 첨부할 수 없습니다." }
    require(size <= MAX_FILE_BYTES) { "20MiB 이하의 파일을 선택하세요." }
}

internal fun safeFileName(name: String): String {
    require(name.isNotBlank() && name !in listOf(".", "..") && name.none { it == '/' || it == '\\' || it.isISOControl() }) {
        "파일 이름을 확인하세요."
    }
    return name
}

internal fun mediaType(name: String, detected: String?): String = when (name.substringAfterLast('.').lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "svg" -> "image/svg+xml"
    else -> detected?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
}
